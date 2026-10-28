package ee.nano.ui.diary

import androidx.lifecycle.SavedStateHandle
import ee.nano.testsupport.today
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakePollenRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.calendarViewModel
import ee.nano.testsupport.repoFile
import ee.nano.testsupport.selectedContextRepository
import ee.nano.util.AppLanguage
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarUiStateTest {

    private val dispatcher = StandardTestDispatcher()
    private val profiles = FakeUserProfileRepository()
    private val context = selectedContextRepository(profiles)
    private val sync = FakeSyncRoles().apply { currentUid.value = "me" }

    init {
        Dispatchers.setMain(dispatcher)
    }

    private val collectors = CoroutineScope(dispatcher)

    @After
    fun tearDown() {
        collectors.cancel()
        Dispatchers.resetMain()
    }

    private fun viewModel(
        medications: FakeMedicationRepository = FakeMedicationRepository(),
        savedState: SavedStateHandle = SavedStateHandle(),
        diaryEntries: ee.nano.domain.repository.IDiaryEntryRepository = ee.nano.testsupport.FakeDiaryEntryRepository()
    ) = calendarViewModel(
        diaryEntries = diaryEntries,
        medications = medications,
        pollenRepo = FakePollenRepository(emptyList()),
        reminderScheduler = FakeMedicationReminderScheduler(),
        profileStore = profiles,
        sync = sync,
        contextRepo = context,
        savedState = savedState,
    )

    private fun CalendarViewModel.collect(): Job =
        collectors.launch { uiState.collect {} }.also { dispatcher.scheduler.runCurrent() }

    private fun settle() = dispatcher.scheduler.runCurrent()

    private fun show(target: PersonTarget) = context.transformContext { it.copy(activePerson = target) }

    @Test
    fun `the shown person comes from the context's active person`() {
        val child = LinkedChild(uid = "c1", nickname = "Mia", avatar = "🦊", colorIndex = 0)
        val marks = listOf(SymptomMark(id = 1, date = "2026-05-02", createdAt = 1L))
        val synced = CalendarSyncedInputs(
            context = SelectedAppContext(activePerson = PersonTarget.LinkedChild("c1")),
            linkedChildren = listOf(child),
            children = SyncedPersonMaps(symptomMarks = mapOf("c1" to marks))
        )

        val state = buildCalendarSectionState(synced, CalendarLocalInputs())

        assertEquals("c1", state.selectedChildUid)
        assertNull(state.selectedDependentId)
        assertEquals("c1", state.activeTargetUid)
        assertEquals("Mia", state.activeTargetName)
        assertFalse(state.showOwnData)
        assertEquals(marks, state.activeChildSymptomMarks)
        assertEquals(DiaryReadOnlyReason.None, state.readOnlyReason)

        val dependent = buildCalendarSectionState(
            synced.copy(
                context = SelectedAppContext(activePerson = PersonTarget.ManagedDependent("d1")),
                dependents = listOf(DependentPerson(id = "d1", nickname = "Isa", avatar = "👴", colorIndex = 0))
            ),
            CalendarLocalInputs()
        )
        assertEquals("d1", dependent.selectedDependentId)
        assertEquals("Isa", dependent.activeTargetName)
        assertEquals(emptyList<SymptomMark>(), dependent.activeChildSymptomMarks)
    }

    @Test
    fun `a child is read-only until the linked children arrive, and a closed one stays read-only`() {
        val loading = CalendarSyncedInputs(
            context = SelectedAppContext(activePerson = PersonTarget.LinkedChild("c1")),
            linkedChildrenLoaded = false
        )
        assertEquals(DiaryReadOnlyReason.ChildLoading, buildCalendarSectionState(loading, CalendarLocalInputs()).readOnlyReason)
        assertEquals("blank, never a placeholder saved into an alarm", "", buildCalendarSectionState(loading, CalendarLocalInputs()).activeTargetName)

        val closed = loading.copy(
            linkedChildrenLoaded = true,
            linkedChildren = listOf(LinkedChild(uid = "c1", nickname = "Mia", avatar = "🦊", colorIndex = 0, isInactive = true))
        )
        val state = buildCalendarSectionState(closed, CalendarLocalInputs())
        assertEquals(DiaryReadOnlyReason.ChildInactive("Mia"), state.readOnlyReason)
        assertTrue(state.isInactive)
        assertTrue(state.isSymptomTabReadOnly)
    }

    @Test
    fun `the owner's synced layer merges over Room's and its dates count without linked parents`() {
        val record = MedicationRecord(id = 7, name = "Zyrtec", createdAt = 1L)
        val today = DateUtils.today()
        val remoteEntry = MedicationEntry(id = 900, medicationId = 7, startDate = today, endDate = today, createdAt = 1L)
        val synced = CalendarSyncedInputs(
            profile = UserProfile(nickname = "Mari"),
            own = OwnSyncedRows(
                symptomMarks = listOf(SymptomMark(id = 1, date = today, createdAt = 1L)),
                medicationEntries = listOf(remoteEntry),
                medicationRecords = listOf(record)
            )
        )

        val own = buildCalendarSectionState(synced, CalendarLocalInputs(currentDay = today))
        assertTrue(own.showOwnData)
        assertEquals("Mari", own.activeTargetName)
        assertTrue(own.useRemoteOwnData)
        assertEquals(setOf(today), own.remoteOwnSymptomDates)
        assertEquals(listOf(remoteEntry), own.activeRemoteMedicationEntries)
        assertEquals(listOf(remoteEntry), own.mergedEntries)
        assertEquals(listOf(today), own.allMedicationDates)

        val local = MedicationEntry(id = 3, remoteId = 900, medicationId = 7, startDate = today, endDate = today, createdAt = 1L)
        val withRoom = buildCalendarSectionState(synced, CalendarLocalInputs(currentDay = today, allMedicationEntries = listOf(local), allMedications = listOf(record)))
        assertEquals(listOf(local), withRoom.mergedEntries)

        val child = buildCalendarSectionState(synced.copy(context = SelectedAppContext(activePerson = PersonTarget.LinkedChild("c1"))), CalendarLocalInputs(currentDay = today))
        assertFalse(child.useRemoteOwnData)
        assertEquals(emptySet<String>(), child.remoteOwnSymptomDates)
    }

    @Test
    fun `the owner's synced copy of a Room entry is drawn once, another phone's entry under its id too`() {
        val today = DateUtils.today()
        val sneeze = SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧")
        val cough = SymptomRecord(id = 2, nameEt = "Köha", icon = "😮‍💨")
        val room = DiaryEntry(id = 77, date = today, createdAt = 5)
        fun synced(createdAt: Long, symptom: Long) = DiaryEntryWithDetails(
            DiaryEntry(id = 77, date = today, createdAt = createdAt), listOf(DiarySymptom(77, symptom)), emptyList()
        )
        val synced = CalendarSyncedInputs(own = OwnSyncedRows(diaryDetails = listOf(synced(5, 1), synced(6, 2))))
        val local = CalendarLocalInputs(
            calendarState = CalendarUiState.Ready(2026, 10, "", emptyList(), entries = listOf(room)),
            allSymptoms = listOf(sneeze, cough),
            currentDay = today
        )

        val state = buildCalendarSectionState(synced, local)

        assertEquals("the upload of the Room entry is left to Room", listOf(6L), state.activeRemoteDiaryDetails.map { it.entry.createdAt })
        assertEquals(mapOf(today to listOf("😮‍💨")), state.activeRemoteSymptomIconsByDate)
    }

    @Test
    fun `a last-result cache computes once per key`() {
        var computed = 0
        val cache = LastResult<Int, Int> { computed++; it * 2 }

        assertEquals(4, cache(2))
        assertEquals(4, cache(2))
        assertEquals(6, cache(3))
        assertEquals(2, computed)
    }

    @Test
    fun `the medication dates are kept for the same courses and day and worked out again for a new day`() {
        val today = DateUtils.today()
        val record = MedicationRecord(id = 7, name = "Zyrtec", createdAt = 1L)
        val entry = MedicationEntry(id = 1, medicationId = 7, startDate = today, endDate = today, createdAt = 1L)
        val local = CalendarLocalInputs(allMedications = listOf(record), allMedicationEntries = listOf(entry), currentDay = today)
        val caches = CalendarStateCaches()

        val first = buildCalendarSectionState(CalendarSyncedInputs(), local, caches).allMedicationDates
        val same = buildCalendarSectionState(CalendarSyncedInputs(), local, caches).allMedicationDates
        assertTrue("the same courses and day reuse the dates", first === same)

        val nextDay = buildCalendarSectionState(CalendarSyncedInputs(), local.copy(currentDay = DateUtils.addDays(today, 1)), caches).allMedicationDates
        assertFalse("a new day works them out again", first === nextDay)
        assertEquals(first, nextDay)
    }

    @Test
    fun `the medication dates reach a year either side of the screen's day, not the system's`() {
        val record = MedicationRecord(id = 7, name = "Zyrtec", createdAt = 1L)
        val entry = MedicationEntry(id = 1, medicationId = 7, startDate = "2026-05-10", endDate = "2026-05-12", createdAt = 1L)
        val local = CalendarLocalInputs(allMedications = listOf(record), allMedicationEntries = listOf(entry), currentDay = "2026-05-15")

        assertEquals(listOf("2026-05-10", "2026-05-11", "2026-05-12"), buildCalendarSectionState(CalendarSyncedInputs(), local).allMedicationDates)
        assertEquals(emptyList<String>(), buildCalendarSectionState(CalendarSyncedInputs(), local.copy(currentDay = "2027-06-01")).allMedicationDates)
    }

    @Test
    fun `the first state already shows the current person, before anyone collects`() {
        sync.linkedChildren.value = listOf(LinkedChild(uid = "c1", nickname = "Mia", avatar = "🦊", colorIndex = 0))
        sync.linkedChildrenLoaded.value = true
        show(PersonTarget.LinkedChild("c1"))

        val state = viewModel().uiState.value

        assertEquals("c1", state.activeTargetUid)
        assertEquals("Mia", state.activeTargetName)
        assertEquals(DiaryReadOnlyReason.None, state.readOnlyReason)
    }

    @Test
    fun `a person switch while collected shows the new person and closes the day sheet`() {
        sync.dependents.value = listOf(DependentPerson(id = "d1", nickname = "Isa", avatar = "👴", colorIndex = 0))
        val vm = viewModel()
        val job = vm.collect()
        vm.selectDay(DateUtils.today())
        settle()
        assertNotNull(vm.uiState.value.selectedDay)

        show(PersonTarget.ManagedDependent("d1"))
        settle()

        assertEquals("d1", vm.uiState.value.activeTargetUid)
        assertNull(vm.uiState.value.selectedDay)
        job.cancel()
    }

    @Test
    fun `a switch made while Päevik is not collected reaches the view model when it collects again`() {
        sync.dependents.value = listOf(DependentPerson(id = "d1", nickname = "Isa", avatar = "👴", colorIndex = 0))
        val vm = viewModel()
        vm.selectDay(DateUtils.today())
        settle()

        show(PersonTarget.ManagedDependent("d1"))
        settle()
        assertNotNull("nothing is applied while nobody collects", vm.selectedDay.value)

        val job = vm.collect()
        settle()
        assertNull(vm.selectedDay.value)
        assertEquals("d1", vm.uiState.value.activeTargetUid)
        job.cancel()
    }

    @Test
    fun `a route entering after the pipeline stopped starts from the current person, not the kept one`() {
        sync.dependents.value = listOf(DependentPerson(id = "d1", nickname = "Isa", avatar = "👴", colorIndex = 0))
        val vm = viewModel()
        vm.collect().cancel()
        dispatcher.scheduler.advanceTimeBy(6_000)
        settle()

        show(PersonTarget.ManagedDependent("d1"))
        settle()
        assertNull("nothing runs while nobody collects", vm.uiState.value.activeTargetUid)

        assertEquals("d1", vm.refreshUiState().value.activeTargetUid)
    }

    @Test
    fun `the day open at process death reopens once its person's rows arrive, and never for another person`() {
        val today = DateUtils.today()
        sync.linkedChildren.value = listOf(LinkedChild(uid = "c1", nickname = "Mia", avatar = "🦊", colorIndex = 0))
        sync.linkedChildrenLoaded.value = true
        show(PersonTarget.LinkedChild("c1"))
        val saved = mapOf(
            CalendarViewModel.KEY_DAY to today, CalendarViewModel.KEY_DAY_PERSON to "c1", CalendarViewModel.KEY_DAY_OPENING to 3
        )

        val vm = viewModel(savedState = SavedStateHandle(saved))
        val job = vm.collect()
        settle()
        assertNull("the child's synced rows have not arrived", vm.selectedDay.value)

        sync.settledListenerKeys.value = listOf("quickMarks", "symptomMarks", "diaryEntries", "medicationEntries", "medicationRecords", "medicationTakenLogs")
            .map { "child:c1:$it" }.toSet()
        settle()
        assertEquals(today, vm.selectedDay.value?.dateStr)
        assertEquals(3, vm.selectedDay.value?.opening)
        job.cancel()

        show(PersonTarget.Self)
        val other = viewModel(savedState = SavedStateHandle(saved))
        val otherJob = other.collect()
        settle()
        show(PersonTarget.LinkedChild("c1"))
        settle()
        assertNull("a later pick of the child does not bring the old day back", other.selectedDay.value)
        otherJob.cancel()
    }

    @Test
    fun `each opening of a medication sheet loads the taken logs afresh`() {
        val today = DateUtils.today()
        val record = MedicationRecord(id = 7, name = "Zyrtec", createdAt = 1L)
        val entry = MedicationEntry(id = 1, medicationId = 7, startDate = today, endDate = today, createdAt = 1L)
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(entry))
        val vm = viewModel(medications)
        val job = vm.collect()
        vm.setTakenLogsShown(true)
        settle()
        assertEquals(emptyList<MedicationTakenLog>(), vm.uiState.value.medicationTakenLogs)

        val log = MedicationTakenLog(id = 5, medicationEntryId = 1, date = today, takenAt = 1L)
        kotlinx.coroutines.runBlocking { medications.insertMedicationTakenLog(log) }
        vm.setTakenLogsShown(true)
        settle()
        assertEquals(listOf(log), vm.uiState.value.medicationTakenLogs)
        job.cancel()
    }

    @Test
    fun `the header is saved and a rebuilt view model shows it expanded`() {
        val handle = SavedStateHandle()
        val first = viewModel(savedState = handle)
        first.setHeaderExpanded(true)
        assertEquals(true, handle[CalendarViewModel.KEY_HEADER])

        val rebuilt = viewModel(savedState = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        assertTrue(rebuilt.uiState.value.headerExpanded)
    }

    @Test
    fun `taken logs load while a medication sheet is open and go when it closes`() {
        val today = DateUtils.today()
        val record = MedicationRecord(id = 7, name = "Zyrtec", createdAt = 1L)
        val entry = MedicationEntry(id = 1, medicationId = 7, startDate = today, endDate = today, createdAt = 1L)
        val log = MedicationTakenLog(id = 5, medicationEntryId = 1, date = today, takenAt = 1L)
        val vm = viewModel(FakeMedicationRepository(records = listOf(record), entries = listOf(entry), takenLogs = listOf(log)))
        val job = vm.collect()
        settle()
        assertEquals(listOf(today), vm.uiState.value.allMedicationDates)
        assertEquals(emptyList<MedicationTakenLog>(), vm.uiState.value.medicationTakenLogs)

        vm.setTakenLogsShown(true)
        settle()
        assertEquals(listOf(log), vm.uiState.value.medicationTakenLogs)

        vm.setTakenLogsShown(false)
        settle()
        assertEquals(emptyList<MedicationTakenLog>(), vm.uiState.value.medicationTakenLogs)
        job.cancel()
    }

    @Test
    fun `the route collects one state, and the shell makes the view model in Päevik's branch`() {
        val route = repoFile("shared/src/commonMain/kotlin/ee/nano/ui/diary/CalendarSectionContent.kt").readText()
        val shell = repoFile("shared/src/commonMain/kotlin/ee/nano/ui/navigation/AppShell.kt").readText()

        assertEquals(1, Regex("""collectAsStateWithLifecycle\(""").findAll(route).count())
        assertTrue(Regex("""viewModel\.refreshUiState\(\)\s*}\s*\.collectAsStateWithLifecycle\(\)""").containsMatchIn(route))
        assertFalse(route.contains("produceState"))
        assertTrue(shell.contains("fun AppShell(") && shell.contains("private fun SectionContent("))
        val shellBody = shell.substringAfter("fun AppShell(").substringBefore("private fun SectionContent(")
        assertFalse("Päevik's view model must not be made at start-up", shellBody.contains("CalendarViewModel"))
        assertTrue(Regex("""CalendarRoute\(\s*viewModel\s*=\s*metroViewModel<CalendarViewModel>\(\)""").containsMatchIn(shell))
    }

    @Test
    fun `the medication picker names the shown person in the app language, never a blank or placeholder`() {
        val child = CalendarSectionState(selectedChildUid = "c1", activeTargetName = "")
        val legacyChild = CalendarSectionState(selectedChildUid = "c1", activeTargetName = "Laps")
        val dependent = CalendarSectionState(selectedDependentId = "d1", activeTargetName = "Isa")
        val unnamedDependent = CalendarSectionState(selectedDependentId = "d1", activeTargetName = "")
        val blankSelf = CalendarSectionState(activeTargetName = "")

        assertEquals("Child", medicationPickerPersonLabel(child, AppLanguage.EN))
        assertEquals("Child", medicationPickerPersonLabel(legacyChild, AppLanguage.EN))
        assertEquals("Isa", medicationPickerPersonLabel(dependent, AppLanguage.EN))
        assertEquals("Isik", medicationPickerPersonLabel(unnamedDependent, AppLanguage.ET))
        assertEquals("Mari", medicationPickerPersonLabel(CalendarSectionState(activeTargetName = "Mari"), AppLanguage.EN))
        assertEquals("Mine", medicationPickerPersonLabel(blankSelf, AppLanguage.EN))
    }
}
