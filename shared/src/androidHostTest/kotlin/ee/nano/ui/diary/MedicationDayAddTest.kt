package ee.nano.ui.diary

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.TestClock
import ee.nano.ui.common.LocalAppClock
import ee.nano.ui.common.NoSharedSelection
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp-port")
class MedicationDayAddTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val viewModel = mockk<CalendarViewModel>(relaxed = true)

    private var showPicker by mutableStateOf(false)
    private var editingEntryId by mutableStateOf<Long?>(null)
    private var dateForEntry by mutableStateOf<String?>(null)
    private var showDaySheet by mutableStateOf(true)

    private class Person(val label: String, val targetUid: String?, val childUid: String? = null, val dependentId: String? = null) {
        override fun toString() = label
    }

    private val self = Person("self", null)
    private val child = Person("linked child", CHILD, childUid = CHILD)
    private val dependent = Person("managed person", DEPENDENT, dependentId = DEPENDENT)

    private fun baseState(person: Person, entries: List<MedicationEntry>, readOnly: Boolean) = CalendarSectionState(
        calendarState = CalendarUiState.Ready(2026, 11, "11/2026", emptyList()),
        activeSubTab = DiarySubTab.MEDICATION,
        isInactive = readOnly,
        activeTargetUid = person.targetUid,
        activeTargetName = "Mari",
        showOwnData = person.targetUid == null,
        mergedEntries = entries,
        mergedMedications = listOf(RAVIM_A, TSETIRISIIN),
        mergedRemoteRecordMap = listOf(RAVIM_A, TSETIRISIIN).associateBy { it.id },
        localEntryIds = entries.map { it.id }.toSet(),
        currentDay = TODAY,
        selectedChildUid = person.childUid,
        selectedDependentId = person.dependentId,
        linkedChildren = listOfNotNull(person.childUid?.let { LinkedChild(uid = it, nickname = "Jaan", avatar = "🦊", colorIndex = 0) }),
        dependents = listOfNotNull(person.dependentId?.let { DependentPerson(id = it, nickname = "Vanaema", avatar = "👵", colorIndex = 0) }),
        activeProfile = UserProfile(nickname = "Mari")
    )

    private fun show(
        person: Person = self,
        entries: List<MedicationEntry> = emptyList(),
        readOnly: Boolean = false,
        lang: AppLanguage = AppLanguage.ET
    ) {
        composeRule.setContent {
            val state = baseState(person, entries, readOnly).copy(
                showMedicationPicker = showPicker,
                editingEntryId = editingEntryId,
                selectedDateForEntry = dateForEntry,
                showDayMedicationsDialog = showDaySheet,
                selectedDateStr = DAY
            )
            val actions = buildCalendarSectionActions(
                viewModel = viewModel,
                selection = NoSharedSelection,
                state = state,
                onLanguageChanged = {},
                onSubTabChanged = {},
                onUpdateHeader = {},
                setShowMedicationPicker = { showPicker = it },
                setEditingEntryId = { editingEntryId = it },
                setSelectedDateForEntry = { dateForEntry = it },
                setShowDayMedicationsDialog = { showDaySheet = it },
                setSelectedDateStr = {},
                setShowManageTakenLogs = {}
            )
            CompositionLocalProvider(LocalAppClock provides TestClock("2026-11-14T09:00:00Z")) {
                PollenPreviewTheme(lang = lang) {
                    ProvideAppWindow {
                        CalendarSectionView(state = state, actions = actions)
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun addAction(lang: AppLanguage = AppLanguage.ET): SemanticsNodeInteraction =
        composeRule.onNode(hasContentDescription(AppStrings.get("med.add_for_day.a11y", lang).replace("{date}", SPOKEN_DAY.getValue(lang))) and hasClickAction())

    private fun addActionCount() = composeRule.onAllNodes(hasText(AppStrings.get("med.add_for_day", AppLanguage.ET))).fetchSemanticsNodes().size +
        composeRule.onAllNodes(hasContentDescription("Lisa ravim", substring = true)).fetchSemanticsNodes().size

    private fun tapAdd() {
        addAction().performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun startFieldShows(display: String) =
        composeRule.onAllNodes(hasSetTextAction() and hasText(display)).fetchSemanticsNodes().size == 1

    private fun endFieldShown() =
        composeRule.onAllNodes(hasSetTextAction() and hasText(AppStrings.get("med.picker.end_label", AppLanguage.ET))).fetchSemanticsNodes().isNotEmpty()

    private fun chooseAndSave(medication: String) {
        composeRule.onNode(hasText(medication, substring = true) and isSelectable())
            .performScrollTo().performClick()
        composeRule.onNode(hasText(AppStrings.get("action.save", AppLanguage.ET)) and hasClickAction()).performClick()
        composeRule.waitForIdle()
    }

    private fun savedEntry(): MedicationEntry {
        val saved = slot<MedicationEntry>()
        verify(exactly = 1) { viewModel.insertMedicationEntry(capture(saved), any(), any()) }
        return saved.captured
    }

    @Test
    fun `a day with no course offers the add action named with the day`() {
        show()

        assertEquals(
            "the day sheet and the list below the calendar both say there is no course",
            2, composeRule.onAllNodes(hasText(AppStrings.get("med.no_medications", AppLanguage.ET))).fetchSemanticsNodes().size
        )
        addAction().assertExists()
        composeRule.onNode(hasText(AppStrings.get("med.add_for_day", AppLanguage.ET))).assertExists()
    }

    @Test
    fun `the add action is named with the day in english too`() {
        show(lang = AppLanguage.EN)

        addAction(AppLanguage.EN).assertExists()
        composeRule.onNode(hasText("+ Add medication for this day")).assertExists()
    }

    @Test
    fun `a day with a course keeps mark as taken and also offers the add action`() {
        show(entries = listOf(COURSE))

        composeRule.onNode(hasText(AppStrings.get("med.mark_taken", AppLanguage.ET)) and hasClickAction()).assertExists()
        addAction().assertExists()
    }

    @Test
    fun `the add action opens the course form on the tapped day as a single-day medication`() {
        show()

        tapAdd()

        assertTrue(showPicker)
        assertEquals(DAY, dateForEntry)
        assertTrue(startFieldShows("04.11.2026"))
        composeRule.onNode(hasText(AppStrings.get("med.picker.single_day", AppLanguage.ET)) and isToggleable()).assertIsOn()
        assertFalse("a single-day form asks for no end", endFieldShown())
    }

    @Test
    fun `saving the form from the day adds a new course for that day only`() {
        show()

        tapAdd()
        chooseAndSave("Tsetirisiin")

        val saved = savedEntry()
        assertEquals(listOf<Any?>(0L, TSETIRISIIN.id, DAY, DAY, null), listOf(saved.id, saved.medicationId, saved.startDate, saved.endDate, saved.targetUid))
        assertFalse(showPicker)
        verify(exactly = 0) { viewModel.updateMedicationEntry(any()) }
    }

    @Test
    fun `the same medication added on a day that has its course is sent as a new course and the stored one is not edited`() {
        show(entries = listOf(COURSE))

        tapAdd()
        chooseAndSave("Ravim A")

        val saved = savedEntry()
        assertEquals(listOf<Any?>(0L, RAVIM_A.id, DAY, DAY), listOf(saved.id, saved.medicationId, saved.startDate, saved.endDate))
        verify(exactly = 0) { viewModel.updateMedicationEntry(any()) }
        verify(exactly = 0) { viewModel.uploadMedicationEntry(any(), any(), any()) }
    }

    private fun assertAddsFor(person: Person) {
        show(person)

        tapAdd()
        chooseAndSave("Tsetirisiin")

        val saved = savedEntry()
        assertEquals(person.label, listOf<Any?>(person.targetUid, DAY, DAY), listOf(saved.targetUid, saved.startDate, saved.endDate))
    }

    @Test
    fun `a linked child gets the course added from the day`() = assertAddsFor(child)

    @Test
    fun `a managed person gets the course added from the day`() = assertAddsFor(dependent)

    @Test
    fun `a read-only diary shows no add action on the day`() {
        show(person = child, entries = listOf(COURSE.copy(targetUid = CHILD)), readOnly = true)

        assertEquals(0, addActionCount())
        assertEquals(0, composeRule.onAllNodes(hasText(AppStrings.get("med.mark_taken", AppLanguage.ET))).fetchSemanticsNodes().size)
        assertFalse(showPicker)
    }

    private companion object {
        const val TODAY = "2026-11-14"
        const val DAY = "2026-11-04"
        const val CHILD = "child-uid"
        const val DEPENDENT = "dependent-id"
        val SPOKEN_DAY = mapOf(AppLanguage.ET to "4. november 2026", AppLanguage.EN to "4 November 2026")
        val RAVIM_A = MedicationRecord(id = 21L, name = "Ravim A", icon = "💊", createdAt = 1L)
        val TSETIRISIIN = MedicationRecord(id = 22L, name = "Tsetirisiin", icon = "💊", createdAt = 2L)
        val COURSE = MedicationEntry(id = 5L, medicationId = 21L, startDate = "2026-11-01", endDate = "2026-11-10", status = MedicationStatus.COMPLETED)
    }
}
