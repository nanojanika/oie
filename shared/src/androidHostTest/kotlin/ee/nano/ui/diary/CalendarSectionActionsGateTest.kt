package ee.nano.ui.diary

import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.UserProfile
import ee.nano.ui.common.NoSharedSelection
import ee.nano.ui.common.SharedSelectionActions
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import ee.nano.ui.common.UndoController
import ee.nano.util.AppLanguage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarSectionActionsGateTest {

    private val viewModel = mockk<CalendarViewModel>(relaxed = true)
    private val selected = mutableListOf<String?>()
    private val opened = mutableListOf<String>()

    private val closedChild = LinkedChild(uid = CHILD, nickname = "Jaan", avatar = "🦊", colorIndex = 0, isInactive = true)
    private val openChild = closedChild.copy(isInactive = false)

    @Test
    fun `a closed child's diary writes nothing and opens no editor`() {
        val actions = actionsFor(listOf(closedChild), loaded = true)

        invokeEveryWrite(actions)

        assertNoWrites()
        assertTrue("nothing that edits opened: $opened", opened.all { it in setOf("picker=false", "editing=null", "date=null") })
    }

    @Test
    fun `a child is read-only too while the linked children are still loading`() {
        val actions = actionsFor(emptyList(), loaded = false)

        invokeEveryWrite(actions)

        assertNoWrites()
    }

    @Test
    fun `a child missing from the loaded list saves nothing, so no alarm is planned without its name`() {
        val actions = actionsFor(emptyList(), loaded = true)

        invokeEveryWrite(actions)

        assertNoWrites()
    }

    @Test
    fun `the read-only answers tell the caller nothing was written`() {
        val actions = actionsFor(listOf(closedChild), loaded = true)
        var applied: Boolean? = null

        assertFalse(actions.onSymptomDayLongPress(DATE, "note", 1, null))
        assertFalse(actions.onUpdateRemoteOwnMark(SymptomMark(id = 1L, date = DATE)))
        actions.onUpdateSymptomMarkNote(DATE, "note", 1, null) { applied = it }

        assertEquals(false, applied)
    }

    @Test
    fun `a remote-own mark edit reports the view model's answer`() {
        val mark = SymptomMark(id = 1L, date = DATE)
        val actions = actionsFor(listOf(openChild), loaded = true)

        every { viewModel.updateOwnRemoteMark(mark) } returns false
        assertFalse("signed out or dropped", actions.onUpdateRemoteOwnMark(mark))
        every { viewModel.updateOwnRemoteMark(mark) } returns true
        assertTrue(actions.onUpdateRemoteOwnMark(mark))
    }

    @Test
    fun `an active child's day marks and taken logs go through the view model`() {
        val actions = actionsFor(listOf(openChild), loaded = true)
        every { viewModel.saveRemoteSymptomMark(any(), any(), any(), any(), any(), any(), any()) } returns true
        every { viewModel.currentUid() } returns "me"
        val removed = RemovedDayMark(SymptomMark(id = 2L, date = DATE), RemovedDayMark.Home.Child(CHILD))
        every { viewModel.toggleChildSymptomMark(CHILD, DATE) } returns removed
        val offered = mutableListOf<RemovedDayMark>()

        actions.onSymptomDayTap(DATE) { offered += it }
        actions.onDeleteRemoteSymptomMark(RemovedDayMark.Home.Child(CHILD), DATE, 2L, setOf(2L))
        assertTrue(actions.onSymptomDayLongPress(DATE, "note", 1, null))
        actions.onUnmarkMedicationTakenOnDate(9L, 7L, DATE)
        actions.onPersonTargetChanged(null)

        verify(exactly = 1) { viewModel.toggleChildSymptomMark(CHILD, DATE) }
        verify { viewModel.deleteConfirmedRemoteSymptomMark(RemovedDayMark.Home.Child(CHILD), DATE, 2L, setOf(2L)) }
        assertEquals("the removed mark is offered back", listOf(removed), offered)
        verify { viewModel.saveRemoteSymptomMark(CHILD, null, DATE, "note", 1, null, any()) }
        verify { viewModel.deleteMedicationTakenLogRemote(7L, CHILD) }
        assertEquals(listOf<String?>(null), selected)
    }

    @Test
    fun `a day-sheet unmark deletes every synced fact of the course that day`() {
        val facts = listOf(
            MedicationTakenLog(id = 41L, medicationEntryId = 9L, date = DATE),
            MedicationTakenLog(id = 42L, medicationEntryId = 9L, date = DATE),
            MedicationTakenLog(id = 43L, medicationEntryId = 9L, date = "2026-09-21"),
            MedicationTakenLog(id = 44L, medicationEntryId = 8L, date = DATE)
        )
        val actions = actionsFor(listOf(openChild), loaded = true, takenLogs = facts)

        actions.onUnmarkMedicationTakenOnDate(9L, 41L, DATE)

        verify(exactly = 1) { viewModel.deleteMedicationTakenLogRemote(41L, CHILD) }
        verify(exactly = 1) { viewModel.deleteMedicationTakenLogRemote(42L, CHILD) }
        verify(exactly = 2) { viewModel.deleteMedicationTakenLogRemote(any(), any()) }
    }

    @Test
    fun `a day-sheet unmark with no synced fact deletes the sheet's own, and nothing for none`() {
        val actions = actionsFor(listOf(openChild), loaded = true)

        actions.onUnmarkMedicationTakenOnDate(9L, 7L, DATE)
        actions.onUnmarkMedicationTakenOnDate(9L, 0L, DATE)

        verify(exactly = 1) { viewModel.deleteMedicationTakenLogRemote(7L, CHILD) }
        verify(exactly = 1) { viewModel.deleteMedicationTakenLogRemote(any(), any()) }
    }

    @Test
    fun `the list marks and undoes today's dose the same way as the day sheet`() {
        val fact = MedicationTakenLog(id = 41L, medicationEntryId = 9L, date = DATE)
        val actions = actionsFor(listOf(openChild), loaded = true, takenLogs = listOf(fact))

        actions.onMarkMedicationTaken(9L)
        actions.onMarkMedicationTakenOnDate(9L, DATE)
        verify(exactly = 2) { viewModel.markPersonEntryTaken(9L, CHILD, DATE) }

        actions.onUnmarkMedicationTaken(9L)
        actions.onUnmarkMedicationTakenOnDate(9L, 41L, DATE)
        verify(exactly = 2) { viewModel.deleteMedicationTakenLogRemote(41L, CHILD) }
    }

    @Test
    fun `an active child's catalog and diary actions go through`() {
        val actions = actionsFor(listOf(openChild), loaded = true)
        val record = SymptomRecord(id = 3L, nameEt = "Köha", icon = "😷", isCustom = true)

        actions.onAddCustomSymptom("Köha", "😷")
        actions.onAddCustomIcon("🌼")
        actions.onUpdateSymptomRecord(record)
        actions.onDeleteSymptomRecord(record)
        actions.onToggleSymptomMark(DATE, null) {}
        actions.onAddMedicationEntry(DATE)
        actions.onManageTakenLogsTap()

        verify { viewModel.addCustomSymptom("Köha", "😷") }
        verify { viewModel.addCustomIcon("🌼") }
        verify { viewModel.updateSymptomRecord(record) }
        verify { viewModel.deleteSymptomRecord(record) }
        verify { viewModel.toggleSymptomMark(DATE, "", any()) }
        assertTrue("picker=true" in opened)
        assertTrue("the form opens on the tapped day: $opened", "date=$DATE" in opened)
        assertTrue("manageTakenLogs=true" in opened)
    }

    @Test
    fun `a replayed write reads the gate live, so an undo after the person turned read-only writes nothing`() {
        val actions = actionsFor(listOf(openChild), loaded = true)
        every { viewModel.isInactiveNow() } returns true
        val quickMark = QuickMark(id = 6L, date = DATE, icon = "🤧")
        val answers = mutableListOf<Boolean>()

        actions.onQuickMarkUpdated(quickMark, CHILD) { answers += it }
        actions.onUpdateSymptomMarkNote(DATE, "note", 1, null) { answers += it }
        assertFalse(actions.onSymptomDayLongPress(DATE, "note", 1, null))
        assertFalse(actions.onUpdateRemoteOwnMark(SymptomMark(id = 1L, date = DATE)))

        assertEquals(listOf(false, false), answers)
        verify(exactly = 0) { viewModel.updateQuickMark(any(), any(), any()) }
        verify(exactly = 0) { viewModel.updateSymptomMarkNote(any(), any(), any(), any(), any()) }
        verify(exactly = 0) { viewModel.saveRemoteSymptomMark(any(), any(), any(), any(), any(), any(), any()) }
        verify(exactly = 0) { viewModel.updateOwnRemoteMark(any()) }
    }

    @Test
    fun `the card's confirmed delete goes for the card's person and mark and reads the gate live`() {
        val actions = actionsFor(listOf(openChild), loaded = true)

        actions.onDeleteRemoteSymptomMark(RemovedDayMark.Home.OwnRemote, DATE, 4L, setOf(4L))
        verify(exactly = 1) { viewModel.deleteConfirmedRemoteSymptomMark(RemovedDayMark.Home.OwnRemote, DATE, 4L, setOf(4L)) }

        every { viewModel.isInactiveNow() } returns true
        actions.onDeleteRemoteSymptomMark(RemovedDayMark.Home.Child(CHILD), DATE, 2L, setOf(2L))
        verify(exactly = 1) { viewModel.deleteConfirmedRemoteSymptomMark(any(), any(), any(), any()) }
    }

    @Test
    fun `a day mark restore reads the gate live and reports the view model's answer`() {
        val removed = RemovedDayMark(SymptomMark(id = 2L, date = DATE, notes = "itchy"), RemovedDayMark.Home.Child(CHILD))
        val actions = actionsFor(listOf(openChild), loaded = true)
        val answers = mutableListOf<Boolean>()
        every { viewModel.restoreDayMark(removed, any()) } answers { secondArg<(Boolean) -> Unit>()(true) }

        actions.onRestoreDayMark(removed) { answers += it }
        every { viewModel.isInactiveNow() } returns true
        actions.onRestoreDayMark(removed) { answers += it }

        assertEquals(listOf(true, false), answers)
        verify(exactly = 1) { viewModel.restoreDayMark(removed, any()) }
    }

    @Test
    fun `a day mark undo after a person switch restores nothing, through the real actions`() = runTest {
        val actions = actionsFor(listOf(openChild), loaded = true)
        val removed = RemovedDayMark(SymptomMark(id = 2L, date = DATE), RemovedDayMark.Home.Local(null))
        var shown: String? = null
        every { viewModel.shownPersonKey() } answers { shown }
        every { viewModel.toggleSymptomMark(DATE, "", any()) } answers { thirdArg<(RemovedDayMark) -> Unit>()(removed) }
        val undo = UndoController(backgroundScope)
        val offer: (RemovedDayMark) -> Unit = { offerDayMarkRestore(undo, it, AppLanguage.EN, actions.currentPersonKey, actions.onRestoreDayMark) }

        actions.onToggleSymptomMark(DATE, null, offer)
        shown = CHILD
        undo.undo()
        verify(exactly = 0) { viewModel.restoreDayMark(any(), any()) }

        actions.onToggleSymptomMark(DATE, null, offer)
        shown = null
        undo.undo()
        verify(exactly = 1) { viewModel.restoreDayMark(removed, any()) }
    }

    private fun assertNoWrites() {
        verify(atLeast = 0) { viewModel.isInactiveNow() }
        confirmVerified(viewModel)
    }

    private fun invokeEveryWrite(actions: CalendarSectionActions) {
        val entry = MedicationEntry(id = 4L, medicationId = 5L, startDate = DATE)
        val record = MedicationRecord(id = 5L, name = "Zyrtec")
        val symptom = SymptomRecord(id = 3L, nameEt = "Köha", icon = "😷", isCustom = true)
        val quickMark = QuickMark(id = 6L, date = DATE, icon = "🤧")

        actions.onDayTap(DATE)
        actions.onSymptomDayTap(DATE) {}
        actions.onDeleteRemoteSymptomMark(RemovedDayMark.Home.Child(CHILD), DATE, 2L, setOf(2L))
        val _ = actions.onSymptomDayLongPress(DATE, "note", 1, null)
        actions.onToggleSymptomMark(DATE, "note") {}
        actions.onUpdateSymptomMarkNote(DATE, "note", 1, null) {}
        val _ = actions.onUpdateRemoteOwnMark(SymptomMark(id = 1L, date = DATE))
        actions.onMarkDay(DATE, "note", 1)
        actions.onRemoveSymptomMark(DATE, 1L)
        actions.onRestoreDayMark(RemovedDayMark(SymptomMark(id = 1L, date = DATE), RemovedDayMark.Home.Child(CHILD))) {}
        actions.onMarkMedicationTaken(4L)
        actions.onMarkMedicationTakenOnDate(4L, DATE)
        actions.onUnmarkMedicationTaken(4L)
        actions.onUnmarkMedicationTakenOnDate(4L, 7L, DATE)
        actions.onEditMedicationEntry(4L, CHILD)
        actions.onDeleteMedicationEntry(entry)
        actions.onAddMedicationEntry(null)
        actions.onAddMedicationEntry(DATE)
        actions.onSaveMedicationEntry(entry)
        actions.onAddCustomMedication(record)
        actions.onManageTakenLogsTap()
        actions.onAddCustomSymptom("Köha", "😷")
        actions.onAddCustomIcon("🌼")
        actions.onUpdateSymptomRecord(symptom)
        actions.onDeleteSymptomRecord(symptom)
        actions.onUpdateMedicationRecord(record)
        actions.onDeleteMedicationRecord(record)
        actions.onSaveDiaryEntry(DiaryEntry(date = DATE), emptyList(), emptyList())
        actions.onDeleteDiaryEntry(1L)
        actions.onQuickMarkInserted(quickMark)
        actions.onQuickMarkDeleted(6L)
        actions.onQuickMarkUpdated(quickMark, null) {}
        actions.onDeleteAllTakenLogsInRange(4L, DATE, DATE)
    }

    private fun actionsFor(children: List<LinkedChild>, loaded: Boolean, takenLogs: List<MedicationTakenLog> = emptyList()): CalendarSectionActions {
        val reason = resolveDiaryReadOnlyReason(
            ownInactive = false,
            selectedChildUid = CHILD,
            linkedChildren = children,
            linkedChildrenLoaded = loaded
        )
        every { viewModel.isInactiveNow() } returns (reason != DiaryReadOnlyReason.None)
        return buildCalendarSectionActions(
            viewModel = viewModel,
            selection = object : SharedSelectionActions by NoSharedSelection {
                override fun selectPerson(uid: String?) { selected += uid }
            },
            state = state(reason, children, takenLogs),
            onLanguageChanged = {},
            onSubTabChanged = {},
            setShowMedicationPicker = { opened += "picker=$it" },
            setEditingEntryId = { opened += "editing=$it" },
            setSelectedDateForEntry = { opened += "date=$it" },
            setShowDayMedicationsDialog = { opened += "dayMedications=$it" },
            setSelectedDateStr = { opened += "dayDate=$it" },
            setShowManageTakenLogs = { opened += "manageTakenLogs=$it" }
        )
    }

    private fun state(reason: DiaryReadOnlyReason, children: List<LinkedChild>, takenLogs: List<MedicationTakenLog>): CalendarSectionState {
        val readOnly = reason != DiaryReadOnlyReason.None
        return CalendarSectionState(
            calendarState = CalendarUiState.Loading,
            selectedDay = null,
            activeSubTab = DiarySubTab.SYMPTOM,
            isInactive = readOnly,
            isSymptomTabReadOnly = readOnly,
            activeTargetUid = CHILD,
            activeTargetName = "Jaan",
            showOwnData = false,
            remoteOwnSymptomDates = emptySet(),
            rawRemoteOwnSymptomMarks = emptyList(),
            activeChildSymptomMarks = emptyList(),
            activeRemoteDiaryDates = emptySet(),
            activeRemoteSymptomIconsByDate = emptyMap(),
            activeRemoteQuickMarksByDate = emptyMap(),
            activeRemoteDiaryDetails = emptyList(),
            activeRemoteQuickMarks = emptyList(),
            activeRemoteMedicationEntries = emptyList(),
            activeRemoteMedicationRecords = emptyList(),
            activeRemoteMedicationTakenLogs = takenLogs,
            mergedEntries = emptyList(),
            mergedMedications = emptyList(),
            mergedRemoteRecordMap = emptyMap(),
            localEntryIds = setOf(4L),
            mergedTakenIds = emptySet(),
            currentDay = DATE,
            useRemoteOwnData = false,
            showMedicationPicker = false,
            editingEntryId = null,
            selectedDateForEntry = null,
            showDayMedicationsDialog = false,
            selectedDateStr = null,
            showManageTakenLogs = false,
            selectedChildUid = CHILD,
            selectedDependentId = null,
            localMarkedDates = emptySet(),
            localMarks = emptyList(),
            allMedicationDates = emptyList(),
            medicationTakenLogs = emptyList(),
            allSymptoms = emptyList(),
            customIcons = emptyList(),
            linkedChildren = children,
            dependents = emptyList(),
            activeProfile = UserProfile(),
            selectedContext = SelectedAppContext(),
            readOnlyReason = reason
        )
    }

    private companion object {
        const val CHILD = "kid"
        const val DATE = "2026-09-20"
    }
}
