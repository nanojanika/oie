package ee.nano.ui.diary

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class CalendarWeekViewTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `the fit gives the regular padding, then 8 dp, then none, then the week view`() {
        assertEquals(CalendarFit(16.dp, weekView = false), calendarFit(411.dp, 16.dp))
        assertEquals(CalendarFit(16.dp, weekView = false), calendarFit(368.dp, 16.dp))
        assertEquals(CalendarFit(8.dp, weekView = false), calendarFit(360.dp, 16.dp))
        assertEquals(CalendarFit(8.dp, weekView = false), calendarFit(352.dp, 16.dp))
        assertEquals(CalendarFit(0.dp, weekView = false), calendarFit(340.dp, 16.dp))
        assertEquals(CalendarFit(0.dp, weekView = false), calendarFit(336.dp, 16.dp))
        assertEquals(CalendarFit(16.dp, weekView = true), calendarFit(335.dp, 16.dp))
        assertEquals(CalendarFit(16.dp, weekView = true), calendarFit(309.dp, 16.dp))
        assertEquals(CalendarFit(8.dp, weekView = false), calendarFit(624.dp, 8.dp))
    }

    @Test
    fun `the week label names the shown month's days of the week`() {
        val days = monthDays(2026, 10)
        assertEquals("19.–25.", weekRangeLabel(days.chunked(7)[3], AppLanguage.ET))
        assertEquals("19–25", weekRangeLabel(days.chunked(7)[3], AppLanguage.EN))
        assertEquals("1.–4.", weekRangeLabel(days.chunked(7)[0], AppLanguage.ET))
        assertEquals("1.", weekRangeLabel(monthDays(2026, 11).chunked(7)[0], AppLanguage.ET))
    }

    private fun showSection(tab: DiarySubTab) = composeRule.setContent {
        PollenPreviewTheme {
            ProvideAppWindow {
                CalendarSectionView(
                    state = CalendarSectionState(
                        calendarState = ready(2026, 10),
                        activeSubTab = tab,
                        activeProfile = UserProfile(nickname = "Mari"),
                        activeTargetName = "Mari",
                        currentDay = TODAY
                    ),
                    actions = previewCalendarActions
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "w309dp-h686dp-port")
    fun `at 309 dp every calendar shows today's week, a row per day`() {
        val tabState = mutableStateOf(DiarySubTab.SYMPTOM)
        composeRule.setContent {
            PollenPreviewTheme {
                ProvideAppWindow {
                    CalendarSectionView(
                        state = CalendarSectionState(
                            calendarState = ready(2026, 10),
                            activeSubTab = tabState.value,
                            activeProfile = UserProfile(nickname = "Mari"),
                            activeTargetName = "Mari",
                            currentDay = TODAY
                        ),
                        actions = previewCalendarActions
                    )
                }
            }
        }
        DiarySubTab.entries.forEach { tab ->
            composeRule.runOnIdle { tabState.value = tab }
            composeRule.onAllNodesWithTag(CALENDAR_WEEK_VIEW_TAG).assertCountEquals(1)
            composeRule.onAllNodesWithTag(CALENDAR_MONTH_VIEW_TAG).assertCountEquals(0)
            composeRule.onNodeWithTag(CALENDAR_WEEK_LABEL_TAG).assertTextEquals("19.–25.")
        }
    }

    @Test
    @Config(qualifiers = "w309dp-h686dp-port")
    fun `at 309 dp the Paevamarge week has seven day rows`() {
        showSection(DiarySubTab.SYMPTOM)
        composeRule.onAllNodesWithTag(CALENDAR_WEEK_VIEW_TAG).assertCountEquals(1)
        (19..25).forEach { composeRule.onNodeWithTag("symptom-day-2026-10-$it").assertExists() }
        composeRule.onAllNodesWithTag("symptom-day-2026-10-18").assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port")
    fun `at 360 dp the calendars keep the month grid`() {
        showSection(DiarySubTab.ALLERGY)
        composeRule.onAllNodesWithTag(CALENDAR_MONTH_VIEW_TAG).assertCountEquals(1)
        composeRule.onAllNodesWithTag(CALENDAR_WEEK_VIEW_TAG).assertCountEquals(0)
        composeRule.onNodeWithTag("allergy-day-2026-10-01").assertExists()
        composeRule.onNodeWithTag("allergy-day-2026-10-31").assertExists()
    }

    @Test
    @Config(qualifiers = "w309dp-h686dp-port")
    fun `the week arrows step through the month and cross into the next and previous one`() {
        val shown = mutableStateOf(ready(2026, 10))
        composeRule.setContent {
            PollenPreviewTheme {
                ProvideAppWindow {
                    CalendarGrid(
                        state = shown.value,
                        onPrev = { shown.value = shown.value.let { if (it.month == 1) ready(it.year - 1, 12) else ready(it.year, it.month - 1) } },
                        onNext = { shown.value = shown.value.let { if (it.month == 12) ready(it.year + 1, 1) else ready(it.year, it.month + 1) } },
                        onDayTap = {}
                    )
                }
            }
        }
        val label = composeRule.onNodeWithTag(CALENDAR_WEEK_LABEL_TAG)
        label.assertTextEquals("19.–25.")
        composeRule.onNodeWithContentDescription("Järgmine nädal").performClick()
        label.assertTextEquals("26.–31.")
        composeRule.onNodeWithContentDescription("Järgmine nädal").performClick()
        label.assertTextEquals("1.")
        composeRule.onNodeWithTag("allergy-day-2026-11-01").assertExists()
        composeRule.onNodeWithContentDescription("Eelmine nädal").performClick()
        label.assertTextEquals("26.–31.")
        composeRule.runOnIdle { assertEquals(10, shown.value.month) }
        composeRule.onNodeWithContentDescription("Eelmine nädal").performClick()
        label.assertTextEquals("19.–25.")
    }

    internal companion object {
        const val TODAY = "2026-10-25"

        fun ready(year: Int, month: Int) = CalendarUiState.Ready(year, month, "$month/$year", monthDays(year, month))

        fun monthDays(year: Int, month: Int): List<CalendarDay> {
            val first = LocalDate(year, month, 1)
            val length = (1..31).count { runCatching { LocalDate(year, month, it) }.isSuccess }
            val lead = first.dayOfWeek.ordinal
            val days = List(lead) { CalendarDay(isPadding = true) } + (0 until length).map { i ->
                val date = first.plus(DatePeriod(days = i))
                CalendarDay(dateStr = date.toString(), dayNum = i + 1, isToday = date.toString() == TODAY)
            }
            return days + List((7 - days.size % 7) % 7) { CalendarDay(isPadding = true) }
        }
    }
}
