package ee.nano.ui.diary

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class CalendarMonthSwipeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val steps = mutableListOf<Int>()
    private val taps = mutableListOf<String>()
    private val longPresses = mutableListOf<String>()

    private fun show(width: Int = 600) {
        composeRule.setContent {
            PollenPreviewTheme {
                ProvideAppWindow {
                    Box(Modifier.width(width.dp).verticalScroll(rememberScrollState())) {
                        SymptomCalendarGrid(
                            state          = SymptomMarkCalendarTest.october,
                            markedDates    = emptySet(),
                            onPrev         = { steps += -1 },
                            onNext         = { steps += 1 },
                            onDayTap       = { taps += it },
                            onDayLongPress = { longPresses += it }
                        )
                    }
                }
            }
        }
    }

    private fun day(date: String) = composeRule.onNodeWithTag("symptom-day-$date")

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port")
    fun `a swipe to the left shows the next month and a swipe to the right the previous one`() {
        show()
        composeRule.onNodeWithTag(CALENDAR_MONTH_VIEW_TAG).performTouchInput { swipeLeft() }
        composeRule.onNodeWithTag(CALENDAR_MONTH_VIEW_TAG).performTouchInput { swipeRight() }

        assertEquals(listOf(1, -1), steps)
        assertEquals(emptyList<String>(), taps)
        assertEquals(emptyList<String>(), longPresses)
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port")
    fun `a short slow drag, a vertical scroll, a tap and a long press keep the month`() {
        show()
        day("2026-10-14").performTouchInput {
            swipe(start = center, end = center + Offset(24.dp.toPx(), 0f), durationMillis = 300)
        }
        composeRule.onNodeWithTag(CALENDAR_MONTH_VIEW_TAG).performTouchInput { swipeDown() }
        day("2026-10-14").performTouchInput { click() }
        day("2026-10-15").performTouchInput { longClick() }

        assertEquals(emptyList<Int>(), steps)
        assertEquals(listOf("2026-10-14"), taps)
        assertEquals(listOf("2026-10-15"), longPresses)
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port")
    fun `the arrow buttons still change the month`() {
        show()
        composeRule.onNodeWithContentDescription(AppStrings.get("calendar.next_month", AppLanguage.ET)).performClick()
        composeRule.onNodeWithContentDescription(AppStrings.get("calendar.prev_month", AppLanguage.ET)).performClick()

        assertEquals(listOf(1, -1), steps)
    }

    @Test
    fun `the swipe step needs the distance or the speed in the same direction`() {
        assertEquals(1, calendarSwipeStep(-60f, 0f, 56f, 400f))
        assertEquals(-1, calendarSwipeStep(60f, 0f, 56f, 400f))
        assertEquals(1, calendarSwipeStep(-20f, -900f, 56f, 400f))
        assertEquals(-1, calendarSwipeStep(20f, 900f, 56f, 400f))
        assertEquals(0, calendarSwipeStep(-20f, -100f, 56f, 400f))
        assertEquals(0, calendarSwipeStep(20f, -900f, 56f, 400f))
        assertEquals(0, calendarSwipeStep(0f, 0f, 56f, 400f))
    }
}
