package ee.nano.ui.diary

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SymptomMarkCalendarTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var shownState by mutableStateOf(CalendarSectionState())

    private fun show(state: CalendarSectionState, actions: CalendarSectionActions = previewCalendarActions) {
        shownState = state
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                PollenPreviewTheme {
                    ProvideAppWindow { SymptomMarkCalendar(state = shownState, actions = actions) }
                }
            }
        }
    }

    @Test
    fun `the entry line names the selected person with the avatar`() {
        val state = baseState.copy(
            selectedContext = SelectedAppContext(activePerson = PersonTarget.ManagedDependent(MARI)),
            dependents = listOf(DependentPerson(id = MARI, nickname = "Mari", avatar = "🦋", colorIndex = 0))
        )
        assertEquals("Sisestus: 🦋 Mari", dayMarkEntryForLabel(state, AppLanguage.ET))
        assertEquals("Entry: 🦋 Mari", dayMarkEntryForLabel(state, AppLanguage.EN))
    }

    @Test
    fun `the day mark tab shows whose role the user is in above the calendar`() {
        show(
            baseState.copy(
                selectedContext = SelectedAppContext(activePerson = PersonTarget.ManagedDependent(MARI)),
                dependents = listOf(DependentPerson(id = MARI, nickname = "Mari", avatar = "🦋", colorIndex = 0))
            )
        )

        val line = composeRule.onNodeWithText("Sisestus: 🦋 Mari").assertExists().fetchSemanticsNode().boundsInRoot
        val grid = composeRule.onNodeWithTag("symptom-day-$TODAY").fetchSemanticsNode().boundsInRoot
        assertTrue("the line sits above the calendar ($line vs $grid)", line.bottom <= grid.top)
        composeRule.onNodeWithTag(DAY_MARK_ENTRY_FOR_TAG).assertExists()
    }

    private val toggled = mutableListOf<String>()
    private val delegated = mutableListOf<String>()
    private val tapActions = previewCalendarActions.copy(
        onToggleSymptomMark = { date, _, _ -> toggled += date },
        onSymptomDayTap = { date, _ -> delegated += date }
    )

    private fun ownMarks(vararg marks: SymptomMark) = baseState.copy(
        localMarks = marks.toList(),
        localMarkedDates = marks.mapTo(mutableSetOf()) { it.date }
    )

    private fun tapDay(date: String) = composeRule.onNodeWithTag("symptom-day-$date").performClick()

    private val question = "Eemaldada päevamärge koos märkusega?"

    @Test
    fun `the note that a tap would remove is found for the shown person`() {
        val withNote = SymptomMark(id = 1, date = MARKED, notes = " aevastab ")
        val blank = SymptomMark(id = 2, date = MARKED, notes = "  ")
        assertEquals("aevastab", dayMarkNoteAt(MARKED, null, listOf(withNote), emptyList(), emptyList()))
        assertEquals("aevastab", dayMarkNoteAt(MARKED, null, listOf(blank), listOf(withNote), emptyList()))
        assertEquals(null, dayMarkNoteAt(MARKED, null, listOf(blank), emptyList(), listOf(withNote)))
        assertEquals("aevastab", dayMarkNoteAt(MARKED, "kid", listOf(blank), emptyList(), listOf(withNote)))
        assertEquals(null, dayMarkNoteAt("2026-10-21", null, listOf(withNote), emptyList(), emptyList()))
    }

    @Test
    fun `a mark with a note asks first and goes only on eemalda`() {
        show(ownMarks(SymptomMark(id = 1, date = MARKED, notes = "aevastab")), tapActions)

        tapDay(MARKED)
        composeRule.onNodeWithText(question).assertExists()
        composeRule.onNodeWithText("Märkus: „aevastab“").assertExists()
        composeRule.onNodeWithText("Tühista").assertExists()
        composeRule.runOnIdle { assertEquals(emptyList<String>(), toggled) }

        composeRule.onNodeWithTag("$DAY_MARK_REMOVE_TAG-confirm").assertTextEquals("Eemalda").performClick()
        composeRule.runOnIdle { assertEquals(listOf(MARKED), toggled) }
        composeRule.onNodeWithText(question).assertDoesNotExist()
    }

    @Test
    fun `tuhista keeps the mark with its note`() {
        show(ownMarks(SymptomMark(id = 1, date = MARKED, notes = "aevastab")), tapActions)

        tapDay(MARKED)
        composeRule.onNodeWithTag("$DAY_MARK_REMOVE_TAG-cancel").performClick()

        composeRule.onNodeWithText(question).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(emptyList<String>(), toggled) }
    }

    @Test
    fun `a mark without a note and an empty day still go with one tap`() {
        show(ownMarks(SymptomMark(id = 1, date = MARKED, notes = "")), tapActions)

        tapDay(MARKED)
        tapDay("2026-10-21")

        composeRule.onNodeWithText(question).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(listOf(MARKED, "2026-10-21"), toggled) }
    }

    @Test
    fun `a child's mark with a note asks first as well`() {
        show(
            baseState.copy(
                activeTargetUid = "kid",
                selectedChildUid = "kid",
                activeChildSymptomMarks = listOf(SymptomMark(id = 1, date = MARKED, notes = "köhib", targetUid = "kid"))
            ),
            tapActions
        )

        tapDay(MARKED)
        composeRule.onNodeWithText(question).assertExists()
        composeRule.onNodeWithTag("$DAY_MARK_REMOVE_TAG-confirm").performClick()

        composeRule.runOnIdle { assertEquals(listOf(MARKED), delegated) }
    }

    internal companion object {
        const val MARKED = "2026-10-20"
        const val MARI = "mari"
        const val TODAY = "2026-10-25"

        val october: CalendarUiState.Ready by lazy {
            val first = LocalDate(2026, 10, 1)
            val lead = first.dayOfWeek.ordinal - DayOfWeek.MONDAY.ordinal
            val month = (0 until 31).map { i ->
                val date = first.plus(DatePeriod(days = i))
                CalendarDay(dateStr = date.toString(), dayNum = i + 1, isToday = date.toString() == TODAY)
            }
            val days = List(lead) { CalendarDay(isPadding = true) } + month
            val padded = days + List((7 - days.size % 7) % 7) { CalendarDay(isPadding = true) }
            CalendarUiState.Ready(year = 2026, month = 10, monthLabel = "Oktoober 2026", days = padded)
        }

        val baseState = CalendarSectionState(
            calendarState = october,
            activeProfile = UserProfile(nickname = "Janika", avatar = "🐞"),
            activeTargetName = "Janika",
            currentDay = TODAY
        )
    }
}
