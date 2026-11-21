package ee.nano.ui.diary

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakePollenRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.calendarViewModel
import ee.nano.testsupport.remoteWriteRouter
import ee.nano.testsupport.repoFile
import ee.nano.testsupport.selectedContextRepository
import ee.nano.ui.common.NoSharedSelection
import ee.nano.ui.common.UndoController
import ee.nano.util.AppLanguage
import ee.nano.util.DateUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StudyVariantEquivalenceTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private data class EntryRecord(
        val where: String,
        val person: String?,
        val date: String,
        val slot: TimeSlot,
        val hour: Int?,
        val symptoms: Map<Long, Int?>,
        val notes: String,
        val station: Int,
        val overall: Int
    )

    private data class MarkRecord(val where: String, val person: String?, val date: String?)

    private data class CourseRecord(
        val where: String,
        val person: String?,
        val medicationId: Long,
        val start: String,
        val end: String?,
        val status: MedicationStatus,
        val reminder: Boolean,
        val type: ReminderType,
        val interval: Int,
        val weekdays: String,
        val time: String
    )

    private data class Records(val entries: List<EntryRecord>, val marks: List<MarkRecord>, val courses: List<CourseRecord>)

    private inner class World(person: PersonTarget) {
        val clock = TestClock("2026-05-15T09:00:00Z")
        val sync = FakeSyncRoles().apply {
            currentUid.value = ME
            isAvailable.value = true
            linkedChildren.value = listOf(LinkedChild(uid = MARI, nickname = "Mari", avatar = "🦊", colorIndex = 0))
            linkedChildrenLoaded.value = true
            dependents.value = listOf(DependentPerson(id = VANAEMA, nickname = "Vanaema", avatar = "👵", colorIndex = 1))
            dependentsSettled.value = true
        }
        val profiles = FakeUserProfileRepository()
        val catalog = FakeSymptomCatalogRepository(listOf(AEVASTAMINE, NOHU, KOHA))
        val dayMarks = FakeDayMarkRepository()
        val diary = FakeDiaryEntryRepository(dayMarks = dayMarks, catalog = catalog)
        val medications = FakeMedicationRepository(records = listOf(RAVIM_A))
        val contextRepo = selectedContextRepository(profiles)
        val viewModel = calendarViewModel(
            diaryEntries = diary,
            symptomCatalog = catalog,
            dayMarks = dayMarks,
            medications = medications,
            pollenRepo = FakePollenRepository(emptyList()),
            reminderScheduler = FakeMedicationReminderScheduler(),
            profileStore = profiles,
            sync = sync,
            remoteWrites = remoteWriteRouter(sync, profiles, symptomCatalog = catalog, clock = clock),
            contextRepo = contextRepo,
            writeClock = clock,
            todayProvider = { TODAY }
        )
        val undo = UndoController(TestScope(dispatcher))

        init {
            contextRepo.transformContext { it.copy(activePerson = person) }
            settle()
            val shown = state()
            viewModel.setActiveTargetUid(shown.activeTargetUid, shown.activeTargetName)
            settle()
        }

        fun settle() = repeat(SETTLE_ROUNDS) { dispatcher.scheduler.runCurrent() }

        fun state(): CalendarSectionState = viewModel.refreshUiState().value

        fun actions(state: CalendarSectionState = state()): CalendarSectionActions = buildCalendarSectionActions(
            viewModel = viewModel,
            selection = NoSharedSelection,
            state = state,
            onLanguageChanged = {},
            onSubTabChanged = {},
            onUpdateHeader = {},
            setShowMedicationPicker = {},
            setEditingEntryId = {},
            setSelectedDateForEntry = {},
            setShowDayMedicationsDialog = {},
            setSelectedDateStr = {},
            setShowManageTakenLogs = {}
        )

        fun open(date: String): DiaryInitialData {
            actions().onDayTap(date)
            settle()
            return checkNotNull(viewModel.selectedDay.value) { "the day $date did not open" }
        }

        fun offer(removed: RemovedDayMark) {
            val shown = actions()
            offerDayMarkRestore(undo, removed, AppLanguage.ET, shown.currentPersonKey, shown.onRestoreDayMark)
        }

        fun takeUndo() {
            TestScope(dispatcher).launch { undo.undo() }
            settle()
        }

        fun tapMarkedDayInA(date: String) {
            val shown = state()
            val acts = actions(shown)
            when (resolveSymptomDayTapAction(
                isReadOnly = shown.isSymptomTabReadOnly,
                activeTargetUid = shown.activeTargetUid,
                date = date,
                localMarkedDates = shown.localMarkedDates,
                remoteOwnSymptomDates = shown.remoteOwnSymptomDates
            )) {
                SymptomDayTapAction.NONE -> Unit
                SymptomDayTapAction.DELEGATE -> acts.onSymptomDayTap(date, ::offer)
                SymptomDayTapAction.TOGGLE_LOCAL -> acts.onToggleSymptomMark(date, null, ::offer)
            }
            settle()
        }

        fun saveEntryInA(date: String, slot: TimeSlot, notes: String, symptoms: Map<Long, Int>) {
            val data = open(date)
            val entry = buildDiaryEntryForSave(
                initialData = data,
                timeSlot = slot,
                hour = null,
                overallSeverity = data.existingEntry?.overallSeverity ?: A_NEW_ENTRY_SEVERITY,
                notes = notes,
                stationId = PollenStation.fromIdOrDefault(data.stationId).id
            )
            actions().onSaveDiaryEntry(entry, symptoms.map { (sid, sev) -> DiarySymptom(0, sid, sev) }, data.initialAllergens)
            settle()
        }

        fun saveCourseInA(medicationId: Long, start: String, end: String?) {
            actions().onAddMedicationEntry(null)
            val picker = pickerState(clock, medicationId, start, end)
            actions().onSaveMedicationEntry(MedicationCourseEntry.build(picker.courseInput(), null, picker.today()))
            settle()
        }

        fun saveInB(date: String, onRemoved: (RemovedDayMark) -> Unit = {}, edit: (UnifiedEntryForm) -> UnifiedEntryForm): Set<MedicationCourseError> {
            val data = open(date)
            val shown = state()
            val opened = UnifiedEntryForm.opened(data)
            val acts = actions(shown)
            val result = saveUnifiedEntry(
                UnifiedSaveRequest(data, opened, edit(opened), shown.allSymptoms + data.syncedSymptomRecords, shown, TODAY),
                acts,
                onRemoved
            )
            if (result == UnifiedSaveResult.Done) acts.onDismissDiarySheet()
            settle()
            return result.errors()
        }

        fun records(): Records = runBlocking {
            val localEntries = diary.entries.map { entry ->
                val rows = diary.getEntryWithRowsForDate(entry.date, entry.targetUid)
                entry.record("room", entry.targetUid, rows?.symptoms.orEmpty().associate { it.symptomId to it.severity })
            }
            @Suppress("UNCHECKED_CAST")
            val sentEntries = sync.calls.filter { it.name == "uploadDiaryEntryFull" }.map { call ->
                (call.args[1] as DiaryEntry).record("sent", call.args[0] as String, (call.args[2] as List<DiarySymptom>).associate { it.symptomId to it.severity })
            }
            val localMarks = dayMarks.symptomMarks.map { MarkRecord("room", it.targetUid, it.date) }
            val sentMarks = sync.calls.mapNotNull { call ->
                when (call.name) {
                    "uploadSymptomMark" -> MarkRecord("sent", call.args[0] as String, (call.args[1] as SymptomMark).date)
                    "uploadDependentSymptomMark" -> MarkRecord("sent", call.args[1] as String, (call.args[2] as SymptomMark).date)
                    "deleteSymptomMarkRemoteAwait" -> MarkRecord("deleted", call.args[0] as String, null)
                    else -> null
                }
            }
            val localCourses = medications.entries.map { it.record("room", it.targetUid) }
            val sentCourses = sync.calls.filter { it.name == "uploadMedicationEntry" }.map { (it.args[1] as MedicationEntry).record("sent", it.args[0] as String) }
            Records(
                entries = (localEntries + sentEntries).sortedBy { it.toString() },
                marks = (localMarks + sentMarks).sortedBy { it.toString() },
                courses = (localCourses + sentCourses).sortedBy { it.toString() }
            )
        }
    }

    private fun DiaryEntry.record(where: String, person: String?, symptoms: Map<Long, Int?>) =
        EntryRecord(where, person, date, timeSlot, hour, symptoms, notes, stationId, overallSeverity)

    private fun MedicationEntry.record(where: String, person: String?) = CourseRecord(
        where, person, medicationId, startDate, endDate, status, reminderEnabled, reminderType, reminderIntervalDays, reminderWeekdays, reminderTime
    )

    private fun doTask(person: PersonTarget, task: World.() -> Unit): Records = World(person).apply(task).records()

    @Test
    fun `the child task stores the same marked day in A and in B`() {
        val a = doTask(PersonTarget.Self) {
            tapMarkedDayInA(X)
            tapMarkedDayInA(X)
            takeUndo()
        }
        val b = doTask(PersonTarget.Self) {
            assertTrue(saveInB(X) { it.copy(marked = true) }.isEmpty())
            var removed: RemovedDayMark? = null
            assertTrue(saveInB(X, onRemoved = { removed = it }) { it.copy(marked = false) }.isEmpty())
            offer(checkNotNull(removed) { "turning the marked day off reported no removal" })
            takeUndo()
        }

        assertEquals(a, b)
        assertEquals(listOf(MarkRecord("room", null, X)), b.marks.filter { it.where == "room" })
        assertTrue(b.entries.isEmpty())
        assertTrue(b.courses.isEmpty())
    }

    @Test
    fun `the adult task stores the same entry and course in A and in B`() {
        val a = doTask(PersonTarget.Self) {
            saveEntryInA(X, TimeSlot.MORNING, NOTE, mapOf(AEVASTAMINE.id to 4))
            saveCourseInA(RAVIM_A.id, X, Y)
        }
        val b = doTask(PersonTarget.Self) {
            val errors = saveInB(X) {
                it.copy(
                    timeSlot = TimeSlot.MORNING,
                    notes = NOTE,
                    symptoms = mapOf(AEVASTAMINE.id to 4),
                    medicationId = RAVIM_A.id,
                    endDisplay = DateUtils.isoToDisplay(Y)
                )
            }
            assertTrue(errors.isEmpty())
        }

        assertEquals(a, b)
        val entry = b.entries.single { it.where == "room" }
        assertEquals(null, entry.person)
        assertEquals(X, entry.date)
        assertEquals(TimeSlot.MORNING, entry.slot)
        assertEquals(mapOf<Long, Int?>(AEVASTAMINE.id to 4), entry.symptoms)
        assertEquals(NOTE, entry.notes)
        assertEquals(A_NEW_ENTRY_SEVERITY, entry.overall)
        val course = b.courses.single { it.where == "room" }
        assertEquals(RAVIM_A.id, course.medicationId)
        assertEquals(X to Y, course.start to course.end)
        assertEquals(MedicationStatus.ACTIVE, course.status)
        assertEquals(false, course.reminder)
        assertTrue(b.marks.isEmpty())
    }

    @Test
    fun `the parent task stores the same entry under Mari in A and in B and nothing for the parent`() {
        val a = doTask(PersonTarget.LinkedChild(MARI)) { saveEntryInA(X, TimeSlot.FULL_DAY, "", mapOf(NOHU.id to 3)) }
        val b = doTask(PersonTarget.LinkedChild(MARI)) { assertTrue(saveInB(X) { it.copy(symptoms = mapOf(NOHU.id to 3)) }.isEmpty()) }

        assertEquals(a, b)
        assertTrue(b.entries.isNotEmpty())
        assertTrue("every entry is Mari's: ${b.entries}", b.entries.all { it.person == MARI })
        assertTrue(b.entries.all { it.symptoms == mapOf<Long, Int?>(NOHU.id to 3) && it.date == X })
        assertTrue(b.marks.isEmpty())
        assertTrue(b.courses.isEmpty())
    }

    @Test
    fun `the caregiver task stores the same marked day and entry under Vanaema in A and in B`() {
        val a = doTask(PersonTarget.ManagedDependent(VANAEMA)) {
            tapMarkedDayInA(X)
            saveEntryInA(X, TimeSlot.FULL_DAY, "", mapOf(KOHA.id to 3))
        }
        val b = doTask(PersonTarget.ManagedDependent(VANAEMA)) {
            assertTrue(saveInB(X) { it.copy(marked = true, symptoms = mapOf(KOHA.id to 3)) }.isEmpty())
        }

        assertEquals(a, b)
        assertEquals(listOf(MarkRecord("sent", VANAEMA, X)), b.marks)
        assertTrue(b.entries.isNotEmpty())
        assertTrue("every entry is Vanaema's: ${b.entries}", b.entries.all { it.person == VANAEMA })
        assertTrue(b.entries.all { it.symptoms == mapOf<Long, Int?>(KOHA.id to 3) })
    }

    @Test
    fun `a course error in B writes nothing at all`() {
        val records = doTask(PersonTarget.Self) {
            val errors = saveInB(X) {
                it.copy(
                    marked = true,
                    symptoms = mapOf(AEVASTAMINE.id to 4),
                    medicationId = RAVIM_A.id,
                    endDisplay = "01.05.2026"
                )
            }
            assertEquals(setOf(MedicationCourseError.END_BEFORE_START), errors)
            val unreal = saveInB(X) { it.copy(medicationId = RAVIM_A.id, startDisplay = "31.02.2026") }
            assertEquals(setOf(MedicationCourseError.START_DATE), unreal)
        }

        assertEquals(Records(emptyList(), emptyList(), emptyList()), records)
    }

    @Test
    fun `the A side uses A's own new-entry severity`() {
        val sheet = repoFile("shared/src/commonMain/kotlin/ee/nano/ui/diary/DiaryEntrySheet.kt").readText()

        assertTrue(sheet.contains("val overallSeverity = initialData.existingEntry?.overallSeverity ?: $A_NEW_ENTRY_SEVERITY"))
        assertEquals(A_NEW_ENTRY_SEVERITY, NEW_ENTRY_OVERALL_SEVERITY)
    }

    private fun UnifiedSaveResult.errors(): Set<MedicationCourseError> = (this as? UnifiedSaveResult.Invalid)?.errors.orEmpty()

    private companion object {
        const val ME = "me"
        const val MARI = "mari"
        const val VANAEMA = "vanaema"
        const val TODAY = "2026-05-15"
        const val X = "2026-05-04"
        const val Y = "2026-05-20"
        const val NOTE = "aevastasin hommikul"
        const val SETTLE_ROUNDS = 5
        const val A_NEW_ENTRY_SEVERITY = 5
        val AEVASTAMINE = SymptomRecord(id = 11L, nameEt = "Aevastamine", icon = "🤧")
        val NOHU = SymptomRecord(id = 12L, nameEt = "Nohu", icon = "👃")
        val KOHA = SymptomRecord(id = 13L, nameEt = "Köha", icon = "😷")
        val RAVIM_A = MedicationRecord(id = 21L, name = "Ravim A", createdAt = 1L)
    }
}
