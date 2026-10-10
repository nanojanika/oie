package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeMedicationReminderScheduler.Call
import ee.nano.testsupport.FakeMedicationRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SyncMedicationStatusesUseCaseTest {

    private val record = MedicationRecord(id = 7, name = "Zyrtec", createdAt = 1L)

    @Test
    fun `it runs at start and again on each new day, completing finished courses and cancelling their alarms`() {
        val finishedYesterday = MedicationEntry(id = 1, medicationId = 7, startDate = "2026-05-01", endDate = "2026-05-01", createdAt = 1L)
        val endsTomorrow = MedicationEntry(id = 2, medicationId = 7, startDate = "2026-05-01", endDate = "2026-05-03", createdAt = 1L)
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(finishedYesterday, endsTomorrow))
        val scheduler = FakeMedicationReminderScheduler()
        val scope = TestScope(StandardTestDispatcher())
        var day = "2026-05-02"

        val job = SyncMedicationStatusesUseCase(medications, scheduler).startDaily(scope, today = { day }, checkEveryMillis = 1_000)
        scope.testScheduler.runCurrent()
        assertEquals(MedicationStatus.COMPLETED, medications.entries.first { it.id == 1L }.status)
        assertEquals(MedicationStatus.ACTIVE, medications.entries.first { it.id == 2L }.status)
        assertTrue(scheduler.cancelledKeys.any { it.first == 1L })

        day = "2026-05-04"
        scope.testScheduler.advanceTimeBy(1_001)
        scope.testScheduler.runCurrent()
        assertEquals(MedicationStatus.COMPLETED, medications.entries.first { it.id == 2L }.status)
        job.cancel()
    }

    @Test
    fun `it stores each course's status on the day, and cancels the alarm only of the courses it completes`() = runBlocking {
        val started = MedicationEntry(id = 1, medicationId = 7, startDate = "2026-05-01", status = MedicationStatus.PLANNED, createdAt = 1L)
        val moved = MedicationEntry(id = 2, medicationId = 7, startDate = "2026-06-01", createdAt = 1L)
        val ended = MedicationEntry(id = 3, medicationId = 7, startDate = "2026-04-01", endDate = "2026-04-30", status = MedicationStatus.PLANNED, createdAt = 1L)
        val done = MedicationEntry(id = 4, medicationId = 7, startDate = "2026-05-02", endDate = "2026-05-02", status = MedicationStatus.COMPLETED, createdAt = 1L)
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(started, moved, ended, done))
        val scheduler = FakeMedicationReminderScheduler()

        SyncMedicationStatusesUseCase(medications, scheduler)("2026-05-02")

        assertEquals(
            listOf(MedicationStatus.ACTIVE, MedicationStatus.PLANNED, MedicationStatus.COMPLETED, MedicationStatus.COMPLETED),
            medications.entries.sortedBy { it.id }.map { it.status }
        )
        assertEquals(listOf(Call.CancelEntry(ended.copy(status = MedicationStatus.COMPLETED))), scheduler.calls)
    }
}
