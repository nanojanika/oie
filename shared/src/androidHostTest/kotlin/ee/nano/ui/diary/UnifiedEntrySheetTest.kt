package ee.nano.ui.diary

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.TestClock
import ee.nano.ui.common.LocalAppClock
import ee.nano.ui.common.LocalUndoController
import ee.nano.ui.common.MIN_TOUCH_TARGET
import ee.nano.ui.common.UndoController
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp-port")
class UnifiedEntrySheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val written = mutableListOf<String>()
    private val restored = mutableListOf<RemovedDayMark>()
    private var dismissed = 0
    private var shownPerson: String? = null
    private var closeOnDismiss: () -> Unit = {}

    private val actions = previewCalendarActions.copy(
        onSymptomDayTap = { date, onRemoved ->
            written += "tap $date"
            onRemoved(REMOVED)
        },
        onToggleSymptomMark = { date, _, onRemoved ->
            written += "toggle $date"
            onRemoved(REMOVED)
        },
        onSaveDiaryEntry = { entry, symptoms, _ -> written += "entry ${entry.date} ${symptoms.map { it.symptomId to it.severity }}" },
        onSaveMedicationEntry = { written += "course ${it.medicationId} ${it.startDate}..${it.endDate}" },
        onDismissDiarySheet = {
            dismissed++
            closeOnDismiss()
        },
        currentPersonKey = { shownPerson },
        onRestoreDayMark = { removed, report ->
            restored += removed
            report(true)
        }
    )

    private val day = DiaryInitialData(
        dateStr = X,
        displayDate = "04.05.2026",
        existingEntry = null,
        initialSelectedSymptoms = emptyMap(),
        initialAllergens = emptyList(),
        pollenSummary = emptyList(),
        opening = 1
    )

    private val baseState = CalendarSectionState(
        calendarState = CalendarUiState.Ready(year = 2026, month = 5, monthLabel = "Mai 2026", days = listOf(CalendarDay(dateStr = X, dayNum = 4))),
        selectedDay = day,
        localMarkedDates = setOf(X),
        allSymptoms = listOf(NOHU),
        mergedMedications = listOf(RAVIM_A),
        activeTargetName = "Mari"
    )

    private fun request(form: (UnifiedEntryForm) -> UnifiedEntryForm, state: CalendarSectionState = baseState): UnifiedSaveRequest {
        val opened = UnifiedEntryForm.opened(day)
        return UnifiedSaveRequest(day, opened, form(opened), state.allSymptoms, state, TODAY)
    }

    @Test
    fun `a course error calls no action at all`() {
        val errors = saveUnifiedEntry(
            request({ it.copy(marked = false, symptoms = mapOf(NOHU.id to 3), medicationId = RAVIM_A.id, endDisplay = "01.05.2026") }),
            actions
        ) { error("no removal may be reported") }.errors()

        assertEquals(setOf(MedicationCourseError.END_BEFORE_START), errors)
        assertTrue(written.isEmpty())
    }

    @Test
    fun `an unreal course date calls no action at all`() {
        listOf("31.02.2026" to "", "04.05.2026" to "32.05.2026", "4.5.2026" to "").forEach { (start, end) ->
            val errors = saveUnifiedEntry(request({ it.copy(medicationId = RAVIM_A.id, startDisplay = start, endDisplay = end, notes = "x") }), actions) {}.errors()
            assertTrue("$start..$end gave $errors", errors.isNotEmpty())
        }
        assertTrue(written.isEmpty())
    }

    @Test
    fun `an unchanged form writes nothing`() {
        assertEquals(UnifiedSaveResult.Done, saveUnifiedEntry(request({ it }), actions) {})
        assertEquals(UnifiedSaveResult.Done, saveUnifiedEntry(request({ it.copy(startDisplay = "01.05.2026") }), actions) {})

        val existing = day.copy(existingEntry = DiaryEntry(id = 9L, date = X, timeSlot = TimeSlot.HOURLY, hour = 7, notes = "vana"))
        val opened = UnifiedEntryForm.opened(existing)
        assertEquals(UnifiedSaveResult.Done, saveUnifiedEntry(UnifiedSaveRequest(existing, opened, opened.copy(hour = 7), emptyList(), baseState, TODAY), actions) {})

        assertTrue(written.isEmpty())
    }

    @Test
    fun `the marked day goes through A's tap and the entry and course follow in one save`() {
        val errors = saveUnifiedEntry(
            request({ it.copy(marked = false, symptoms = mapOf(NOHU.id to 4), medicationId = RAVIM_A.id, endDisplay = "20.05.2026") }),
            actions
        ) {}

        assertEquals(UnifiedSaveResult.EntrySent, errors)
        assertEquals(listOf("toggle $X", "entry $X [(${NOHU.id}, 4)]", "course ${RAVIM_A.id} $X..2026-05-20"), written)
    }

    @Test
    fun `a switch already matching the live day is not toggled again`() {
        val live = baseState.copy(localMarkedDates = emptySet())
        val opened = UnifiedEntryForm.opened(day)

        saveUnifiedEntry(UnifiedSaveRequest(day, opened, opened.copy(marked = false), emptyList(), live, TODAY), actions) {}

        assertTrue(written.isEmpty())
    }

    @Test
    fun `a person shown by the header goes through A's delegated tap`() {
        val child = baseState.copy(activeTargetUid = "mari", selectedChildUid = "mari", localMarkedDates = emptySet())

        saveUnifiedEntry(request({ it.copy(marked = true) }, child), actions) {}

        assertEquals(listOf("tap $X"), written)
    }

    private fun showHost(state: () -> CalendarSectionState, undo: UndoController) {
        composeRule.setContent {
            CompositionLocalProvider(LocalUndoController provides undo) {
                PollenPreviewTheme { UnifiedDiaryEntryHost(state(), actions) }
            }
        }
    }

    @Test
    fun `the removal undo is raised only after the form has closed and keeps the person guard`() {
        val undo = UndoController(TestScope())
        var hostState by mutableStateOf(baseState)
        showHost({ hostState }, undo)

        composeRule.onNodeWithTag(UNIFIED_MARKED_DAY_TAG).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        composeRule.onNodeWithTag(UNIFIED_MARKED_DAY_TAG).performClick()
        composeRule.onNodeWithTag(UNIFIED_SAVE_TAG).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("toggle $X"), written)
        assertEquals(1, dismissed)
        assertNull("the form is still open, so no undo yet", undo.pending.value)

        composeRule.runOnIdle { hostState = hostState.copy(selectedDay = null) }
        composeRule.waitForIdle()

        assertEquals("Päevamärge eemaldatud", undo.pending.value?.message)
        shownPerson = "someone else"
        runBlocking { undo.undo() }
        assertTrue("the undo does not act after a person switch", restored.isEmpty())
    }

    @Test
    fun `the removal undo restores the mark for the same person`() {
        val undo = UndoController(TestScope())
        var hostState by mutableStateOf(baseState)
        closeOnDismiss = { hostState = hostState.copy(selectedDay = null) }
        showHost({ hostState }, undo)

        composeRule.onNodeWithTag(UNIFIED_MARKED_DAY_TAG).performClick()
        composeRule.onNodeWithTag(UNIFIED_SAVE_TAG).performClick()
        composeRule.waitForIdle()

        assertEquals("Taasta märge", undo.pending.value?.actionLabel)
        runBlocking { undo.undo() }
        assertEquals(listOf(REMOVED), restored)
    }

    @Test
    fun `a course error marks the field and the form stays open without writing`() {
        val undo = UndoController(TestScope())
        showHost({ baseState }, undo)

        composeRule.onNodeWithText("💊 Ravim A", substring = true).performScrollTo().performClick()
        composeRule.onNodeWithTag(UNIFIED_END_FIELD_TAG).performScrollTo().performTextReplacement("01.05.2026")
        composeRule.onNodeWithTag(UNIFIED_SAVE_TAG).performClick()
        composeRule.waitForIdle()

        assertTrue(written.isEmpty())
        assertEquals(0, dismissed)
        composeRule.onNodeWithTag(UNIFIED_END_FIELD_TAG).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        composeRule.onNodeWithTag(UNIFIED_ENTRY_SHEET_TAG).assertIsDisplayed()
    }

    @Test
    fun `a course date tapped in the calendar fills the field and writes nothing until save`() {
        showHost({ baseState }, UndoController(TestScope()))

        composeRule.onNodeWithText("💊 Ravim A", substring = true).performScrollTo().performClick()
        composeRule.onAllNodes(hasContentDescription(AppStrings.get("med.picker.pick_date", AppLanguage.ET)))[1].performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasContentDescription(", 20. mai 2026", substring = true) and hasClickAction() and !hasSetTextAction()).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UNIFIED_END_FIELD_TAG).assertTextContains("20.05.2026")
        assertTrue(composeRule.onAllNodes(hasText(AppStrings.get("datepicker.cancel", AppLanguage.ET))).fetchSemanticsNodes().isEmpty())
        assertTrue(written.isEmpty())
        assertEquals(0, dismissed)

        composeRule.onNodeWithTag(UNIFIED_SAVE_TAG).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("course ${RAVIM_A.id} $X..2026-05-20"), written)
    }

    @Test
    fun `an unchanged form closes without writing`() {
        showHost({ baseState }, UndoController(TestScope()))

        composeRule.onNodeWithTag(UNIFIED_SAVE_TAG).performClick()
        composeRule.waitForIdle()

        assertTrue(written.isEmpty())
        assertEquals(1, dismissed)
    }

    @Test
    fun `the form names the person and date and its controls are 48 dp targets with labels`() {
        showHost({ baseState }, UndoController(TestScope()))

        composeRule.onNodeWithText("Päeva sisestus").assertIsDisplayed()
        composeRule.onNodeWithText("Sisestus: Mari").assertIsDisplayed()
        composeRule.onNodeWithText("04.05.2026").assertIsDisplayed()
        composeRule.onNodeWithText("Märgi päev kalendrisse").assertIsDisplayed()
        composeRule.onNodeWithText("Kalendrisse tuleb märk, et sel päeval oli nähte.").assertIsDisplayed()
        val minPx = with(composeRule.density) { MIN_TOUCH_TARGET.toPx() } - 0.5f
        listOf(UNIFIED_MARKED_DAY_TAG, UNIFIED_SAVE_TAG).forEach { tag ->
            val node = composeRule.onNodeWithTag(tag).fetchSemanticsNode()
            assertTrue("$tag is ${node.size}", node.size.height >= minPx && node.size.width >= minPx)
            assertTrue("$tag can be clicked", node.config.contains(SemanticsActions.OnClick))
        }
    }

    @Test
    fun `the switch follows the live day until it is touched`() {
        var hostState by mutableStateOf(baseState.copy(localMarkedDates = emptySet()))
        showHost({ hostState }, UndoController(TestScope()))
        val switch = composeRule.onNodeWithTag(UNIFIED_MARKED_DAY_TAG)
        switch.assertIsOff()

        composeRule.runOnIdle { hostState = hostState.copy(localMarkedDates = setOf(X)) }
        switch.assertIsOn()
        switch.performClick()
        switch.assertIsOff()
        composeRule.runOnIdle { hostState = hostState.copy(localMarkedDates = emptySet()) }
        composeRule.runOnIdle { hostState = hostState.copy(localMarkedDates = setOf(X)) }
        switch.assertIsOff()

        composeRule.onNodeWithTag(UNIFIED_SAVE_TAG).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("toggle $X"), written)
    }

    @Test
    fun `the switch says sees or väljas so VoiceOver reads its state`() {
        showHost({ baseState.copy(localMarkedDates = emptySet()) }, UndoController(TestScope()))
        val switch = composeRule.onNodeWithTag(UNIFIED_MARKED_DAY_TAG)

        switch.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "väljas"))
        switch.performClick()
        switch.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "sees"))
    }

    @Test
    fun `the form title, person and date are one heading read before the close button`() {
        showHost({ baseState }, UndoController(TestScope()))
        val title = composeRule.onNodeWithTag(UNIFIED_TITLE_TAG).fetchSemanticsNode()

        assertTrue(title.config.contains(SemanticsProperties.Heading))
        assertEquals(-1f, title.config[SemanticsProperties.TraversalIndex])
        assertEquals(
            listOf("Päeva sisestus", "Sisestus: Mari", "04.05.2026"),
            title.config[SemanticsProperties.Text].map { it.text }
        )
    }

    @Test
    fun `the switch is off limits for a day outside the loaded month`() {
        showHost({ baseState.copy(calendarState = CalendarUiState.Loading) }, UndoController(TestScope()))

        composeRule.onNodeWithTag(UNIFIED_MARKED_DAY_TAG).assertIsNotEnabled()
    }

    @Test
    fun `a form whose entry was sent stays open until the view model closes it`() {
        showHost({ baseState }, UndoController(TestScope()))

        composeRule.onNodeWithText("👃 Nohu").performScrollTo().performClick()
        composeRule.onNodeWithTag(UNIFIED_SAVE_TAG).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("entry $X [(${NOHU.id}, 3)]"), written)
        assertEquals("closing is left to the entry save, as in A", 0, dismissed)
        composeRule.onNodeWithTag(UNIFIED_SAVE_TAG).assertIsNotEnabled()
    }

    @Test
    fun `form B's course equals what A's real picker saves with its defaults`() {
        var picker: MedicationPickerState? = null
        val clock = TestClock("2026-05-15T09:00:00Z")
        composeRule.setContent {
            CompositionLocalProvider(LocalAppClock provides clock) {
                picker = rememberMedicationPickerState(initialEntry = null, initialDate = X)
            }
        }
        composeRule.waitForIdle()
        val a = checkNotNull(picker)
        a.selectedMedicationId.value = RAVIM_A.id
        a.endDate.value = "20.05.2026"

        val fromA = MedicationCourseEntry.build(a.courseInput(), null, a.today())
        val fromB = unifiedCourseEntry(UnifiedEntryForm.opened(day).copy(medicationId = RAVIM_A.id, endDisplay = "20.05.2026"), a.today())

        assertEquals(fromA.copy(createdAt = 0L), checkNotNull(fromB).copy(createdAt = 0L))
    }

    private fun UnifiedSaveResult.errors(): Set<MedicationCourseError> = (this as? UnifiedSaveResult.Invalid)?.errors.orEmpty()

    private companion object {
        const val X = "2026-05-04"
        const val TODAY = "2026-05-15"
        val NOHU = SymptomRecord(id = 12L, nameEt = "Nohu", icon = "👃")
        val RAVIM_A = MedicationRecord(id = 21L, name = "Ravim A", icon = "💊", createdAt = 1L)
        val REMOVED = RemovedDayMark(SymptomMark(id = 5L, date = X), RemovedDayMark.Home.Local(null))
    }
}
