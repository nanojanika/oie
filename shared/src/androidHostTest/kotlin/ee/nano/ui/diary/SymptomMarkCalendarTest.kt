package ee.nano.ui.diary

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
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
import androidx.compose.ui.semantics.getOrNull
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

    private val noteUpdates = mutableListOf<Triple<String, String, Boolean?>>()
    private val childSaves = mutableListOf<SymptomMark?>()
    private val noteActions = tapActions.copy(
        onUpdateSymptomMarkNote = { date, note, _, ref, onApplied ->
            noteUpdates += Triple(date, note, ref?.marked)
            onApplied(true)
        },
        onSymptomDayLongPress = { _, _, _, opened ->
            childSaves += opened
            true
        }
    )

    private fun hasClickLabel(label: String) = SemanticsMatcher("click label $label") {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == label
    }

    @Test
    fun `a tap on a mark with a note opens the note instead of removing the mark`() {
        show(ownMarks(SymptomMark(id = 1, date = MARKED, notes = "aevastab")), noteActions)

        tapDay(MARKED)

        composeRule.onNodeWithTag(SYMPTOM_NOTE_FIELD_TAG).assertTextContains("aevastab")
        composeRule.onNodeWithTag(SYMPTOM_NOTE_ONLY_HINT_TAG).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(emptyList<String>(), toggled) }
    }

    @Test
    fun `eemalda paevamarge in the note keeps the note and only clears the mark`() {
        show(ownMarks(SymptomMark(id = 1, date = MARKED, notes = "aevastab")), noteActions)

        tapDay(MARKED)
        composeRule.onNodeWithTag("symptom-note-delete").assertTextEquals("Eemalda päevamärge").performClick()

        composeRule.onNodeWithTag("symptom-note-delete-confirm").assertDoesNotExist()
        composeRule.runOnIdle {
            assertEquals(listOf(Triple(MARKED, "aevastab", false)), noteUpdates)
            assertEquals(emptyList<String>(), toggled)
        }
    }

    @Test
    fun `a mark without a note and an empty day still go with one tap`() {
        show(ownMarks(SymptomMark(id = 1, date = MARKED, notes = "")), noteActions)

        tapDay(MARKED)
        tapDay("2026-10-21")

        composeRule.onNodeWithTag(SYMPTOM_NOTE_FIELD_TAG).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(listOf(MARKED, "2026-10-21"), toggled) }
    }

    @Test
    fun `a note-only day shows a ring with its day number and reads as a note without a mark`() {
        show(ownMarks(SymptomMark(id = 1, date = MARKED, notes = "aevastab", marked = false)).copy(localMarkedDates = emptySet()), noteActions)

        val day = composeRule.onNodeWithTag("symptom-day-$MARKED")
        day.assert(hasContentDescription("märkus, päevamärget pole", substring = true))
        day.assert(hasClickLabel("Ava märkus"))
        assertTrue(
            "the ring sits inside the day",
            composeRule.onAllNodes(hasTestTag(NOTE_ONLY_DAY_RING_TAG) and hasAnyAncestor(hasTestTag("symptom-day-$MARKED")), useUnmergedTree = true)
                .fetchSemanticsNodes().size == 1
        )
        composeRule.onAllNodes(hasTestTag(MARKED_DAY_DOT_TAG) and hasAnyAncestor(hasTestTag("symptom-day-$MARKED")), useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onNodeWithText("Märkus (päevamärketa)").assertExists()
    }

    @Test
    fun `a tap on a note-only day opens the note where the day can be marked again`() {
        show(ownMarks(SymptomMark(id = 1, date = MARKED, notes = "aevastab", marked = false)).copy(localMarkedDates = emptySet()), noteActions)

        tapDay(MARKED)
        composeRule.onNodeWithTag(SYMPTOM_NOTE_ONLY_HINT_TAG).assertTextEquals("Sellel päeval pole päevamärget. Märkus on alles.")
        composeRule.onNodeWithTag("symptom-note-delete").assertTextEquals("Kustuta märkus")
        composeRule.onNodeWithTag(SYMPTOM_NOTE_MARK_AGAIN_TAG).assertTextEquals("Märgi päev").performClick()

        composeRule.runOnIdle {
            assertEquals(listOf(Triple(MARKED, "aevastab", true)), noteUpdates)
            assertEquals(emptyList<String>(), toggled)
        }
    }

    @Test
    fun `saving a note-only day keeps it note-only`() {
        show(ownMarks(SymptomMark(id = 1, date = MARKED, notes = "aevastab", marked = false)).copy(localMarkedDates = emptySet()), noteActions)

        tapDay(MARKED)
        composeRule.onNodeWithTag("symptom-note-save").performClick()

        composeRule.runOnIdle { assertEquals(listOf(Triple(MARKED, "aevastab", false)), noteUpdates) }
    }

    @Test
    fun `a child's mark with a note opens the note and removing the mark keeps it`() {
        show(
            baseState.copy(
                activeTargetUid = "kid",
                selectedChildUid = "kid",
                activeChildSymptomMarks = listOf(SymptomMark(id = 1, date = MARKED, notes = "köhib", targetUid = "kid"))
            ),
            noteActions
        )

        tapDay(MARKED)
        composeRule.onNodeWithTag("symptom-note-delete").performClick()

        composeRule.runOnIdle {
            assertEquals(emptyList<String>(), delegated)
            assertEquals(listOf(false), childSaves.map { it?.marked })
            assertEquals(listOf("köhib"), childSaves.map { it?.notes })
        }
    }

    @Test
    fun `only marked records count as marked days and only noted ones open the note`() {
        val marks = listOf(
            SymptomMark(id = 1, date = "2026-10-01", notes = "a"),
            SymptomMark(id = 2, date = "2026-10-02", notes = ""),
            SymptomMark(id = 3, date = "2026-10-03", notes = "b", marked = false)
        )
        assertEquals(setOf("2026-10-01", "2026-10-02"), resolveSymptomMarkedDates("kid", false, marks, emptySet(), emptySet()))
        val notes = resolveDayNoteDates("kid", false, emptyList(), emptyList(), marks)
        assertEquals(setOf("2026-10-01"), notes.notedMarks)
        assertEquals(setOf("2026-10-03"), notes.noteOnly)
        assertEquals(DayNoteDates(), resolveDayNoteDates(null, false, marks, emptyList(), emptyList()))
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
