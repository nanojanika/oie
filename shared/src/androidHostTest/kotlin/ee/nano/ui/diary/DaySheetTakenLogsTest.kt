package ee.nano.ui.diary

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakePollenRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.calendarViewModel
import ee.nano.testsupport.selectedContextRepository
import ee.nano.testsupport.today
import ee.nano.util.DateUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DaySheetTakenLogsTest {

    private val dispatcher = StandardTestDispatcher()
    private val profiles = FakeUserProfileRepository()
    private val sync = FakeSyncRoles().apply { currentUid.value = "me" }
    private val collectors = CoroutineScope(dispatcher)

    private val today = DateUtils.today()
    private val yesterday = DateUtils.addDays(today, -1)
    private val record = MedicationRecord(id = 7, name = "Zyrtec", createdAt = 1L)
    private val course = MedicationEntry(id = 1, medicationId = 7, startDate = DateUtils.addDays(today, -3), endDate = today, createdAt = 1L)

    init {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        collectors.cancel()
        Dispatchers.resetMain()
    }

    private fun openSheet(medications: FakeMedicationRepository): Pair<CalendarViewModel, Job> {
        val vm = calendarViewModel(
            medications = medications,
            pollenRepo = FakePollenRepository(emptyList()),
            reminderScheduler = FakeMedicationReminderScheduler(),
            profileStore = profiles,
            sync = sync,
            contextRepo = selectedContextRepository(profiles),
        )
        val job = collectors.launch { vm.uiState.collect {} }
        settle()
        vm.setTakenLogsShown(true)
        settle()
        return vm to job
    }

    private fun settle() = dispatcher.scheduler.runCurrent()

    private fun CalendarViewModel.takenDays(): List<String> = uiState.value.medicationTakenLogs.map { it.date }

    @Test
    fun `a dose marked taken on an earlier day shows at once in the open day sheet`() {
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(course))
        val (vm, job) = openSheet(medications)
        assertTrue(vm.takenDays().isEmpty())

        vm.markMedicationTaken(course.id, yesterday)
        settle()

        assertEquals(listOf(yesterday), vm.takenDays())
        job.cancel()
    }

    @Test
    fun `undoing a dose that was taken when the sheet opened clears it from the sheet`() {
        val taken = MedicationTakenLog(id = 5, medicationEntryId = course.id, date = today, takenAt = 1L)
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(course), takenLogs = listOf(taken))
        val (vm, job) = openSheet(medications)
        assertEquals(listOf(today), vm.takenDays())

        vm.unmarkMedicationTaken(course.id, today)
        settle()

        assertTrue("the sheet still showed ${vm.takenDays()}", vm.takenDays().isEmpty())
        assertTrue(medications.takenLogs.isEmpty())

        vm.markMedicationTaken(course.id, today)
        settle()
        assertEquals(listOf(today), vm.takenDays())
        job.cancel()
    }

    @Test
    fun `undoing a dose on an earlier day clears it from the sheet`() {
        val taken = MedicationTakenLog(id = 5, medicationEntryId = course.id, date = yesterday, takenAt = 1L)
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(course), takenLogs = listOf(taken))
        val (vm, job) = openSheet(medications)
        assertEquals(listOf(yesterday), vm.takenDays())

        vm.unmarkMedicationTaken(course.id, yesterday)
        settle()

        assertTrue(vm.takenDays().isEmpty())
        job.cancel()
    }
}
