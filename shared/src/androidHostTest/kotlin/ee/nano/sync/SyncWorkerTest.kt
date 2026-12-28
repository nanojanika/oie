package ee.nano.sync

import android.app.Application
import ee.nano.util.DefaultClock
import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.repository.DayMarkRepositoryImpl
import ee.nano.data.repository.DiaryEntryRepositoryImpl
import ee.nano.data.repository.MedicationRepositoryImpl
import ee.nano.data.repository.MonotonicRowStamp
import ee.nano.data.repository.OutboxRepositoryImpl
import ee.nano.data.repository.SymptomCatalogRepositoryImpl
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.SymptomMark
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.closedRestoreCheck
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SyncWorkerTest {

    @get:Rule
    val appLog = AppLogRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val events = mutableListOf<String>()

    private fun worker(drains: List<BacklogDrain>, attempt: Int = 0): SyncWorker =
        TestListenableWorkerBuilder<SyncWorker>(context)
            .setRunAttemptCount(attempt)
            .setWorkerFactory(SyncWorkerFactory(drains, awaitReady = { events += "ready" }, stopSafetyNet = { events += "stop" }))
            .build()

    private fun drain(result: DrainResult) = BacklogDrain {
        events += "drain"
        result
    }

    @Test
    fun `a clear backlog is a success that keeps the periodic run`() = runTest {
        assertEquals(ListenableWorker.Result.success(), worker(listOf(drain(DrainResult.CLEAR), drain(DrainResult.CLEAR))).doWork())
        assertEquals("the run waits for sign-in and the people lists first", listOf("ready", "drain", "drain"), events)
    }

    @Test
    fun `rows no retry sends now are a success that stops the periodic run`() = runTest {
        assertEquals(ListenableWorker.Result.success(), worker(listOf(drain(DrainResult.LEFT), drain(DrainResult.CLEAR))).doWork())
        assertEquals("stop", events.last())
    }

    @Test
    fun `a drain that may send more later is a retry, and the other drain still runs`() = runTest {
        val result = worker(listOf(drain(DrainResult.RETRY), drain(DrainResult.LEFT))).doWork()

        assertEquals(ListenableWorker.Result.retry(), result)
        assertEquals(listOf("ready", "drain", "drain"), events)
    }

    @Test
    fun `it gives up after the last retry`() = runTest {
        val drains = listOf(drain(DrainResult.RETRY))

        assertEquals(ListenableWorker.Result.retry(), worker(drains, attempt = SyncWorker.MAX_ATTEMPTS - 1).doWork())
        assertEquals(ListenableWorker.Result.failure(), worker(drains, attempt = SyncWorker.MAX_ATTEMPTS).doWork())
    }

    @Test
    fun `an unexpected error fails the run, after the other drain has run`() = runTest {
        val result = worker(listOf(BacklogDrain { error("bug") }, drain(DrainResult.CLEAR))).doWork()

        assertEquals(ListenableWorker.Result.failure(), result)
        assertEquals(listOf("ready", "drain"), events)
    }

    @Test
    fun `the factory leaves any other worker to the default factory`() {
        assertNull(SyncWorkerFactory(emptyList(), {}, {}).createWorker(context, "some.OtherWorker", mockk<WorkerParameters>()))
    }

    @Test
    fun `the run waits for the people lists after sign-in, for a bounded time, and not at all when signed out`() = runTest {
        val sync = FakeSyncRoles()
        awaitSyncReady(sync, sync, sync)
        assertEquals("no one signed in: no wait for the lists", 0L, testScheduler.currentTime)

        sync.currentUid.value = "me"
        val ready = async { awaitSyncReady(sync, sync, sync) }
        runCurrent()
        assertFalse(ready.isCompleted)
        sync.linkedChildrenLoaded.value = true
        sync.dependentsSettled.value = true
        runCurrent()
        assertTrue(ready.isCompleted)

        sync.linkedChildrenLoaded.value = false
        val bounded = async { awaitSyncReady(sync, sync, sync) }
        advanceTimeBy(SyncWorker.READY_TIMEOUT + 1.milliseconds)
        runCurrent()
        assertTrue(bounded.isCompleted)
    }

    @Test
    fun `a run over the real cleanup flusher retries a failed delete and clears the queue once it is sent`() = runTest {
        val queue = FakePendingCleanupRepository()
        val sync = FakeSyncRoles().apply { currentUid.value = "me" }
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(PendingRemoteCleanup.KIND_DELETE_SYMPTOM_MARK, 9L, null, 1L))
        val flusher = PendingRemoteCleanupFlusher(
            backgroundScope,
            queue,
            FakeDiaryEntryRepository(),
            FakeSymptomCatalogRepository(),
            FakeDayMarkRepository(),
            sync,
            sync,
            sync,
            FakeUserProfileRepository(),
            sync,
            sync,
            sync,
            sync,
            closedRestoreCheck(),
            clock = { 1L },
            deletionGuard = AccountDeletionGuard()
        )

        sync.awaitFailure = IllegalStateException("offline")
        assertEquals(ListenableWorker.Result.retry(), worker(listOf(flusher)).doWork())
        assertEquals(1, queue.cleanups.size)

        sync.awaitFailure = null
        assertEquals(ListenableWorker.Result.success(), worker(listOf(flusher), attempt = 1).doWork())
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `a run over the real Room outbox retries a failed upload, then marks the backlog synced`() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, DiaryDatabase::class.java)
            .setDriver(AndroidSQLiteDriver())
            .allowMainThreadQueries()
            .setQueryCoroutineContext(StandardTestDispatcher(testScheduler))
            .build()
        val flusherJob = SupervisorJob(backgroundScope.coroutineContext.job)
        try {
            val dao = db.diaryDao()
            val stamp = MonotonicRowStamp { 1_000L }
            val sync = FakeSyncRoles().apply { currentUid.value = "me" }
            DayMarkRepositoryImpl(dao, stamp).insertSymptomMark(SymptomMark(id = 70, date = "2026-06-15"))
            DayMarkRepositoryImpl(dao, stamp).insertSymptomMark(SymptomMark(id = 71, date = "2026-06-15", targetUid = "kid"))
            val outbox = OutboxRepositoryImpl(dao)
            val flusher = outboxFlusher(
                outbox,
                DiaryEntryRepositoryImpl(dao, stamp),
                SymptomCatalogRepositoryImpl(dao),
                MedicationRepositoryImpl(dao, stamp),
                sync,
                backgroundScope + flusherJob
            )

            sync.awaitFailure = IllegalStateException("offline")
            assertEquals(ListenableWorker.Result.retry(), worker(listOf(flusher)).doWork())
            assertEquals(2, outbox.getPendingRows().size)

            sync.awaitFailure = null
            assertEquals(ListenableWorker.Result.success(), worker(listOf(flusher), attempt = 1).doWork())
            assertEquals("the child's row waits for the child list, and the periodic run stops", listOf(71L), outbox.getPendingRows().map { it.id })
            assertEquals("stop", events.last())

            sync.linkedChildren.value = listOf(LinkedChild("kid", "Mia", "🐱", 0))
            events.clear()
            assertEquals(ListenableWorker.Result.success(), worker(listOf(flusher), attempt = 0).doWork())
            assertTrue(outbox.getPendingRows().isEmpty())
            assertFalse(events.contains("stop"))
        } finally {
            try {
                withContext(NonCancellable) { flusherJob.cancelAndJoin() }
            } finally {
                db.close()
            }
        }
    }

    private fun outboxFlusher(
        outbox: OutboxRepositoryImpl,
        diary: DiaryEntryRepositoryImpl,
        symptoms: SymptomCatalogRepositoryImpl,
        medications: MedicationRepositoryImpl,
        sync: FakeSyncRoles,
        scope: CoroutineScope
    ) = OutboxFlusher(
        scope,
        outbox,
        diary,
        symptoms,
        medications,
        sync,
        sync,
        sync,
        FakeUserProfileRepository(),
        sync,
        sync,
        sync,
        closedRestoreCheck(),
        FakeMedicationReminderScheduler(),
        io.mockk.mockk(relaxed = true),
        DefaultClock(),
        AccountDeletionGuard()
    )
}
