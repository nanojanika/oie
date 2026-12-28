package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SyncState
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeMedicationReminderScheduler.Call
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.StatusChange
import ee.nano.testsupport.medicationStatusesSent
import ee.nano.testsupport.remoteCleanupFlusher
import ee.nano.testsupport.remoteWriteRouter
import ee.nano.testsupport.statusChangesQueued
import ee.nano.testsupport.virtualTimeAppScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class SyncMedicationStatusesUseCaseTest {

    private val record = MedicationRecord(id = 7, name = "Zyrtec", createdAt = 1L)
    private val sync = FakeSyncRoles().apply { currentUid.value = "me" }
    private val profile = FakeUserProfileRepository()
    private val cleanups = FakePendingCleanupRepository()
    private val router = remoteWriteRouter(
        sync,
        profile,
        remoteDeletes = remoteCleanupFlusher(sync, profile, pendingCleanups = cleanups, scope = virtualTimeAppScope()).remoteDeletes
    )

    private fun sweep(medications: FakeMedicationRepository, scheduler: FakeMedicationReminderScheduler) =
        SyncMedicationStatusesUseCase(medications, scheduler, router)

    @Test
    fun `it runs at start and again on each new day, completing finished courses and cancelling their alarms`() {
        val finishedYesterday = MedicationEntry(id = 1, medicationId = 7, startDate = "2026-05-01", endDate = "2026-05-01", createdAt = 1L)
        val endsTomorrow = MedicationEntry(id = 2, medicationId = 7, startDate = "2026-05-01", endDate = "2026-05-03", createdAt = 1L)
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(finishedYesterday, endsTomorrow))
        val scheduler = FakeMedicationReminderScheduler()
        val scope = TestScope(StandardTestDispatcher())
        var day = "2026-05-02"

        val job = sweep(medications, scheduler).startDaily(scope, today = { day }, checkEvery = 1.seconds)
        scope.testScheduler.runCurrent()
        assertEquals(MedicationStatus.COMPLETED, medications.entries.first { it.id == 1L }.status)
        assertEquals(MedicationStatus.ACTIVE, medications.entries.first { it.id == 2L }.status)
        assertTrue(scheduler.cancelledKeys.any { it.first == 1L })

        day = "2026-05-04"
        scope.testScheduler.advanceTimeBy(1_001.milliseconds)
        scope.testScheduler.runCurrent()
        assertEquals(MedicationStatus.COMPLETED, medications.entries.first { it.id == 2L }.status)
        job.cancel()
    }

    @Test
    fun `it stores each course's status on the day, and cancels the alarm only of the courses it completes`() = runBlocking {
        val started = MedicationEntry(id = 1, medicationId = 7, startDate = "2026-05-01", status = MedicationStatus.PLANNED, createdAt = 1L, updatedAt = 11L)
        val moved = MedicationEntry(id = 2, medicationId = 7, startDate = "2026-06-01", createdAt = 1L)
        val ended = MedicationEntry(
            id = 3,
            medicationId = 7,
            startDate = "2026-04-01",
            endDate = "2026-04-30",
            status = MedicationStatus.PLANNED,
            createdAt = 1L,
            updatedAt = 13L
        )
        val done =
            MedicationEntry(id = 4, medicationId = 7, startDate = "2026-05-02", endDate = "2026-05-02", status = MedicationStatus.COMPLETED, createdAt = 1L)
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(started, moved, ended, done))
        val scheduler = FakeMedicationReminderScheduler()

        sweep(medications, scheduler)("2026-05-02")

        assertEquals(
            listOf(MedicationStatus.ACTIVE, MedicationStatus.PLANNED, MedicationStatus.COMPLETED, MedicationStatus.COMPLETED),
            medications.entries.sortedBy { it.id }.map { it.status }
        )
        assertEquals(listOf(Call.CancelEntry(ended.copy(status = MedicationStatus.COMPLETED))), scheduler.calls)
        assertEquals(
            "each move forward is queued for the remote copy, status only, with its stamp; the move back to planned is not",
            listOf(StatusChange(null, 1L, MedicationStatus.ACTIVE, 11L), StatusChange(null, 3L, MedicationStatus.COMPLETED, 13L)),
            cleanups.statusChangesQueued.sortedBy { it.courseId }
        )
        assertEquals(
            "and sent to the signed-in owner at once, the rows dropped",
            listOf(StatusChange("me", 1L, MedicationStatus.ACTIVE, 11L), StatusChange("me", 3L, MedicationStatus.COMPLETED, 13L)),
            sync.medicationStatusesSent.sortedBy { it.courseId }
        )
        assertTrue(cleanups.cleanups.isEmpty())
        assertEquals("never a full upload", 0, sync.calls.count { it.name == "uploadMedicationEntry" })
    }

    @Test
    fun `a status change goes to the course's person under its canonical id, not for an unsent edit`() = runBlocking {
        sync.dependents.value = listOf(DependentPerson(id = "dep", nickname = "Vanaisa", avatar = "👴", colorIndex = 0))
        val adopted = MedicationEntry(
            id = 1,
            medicationId = 7,
            startDate = "2026-04-01",
            endDate = "2026-04-30",
            remoteId = 900,
            targetUid = "dep",
            createdAt = 1L,
            updatedAt = 5L
        )
        val edited = MedicationEntry(id = 2, medicationId = 7, startDate = "2026-04-01", endDate = "2026-04-30", syncState = SyncState.PENDING, createdAt = 1L)
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(adopted, edited))

        sweep(medications, FakeMedicationReminderScheduler())("2026-05-02")

        assertEquals(listOf(MedicationStatus.COMPLETED, MedicationStatus.COMPLETED), medications.entries.sortedBy { it.id }.map { it.status })
        assertEquals(listOf(StatusChange("dep", 900L, MedicationStatus.COMPLETED, 5L)), cleanups.statusChangesQueued)
        assertEquals(listOf(StatusChange("dep", 900L, MedicationStatus.COMPLETED, 5L)), sync.medicationStatusesSent)
    }

    @Test
    fun `a closed account stores the status and keeps the change queued, unsent`() = runBlocking {
        profile.save(profile.get().copy(isInactive = true))
        val ended = MedicationEntry(id = 1, medicationId = 7, startDate = "2026-04-01", endDate = "2026-04-30", createdAt = 1L)
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(ended))

        sweep(medications, FakeMedicationReminderScheduler())("2026-05-02")

        assertEquals(MedicationStatus.COMPLETED, medications.entries.single().status)
        assertEquals(1, cleanups.cleanups.size)
        assertTrue(sync.medicationStatusesSent.isEmpty())
    }

    @Test
    fun `before sign-in the change waits in the queue and goes out on the next flush`() = runBlocking {
        sync.currentUid.value = null
        val ended = MedicationEntry(id = 1, medicationId = 7, startDate = "2026-04-01", endDate = "2026-04-30", createdAt = 1L, updatedAt = 8L)
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(ended))
        val flusher = remoteCleanupFlusher(sync, profile, pendingCleanups = cleanups, scope = virtualTimeAppScope())
        val sweepWithFlusher = SyncMedicationStatusesUseCase(
            medications,
            FakeMedicationReminderScheduler(),
            remoteWriteRouter(sync, profile, remoteDeletes = flusher.remoteDeletes)
        )

        sweepWithFlusher("2026-05-02")
        assertTrue(sync.medicationStatusesSent.isEmpty())
        assertEquals(1, cleanups.cleanups.size)

        sync.currentUid.value = "me"
        flusher.drain()

        assertEquals(listOf(StatusChange("me", 1L, MedicationStatus.COMPLETED, 8L)), sync.medicationStatusesSent)
        assertTrue(cleanups.cleanups.isEmpty())
    }

    @Test
    fun `a status that arrived from another device is not sent back`() = runBlocking {
        val local = MedicationEntry(
            id = 1,
            medicationId = 7,
            startDate = "2026-04-01",
            endDate = "2026-04-30",
            remoteId = 900,
            status = MedicationStatus.ACTIVE,
            createdAt = 1L
        )
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(local))
        medications.adoptMedicationEntry(local.copy(id = 900, remoteId = null, status = MedicationStatus.COMPLETED, updatedAt = 20L), record, targetUid = null)

        sweep(medications, FakeMedicationReminderScheduler())("2026-05-02")
        sweep(medications, FakeMedicationReminderScheduler())("2026-05-02")

        assertEquals(MedicationStatus.COMPLETED, medications.entries.single().status)
        assertTrue(cleanups.statusChangesQueued.isEmpty())
        assertTrue(sync.medicationStatusesSent.isEmpty())
    }
}
