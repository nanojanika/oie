package ee.nano.ui.diary

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.RemovedMedicationCourse
import ee.nano.ui.common.UndoController
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakePollenRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.calendarViewModel
import ee.nano.testsupport.selectedContextRepository
import ee.nano.testsupport.today
import ee.nano.util.AppLanguage
import ee.nano.util.DateUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import kotlin.test.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MedicationCourseUndoTest {

    private val dispatcher = StandardTestDispatcher()
    private val profiles = FakeUserProfileRepository()
    private val sync = FakeSyncRoles().apply { currentUid.value = "me" }
    private val collectors = CoroutineScope(dispatcher)
    private val undo = UndoController(collectors)

    private val today = DateUtils.today()
    private val yesterday = DateUtils.addDays(today, -1)
    private val record = MedicationRecord(id = 7, name = "Zyrtec", createdAt = 1L)
    private val course = MedicationEntry(id = 1, medicationId = 7, startDate = DateUtils.addDays(today, -3), endDate = today, createdAt = 111L)
    private val taken = MedicationTakenLog(id = 5, medicationEntryId = 1, date = yesterday, takenAt = 1L)

    init {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        collectors.cancel()
        Dispatchers.resetMain()
    }

    private fun viewModel(medications: FakeMedicationRepository): CalendarViewModel {
        val vm = calendarViewModel(
            medications = medications,
            pollenRepo = FakePollenRepository(emptyList()),
            reminderScheduler = FakeMedicationReminderScheduler(),
            profileStore = profiles,
            sync = sync,
            contextRepo = selectedContextRepository(profiles),
        )
        collectors.launch { vm.uiState.collect {} }
        settle()
        vm.setTakenLogsShown(true)
        settle()
        return vm
    }

    private fun settle() = dispatcher.scheduler.runCurrent()

    private fun CalendarViewModel.courseIds() = uiState.value.mergedEntries.map { it.id }

    private fun deleteOffered(vm: CalendarViewModel, entry: MedicationEntry): RemovedMedicationCourse {
        var removed: RemovedMedicationCourse? = null
        vm.deleteMedicationEntry(entry) { gone ->
            removed = gone
            offerCourseRestore(undo, gone, AppLanguage.ET, vm::shownPersonKey, vm::restoreMedicationCourse)
        }
        settle()
        return requireNotNull(removed) { "the delete offered nothing to restore" }
    }

    @Test
    fun `a deleted course is offered back as ravimikuur kustutatud with taasta`() {
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(course), takenLogs = listOf(taken))
        val vm = viewModel(medications)

        deleteOffered(vm, course)

        assertTrue(vm.courseIds().isEmpty())
        val offer = assertNotNull(undo.pending.value)
        assertEquals("Ravimikuur kustutatud" to "Taasta", offer.message to offer.actionLabel)
    }

    @Test
    fun `taasta brings the course back with its taken doses into the open day sheet`() {
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(course), takenLogs = listOf(taken))
        val vm = viewModel(medications)
        assertEquals(listOf(yesterday), vm.uiState.value.medicationTakenLogs.map { it.date })
        deleteOffered(vm, course)
        assertTrue(vm.uiState.value.medicationTakenLogs.isEmpty())

        runBlocking { undo.undo() }
        settle()

        assertEquals(listOf(course.id), vm.courseIds())
        assertEquals(111L, medications.entries.single().createdAt)
        assertEquals(listOf(yesterday), vm.uiState.value.medicationTakenLogs.map { it.date })
    }

    @Test
    fun `a new course is offered back as ravimikuur lisatud with vota tagasi, which removes it`() {
        val medications = FakeMedicationRepository(records = listOf(record))
        val vm = viewModel(medications)
        var added: MedicationEntry? = null

        vm.insertMedicationEntry(course.copy(id = 0), record) { saved ->
            added = saved
            offerCourseAddUndo(undo, saved, AppLanguage.ET, vm::shownPersonKey) { vm.deleteMedicationEntry(it) }
        }
        settle()

        val saved = requireNotNull(added) { "saving offered nothing to take back" }
        assertEquals(listOf(saved.id), vm.courseIds())
        val offer = undo.pending.value!!
        assertEquals("Ravimikuur lisatud" to "Võta tagasi", offer.message to offer.actionLabel)

        runBlocking { undo.undo() }
        settle()

        assertTrue(vm.courseIds().isEmpty())
        assertTrue(medications.entries.isEmpty())
    }

    @Test
    fun `a refused save offers nothing to take back`() {
        val medications = FakeMedicationRepository(records = listOf(record))
        val vm = viewModel(medications)
        var offered = false

        vm.insertMedicationEntry(course.copy(id = 0, endDate = DateUtils.addDays(course.startDate, -1)), record) { offered = true }
        settle()

        assertTrue(!offered && medications.entries.isEmpty())
    }
}
