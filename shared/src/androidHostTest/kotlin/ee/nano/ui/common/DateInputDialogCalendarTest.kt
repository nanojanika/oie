package ee.nano.ui.common

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.TestClock
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp-port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DateInputDialogCalendarTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val confirmed = mutableListOf<String>()

    private fun open(
        lang: AppLanguage = AppLanguage.ET,
        initialIso: String = "2026-12-07",
        bounds: PickerBounds = PickerBounds()
    ) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppClock provides TestClock("2026-12-11T09:00:00Z")) {
                MaterialTheme {
                    DateInputDialog(
                        title      = "Alguskuupäev",
                        initialIso = initialIso,
                        lang       = lang,
                        bounds     = bounds,
                        onConfirm  = { confirmed += it },
                        onDismiss  = {}
                    )
                }
            }
        }
    }

    private fun day(description: String) = composeRule.onNode(hasContentDescription(description) and hasClickAction())

    private fun click(description: String) {
        composeRule.onNode(hasContentDescription(description)).performClick()
        composeRule.waitForIdle()
    }

    private fun shown(text: String) =
        composeRule.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `each day reads its weekday and date, the chosen day is selected and today says so`() {
        open()

        day("esmaspäev, 7. detsember 2026").assertIsSelected().assertIsEnabled()
        day("teisipäev, 8. detsember 2026").assertIsNotSelected()
        day("reede, 11. detsember 2026, Täna").assertIsNotSelected()
        assertTrue(shown("7. detsember 2026"))
    }

    @Test
    fun `the days are touch targets of 48 dp`() {
        open()

        listOf("esmaspäev, 7. detsember 2026", "neljapäev, 31. detsember 2026").forEach { description ->
            day(description).assertWidthIsAtLeast(MIN_TOUCH_TARGET).assertHeightIsAtLeast(MIN_TOUCH_TARGET)
        }
    }

    @Test
    fun `the english calendar reads english days and arrows`() {
        open(lang = AppLanguage.EN)

        day("Monday, 7 December 2026").assertIsSelected()
        assertTrue(shown("December 2026"))
        composeRule.onNode(hasContentDescription("Previous month")).assertExists()
        composeRule.onNode(hasContentDescription("Switch to text input mode")).assertExists()
        click("Next month")
        assertTrue(shown("January 2027"))
    }

    @Test
    fun `the month arrows turn the month and keep the chosen day`() {
        open()

        click(AppStrings.get("calendar.next_month", AppLanguage.ET))
        assertTrue(shown("Jaanuar 2027"))
        day("reede, 1. jaanuar 2027").assertIsNotSelected()

        click(AppStrings.get("calendar.prev_month", AppLanguage.ET))
        click(AppStrings.get("calendar.prev_month", AppLanguage.ET))
        assertTrue(shown("November 2026"))
        assertTrue(shown("7. detsember 2026"))
        assertTrue(confirmed.isEmpty())
    }

    @Test
    fun `a swipe on the days turns the month`() {
        open()

        composeRule.onNode(hasTestTag(DATE_PICKER_MONTH_GRID_TAG)).performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertTrue(shown("Jaanuar 2027"))

        composeRule.onNode(hasTestTag(DATE_PICKER_MONTH_GRID_TAG)).performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertTrue(shown("Detsember 2026"))
        assertTrue(confirmed.isEmpty())
    }

    @Test
    fun `the month label opens the month and year choice`() {
        open()

        composeRule.onNode(hasText("Detsember 2026") and hasClickAction()).performClick()
        composeRule.waitForIdle()
        click(AppStrings.get("calendar.next_year", AppLanguage.ET))
        composeRule.onNode(hasText(AppStrings.get("datepicker.ok", AppLanguage.ET)) and hasClickAction()).performClick()
        composeRule.waitForIdle()

        assertTrue(shown("Detsember 2027"))
        day("teisipäev, 7. detsember 2027").assertIsEnabled()
        assertTrue(confirmed.isEmpty())
    }

    @Test
    fun `days outside the bounds are disabled on both ends`() {
        open(bounds = PickerBounds(earliestIso = "2026-12-05", latestIso = "2026-12-20"))

        day("reede, 4. detsember 2026").assertIsNotEnabled()
        day("laupäev, 5. detsember 2026").assertIsEnabled()
        day("pühapäev, 20. detsember 2026").assertIsEnabled()
        day("esmaspäev, 21. detsember 2026").assertIsNotEnabled()
    }

    @Test
    fun `text input and back return to the chosen day's month and apply nothing`() {
        open()
        click(AppStrings.get("calendar.next_month", AppLanguage.ET))

        click("Lülitu tekstisisestusrežiimile")
        assertTrue(shown(AppStrings.get("datepicker.ok", AppLanguage.ET)))
        click("Lülitu kalendrisisestusrežiimile")

        assertTrue(shown("Detsember 2026"))
        day("esmaspäev, 7. detsember 2026").assertIsSelected()
        assertTrue(confirmed.isEmpty())
        day("teisipäev, 15. detsember 2026").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("2026-12-15"), confirmed)
    }

    @Test
    fun `the dialog title is a heading`() {
        open()

        composeRule.onNode(hasText("Alguskuupäev") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertExists()
    }

    @Test
    @Config(qualifiers = "w1137dp-h711dp-land-270dpi")
    fun `the whole calendar fits a landscape tablet at font scale 1,7`() {
        RuntimeEnvironment.setFontScale(1.7f)
        open(initialIso = "2026-08-17")

        val scrollRanges = composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .fetchSemanticsNodes()
            .map { it.config[SemanticsProperties.VerticalScrollAxisRange].maxValue() }
        assertEquals("the calendar needs no scrolling", listOf(0f), scrollRanges)
        day("esmaspäev, 31. august 2026").assertIsDisplayed()
        composeRule.onNode(hasText(AppStrings.get("datepicker.cancel", AppLanguage.ET)) and hasClickAction()).assertIsDisplayed()
        composeRule.onNode(hasContentDescription("Lülitu tekstisisestusrežiimile")).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun `every day can be reached on a small phone at font scale 1,7`() {
        RuntimeEnvironment.setFontScale(1.7f)
        open()

        composeRule.onNode(hasText(AppStrings.get("datepicker.cancel", AppLanguage.ET)) and hasClickAction()).assertIsDisplayed()
        day("neljapäev, 31. detsember 2026").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("2026-12-31"), confirmed)
    }
}
