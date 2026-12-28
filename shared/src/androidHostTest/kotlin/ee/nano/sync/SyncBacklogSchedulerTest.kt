package ee.nano.sync

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import ee.nano.domain.model.OutboxRow
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.SentRecord
import ee.nano.domain.model.ServerCopy
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.sync.SyncedCollection
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.RobolectricSdk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SyncBacklogSchedulerTest {

    @get:Rule
    val appLog = AppLogRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sync = FakeSyncRoles()
    private val profile = FakeUserProfileRepository()
    private val cleanups = FakePendingCleanupRepository()
    private val pendingRows = MutableStateFlow(0)
    private val outbox = object : IOutboxRepository {
        override suspend fun getPendingRows(): List<OutboxRow> = emptyList()
        override fun observePendingCount() = pendingRows
        override suspend fun markSynced(row: OutboxRow) = false
        override suspend fun adoptServerCopy(row: OutboxRow, copy: ServerCopy) = false
        override suspend fun isUnchanged(row: OutboxRow) = false
        override suspend fun confirmSent(sent: SentRecord) = false
        override suspend fun requeueSyncedRows(targetUid: String?) = Unit
        override suspend fun requeueSyncedRecords(targetUid: String?, collection: SyncedCollection, docIds: Set<Long>): Set<Long> = emptySet()
        override suspend fun rowTargets(): Set<String> = emptySet()
    }

    @Before
    fun initWorkManager() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
    }

    private val workManager get() = WorkManager.getInstance(context)

    private fun TestScope.startScheduler() =
        SyncBacklogScheduler(backgroundScope, sync, profile, outbox, cleanups, workManager = { workManager }).also { it.start() }

    private fun states(name: String) = workManager.getWorkInfosForUniqueWork(name).get().map { it.state }

    private fun info(name: String) = workManager.getWorkInfosForUniqueWork(name).get().single()

    @Test
    fun `a pending row enqueues the delayed one-time run and the periodic safety net, both waiting for the network`() = runTest {
        sync.currentUid.value = "me"
        startScheduler()
        runCurrent()
        assertTrue(states(SyncBacklogScheduler.ONE_TIME_WORK_NAME).isEmpty())

        pendingRows.value = 1
        runCurrent()

        val once = info(SyncBacklogScheduler.ONE_TIME_WORK_NAME)
        val periodic = info(SyncBacklogScheduler.PERIODIC_WORK_NAME)
        assertEquals(WorkInfo.State.ENQUEUED, once.state)
        assertEquals(WorkInfo.State.ENQUEUED, periodic.state)
        assertEquals(NetworkType.CONNECTED, once.constraints.requiredNetworkType)
        assertEquals(NetworkType.CONNECTED, periodic.constraints.requiredNetworkType)
        assertEquals(TimeUnit.MINUTES.toMillis(SyncBacklogScheduler.PERIOD_MINUTES), periodic.periodicityInfo!!.repeatIntervalMillis)
        val now = System.currentTimeMillis()
        assertTrue("the one-time run waits for the write's own upload", once.nextScheduleTimeMillis >= now + 25_000)
        assertTrue("the periodic run starts a period late", periodic.nextScheduleTimeMillis >= now + TimeUnit.MINUTES.toMillis(14))
    }

    @Test
    fun `a queued tombstone counts as backlog too, and a later write keeps the queued run`() = runTest {
        sync.currentUid.value = "me"
        startScheduler()
        cleanups.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(PendingRemoteCleanup.KIND_DELETE_SYMPTOM_MARK, 9L, null, 1L))
        runCurrent()
        val first = info(SyncBacklogScheduler.ONE_TIME_WORK_NAME).id

        pendingRows.value = 2
        runCurrent()

        assertEquals(listOf(first), workManager.getWorkInfosForUniqueWork(SyncBacklogScheduler.ONE_TIME_WORK_NAME).get().map { it.id })
    }

    @Test
    fun `before sign-in nothing is decided, so a running safety net is not cancelled`() = runTest {
        sync.currentUid.value = "me"
        pendingRows.value = 3
        startScheduler()
        runCurrent()

        sync.currentUid.value = null
        runCurrent()

        assertEquals(listOf(WorkInfo.State.ENQUEUED), states(SyncBacklogScheduler.PERIODIC_WORK_NAME))
    }

    @Test
    fun `a closed account schedules nothing and cancels what was scheduled`() = runTest {
        pendingRows.value = 3
        profile.save(profile.get().copy(isInactive = true))
        startScheduler()
        sync.currentUid.value = "me"
        runCurrent()
        assertTrue(states(SyncBacklogScheduler.ONE_TIME_WORK_NAME).isEmpty())

        profile.save(profile.get().copy(isInactive = false))
        runCurrent()
        profile.save(profile.get().copy(isInactive = true))
        runCurrent()

        assertEquals(listOf(WorkInfo.State.CANCELLED), states(SyncBacklogScheduler.ONE_TIME_WORK_NAME))
        assertEquals(listOf(WorkInfo.State.CANCELLED), states(SyncBacklogScheduler.PERIODIC_WORK_NAME))
    }

    @Test
    fun `an emptied backlog cancels both runs`() = runTest {
        sync.currentUid.value = "me"
        pendingRows.value = 1
        startScheduler()
        runCurrent()

        pendingRows.value = 0
        runCurrent()

        assertEquals(listOf(WorkInfo.State.CANCELLED), states(SyncBacklogScheduler.ONE_TIME_WORK_NAME))
        assertEquals(listOf(WorkInfo.State.CANCELLED), states(SyncBacklogScheduler.PERIODIC_WORK_NAME))
    }

    @Test
    fun `the worker can stop the periodic run alone`() = runTest {
        sync.currentUid.value = "me"
        pendingRows.value = 1
        val scheduler = startScheduler()
        runCurrent()

        scheduler.stopPeriodic()

        assertEquals(listOf(WorkInfo.State.ENQUEUED), states(SyncBacklogScheduler.ONE_TIME_WORK_NAME))
        assertEquals(listOf(WorkInfo.State.CANCELLED), states(SyncBacklogScheduler.PERIODIC_WORK_NAME))
    }
}
