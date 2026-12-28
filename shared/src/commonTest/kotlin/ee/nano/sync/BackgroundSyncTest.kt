package ee.nano.sync

import ee.nano.domain.model.OutboxRow
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SentRecord
import ee.nano.domain.model.ServerCopy
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.sync.SyncedCollection
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.recordingAppLog
import ee.nano.util.DefaultClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class BackgroundSyncTest {

    private val events = mutableListOf<String>()

    private fun drain(result: DrainResult) = BacklogDrain {
        events += "drain"
        result
    }

    private suspend fun runDrains(vararg drains: BacklogDrain) = runBacklogDrains(drains.toList()) { events += "ready" }

    @Test
    fun `a run waits for readiness and then runs every drain`() = runTest {
        assertEquals(BackgroundSyncOutcome.CLEAR, runDrains(drain(DrainResult.CLEAR), drain(DrainResult.CLEAR)))
        assertEquals(listOf("ready", "drain", "drain"), events)
    }

    @Test
    fun `a retry in any drain asks for a retry`() = runTest {
        assertEquals(BackgroundSyncOutcome.RETRY, runDrains(drain(DrainResult.CLEAR), drain(DrainResult.RETRY)))
        assertEquals(BackgroundSyncOutcome.RETRY, runDrains(drain(DrainResult.RETRY), drain(DrainResult.LEFT)))
    }

    @Test
    fun `unsendable rows alone end the run as left`() = runTest {
        assertEquals(BackgroundSyncOutcome.LEFT, runDrains(drain(DrainResult.LEFT), drain(DrainResult.CLEAR)))
    }

    @Test
    fun `a drain that throws fails the run after the others still ran`() = runTest {
        recordingAppLog { lines ->
            val outcome = runDrains(BacklogDrain { error("boom") }, drain(DrainResult.RETRY))

            assertEquals(BackgroundSyncOutcome.FAILED, outcome)
            assertEquals(listOf("ready", "drain"), events)
            assertEquals(1, lines.count { it.tag == "SyncWorker" && it.message == "sync backlog drain failed" })
        }
    }

    @Test
    fun `a cancelled drain cancels the run`() = runTest {
        assertFailsWith<CancellationException> {
            runDrains(BacklogDrain { throw CancellationException("expired") }, drain(DrainResult.CLEAR))
        }
        assertEquals(listOf("ready"), events)
    }

    @Test
    fun `readiness returns at once while signed out`() = runTest {
        val sync = FakeSyncRoles()

        awaitBackgroundSyncReady(sync, sync, sync)

        assertEquals(0L, testScheduler.currentTime)
    }

    @Test
    fun `readiness waits for the children and the dependents lists`() = runTest {
        val sync = FakeSyncRoles().apply { currentUid.value = "uid-1" }
        val ready = async { awaitBackgroundSyncReady(sync, sync, sync) }
        runCurrent()
        assertFalse(ready.isCompleted)

        sync.linkedChildrenLoaded.value = true
        runCurrent()
        assertFalse(ready.isCompleted)

        sync.dependentsSettled.value = true
        runCurrent()
        assertTrue(ready.isCompleted)
    }

    @Test
    fun `readiness gives up on the lists after the timeout`() = runTest {
        val sync = FakeSyncRoles().apply { currentUid.value = "uid-1" }
        val ready = async { awaitBackgroundSyncReady(sync, sync, sync) }

        advanceTimeBy(BackgroundSyncCadence.READY_TIMEOUT - 1.milliseconds)
        assertFalse(ready.isCompleted)
        advanceTimeBy(2.milliseconds)
        assertTrue(ready.isCompleted)
    }

    @Test
    fun `a run during an account deletion sends no row of either queue and the end of a deletion that kept the account sends them`() = runTest {
        val sync = FakeSyncRoles().apply { currentUid.value = "uid-1" }
        val profile = FakeUserProfileRepository()
        val guard = AccountDeletionGuard()
        val cleanups = FakePendingCleanupRepository()
        cleanups.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(PendingRemoteCleanup.KIND_DELETE_SYMPTOM_MARK, 9L, null, 1L))
        val rows = mutableListOf<OutboxRow>(OutboxRow.Symptom(SymptomMark(id = 11L, date = "2026-06-15", notes = "🤧", updatedAt = 500L)))
        val (outboxFlusher, cleanupFlusher) = realFlushers(sync, profile, guard, cleanups, rows)
        val release = CompletableDeferred<Unit>()
        val deletion = async {
            guard.runIfFree(false) {
                release.await()
                false
            }
        }
        runCurrent()

        assertEquals(BackgroundSyncOutcome.LEFT, runBacklogDrains(listOf(outboxFlusher, cleanupFlusher)) {})
        runCurrent()
        assertEquals(emptyList(), sync.calls, "nothing written into the account being deleted")
        assertEquals(1, rows.size)
        assertEquals(1, cleanups.cleanups.size)

        release.complete(Unit)
        deletion.await()
        runCurrent()
        assertEquals(setOf("uploadSymptomMarkAwait", "deleteSymptomMarkRemoteAwait"), sync.calls.mapTo(HashSet()) { it.name })
        assertTrue(rows.isEmpty())
        assertTrue(cleanups.cleanups.isEmpty())
    }

    private fun TestScope.realFlushers(
        sync: FakeSyncRoles,
        profile: FakeUserProfileRepository,
        guard: AccountDeletionGuard,
        cleanups: FakePendingCleanupRepository,
        rows: MutableList<OutboxRow>,
    ): Pair<OutboxFlusher, PendingRemoteCleanupFlusher> {
        val closedCheck = RestoredQueueCheck({ true }, {}, { Long.MAX_VALUE })
        val cleanupFlusher = PendingRemoteCleanupFlusher(
            backgroundScope,
            cleanups,
            FakeDiaryEntryRepository(),
            FakeSymptomCatalogRepository(),
            FakeDayMarkRepository(),
            sync,
            sync,
            sync,
            profile,
            sync,
            sync,
            sync,
            sync,
            closedCheck,
            clock = { 1L },
            deletionGuard = guard
        )
        val outbox = object : IOutboxRepository by outbox(MutableStateFlow(0)) {
            override suspend fun getPendingRows(): List<OutboxRow> = rows.toList()
            override suspend fun isUnchanged(row: OutboxRow) = row in rows
            override suspend fun markSynced(row: OutboxRow) = rows.remove(row)
        }
        val outboxFlusher = OutboxFlusher(
            backgroundScope,
            outbox,
            FakeDiaryEntryRepository(),
            FakeSymptomCatalogRepository(),
            FakeMedicationRepository(),
            sync,
            sync,
            sync,
            profile,
            sync,
            sync,
            sync,
            closedCheck,
            FakeMedicationReminderScheduler(),
            cleanupFlusher.remoteDeletes,
            DefaultClock(),
            guard
        )
        return outboxFlusher to cleanupFlusher
    }

    @Test
    fun `the backlog is undecided while signed out and counts rows and cleanups once signed in`() = runTest {
        val sync = FakeSyncRoles()
        val profile = FakeUserProfileRepository()
        val cleanups = FakePendingCleanupRepository()
        val pendingRows = MutableStateFlow(2)
        val backlog = syncBacklog(sync, profile, outbox(pendingRows), cleanups)

        assertNull(backlog.first())

        sync.currentUid.value = "uid-1"
        assertEquals(2, backlog.first())

        cleanups.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(PendingRemoteCleanup.KIND_DELETE_SYMPTOM_MARK, 9L, null, 1L))
        assertEquals(3, backlog.first())

        pendingRows.value = 0
        assertEquals(1, backlog.first())
    }

    @Test
    fun `a closed account has no backlog`() = runTest {
        val sync = FakeSyncRoles().apply { currentUid.value = "uid-1" }
        val profile = FakeUserProfileRepository().apply { save(get().copy(isInactive = true)) }

        assertEquals(0, syncBacklog(sync, profile, outbox(MutableStateFlow(4)), FakePendingCleanupRepository()).first())
    }

    @Test
    fun `going to the background asks for the one-time run with a backlog and the periodic one for reminders`() {
        assertEquals(BackgroundSyncCadence.FIRST_RUN_DELAY_SECONDS, BackgroundSyncCadence.onBackground(backlog = 1, remindersPlanned = false))
        assertEquals(BackgroundSyncCadence.FIRST_RUN_DELAY_SECONDS, BackgroundSyncCadence.onBackground(backlog = 1, remindersPlanned = true))
        assertEquals(BackgroundSyncCadence.PERIOD_SECONDS, BackgroundSyncCadence.onBackground(backlog = 0, remindersPlanned = true))
        assertEquals(BackgroundSyncCadence.PERIOD_SECONDS, BackgroundSyncCadence.onBackground(backlog = null, remindersPlanned = true))
    }

    @Test
    fun `an empty or undecided backlog without reminders never wakes the app`() {
        assertNull(BackgroundSyncCadence.onBackground(backlog = 0, remindersPlanned = false))
        assertNull(BackgroundSyncCadence.onBackground(backlog = null, remindersPlanned = false))
        assertNull(BackgroundSyncCadence.afterRun(BackgroundSyncOutcome.CLEAR, attempt = 0, remindersPlanned = false))
        assertNull(BackgroundSyncCadence.afterRun(BackgroundSyncOutcome.LEFT, attempt = 3, remindersPlanned = false))
    }

    @Test
    fun `a retry backs off exponentially up to the period`() {
        assertEquals(30L, BackgroundSyncCadence.afterRun(BackgroundSyncOutcome.RETRY, attempt = 0, remindersPlanned = false))
        assertEquals(60L, BackgroundSyncCadence.afterRun(BackgroundSyncOutcome.RETRY, attempt = 1, remindersPlanned = false))
        assertEquals(480L, BackgroundSyncCadence.afterRun(null, attempt = 4, remindersPlanned = false))
        assertEquals(BackgroundSyncCadence.PERIOD_SECONDS, BackgroundSyncCadence.afterRun(BackgroundSyncOutcome.RETRY, attempt = 5, remindersPlanned = false))
        assertEquals(BackgroundSyncCadence.PERIOD_SECONDS, BackgroundSyncCadence.afterRun(BackgroundSyncOutcome.RETRY, attempt = 40, remindersPlanned = false))
    }

    @Test
    fun `a failed run leaves the periodic run and planned reminders keep it`() {
        assertEquals(BackgroundSyncCadence.PERIOD_SECONDS, BackgroundSyncCadence.afterRun(BackgroundSyncOutcome.FAILED, attempt = 0, remindersPlanned = false))
        assertEquals(BackgroundSyncCadence.PERIOD_SECONDS, BackgroundSyncCadence.afterRun(BackgroundSyncOutcome.CLEAR, attempt = 0, remindersPlanned = true))
        assertEquals(30L, BackgroundSyncCadence.afterRun(BackgroundSyncOutcome.RETRY, attempt = 0, remindersPlanned = true))
    }

    @Test
    fun `the backoff stops at the five hour cap of WorkManager`() {
        assertEquals(30L, BackgroundSyncCadence.backoffSeconds(0))
        assertEquals(30L, BackgroundSyncCadence.backoffSeconds(-1))
        assertEquals(15_360L, BackgroundSyncCadence.backoffSeconds(9))
        assertEquals(BackgroundSyncCadence.MAX_BACKOFF_SECONDS, BackgroundSyncCadence.backoffSeconds(10))
        assertEquals(BackgroundSyncCadence.MAX_BACKOFF_SECONDS, BackgroundSyncCadence.backoffSeconds(Int.MAX_VALUE))
    }

    private fun outbox(pendingRows: MutableStateFlow<Int>) = object : IOutboxRepository {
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
}
