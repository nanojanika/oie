package ee.nano.ui.diary

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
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

    internal companion object {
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
