package ee.nano.ui.common

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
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
class DateInputDialogDayTapTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val confirmed = mutableListOf<String>()
    private var dismissed = 0
    private var open by mutableStateOf(true)

    private fun show(initialIso: String = "2026-09-07", bounds: PickerBounds = PickerBounds()) {
        composeRule.setContent {
            if (open) {
                DateInputDialog(
                    title      = "Alguskuupäev",
                    initialIso = initialIso,
                    lang       = AppLanguage.ET,
                    bounds     = bounds,
                    onConfirm  = { iso ->
                        confirmed += iso
                        open = false
                    },
                    onDismiss  = {
                        dismissed++
                        open = false
                    }
                )
            }
        }
    }

    private fun day(text: String) = composeRule.onNode(hasContentDescription(", $text", substring = true) and hasClickAction())

    private fun count(matcher: SemanticsMatcher) = composeRule.onAllNodes(matcher).fetchSemanticsNodes().size

    private fun okShown() = count(hasText(AppStrings.get("datepicker.ok", AppLanguage.ET)) and hasClickAction()) > 0

    private fun dialogShown() = count(hasText(AppStrings.get("datepicker.cancel", AppLanguage.ET))) > 0

    private fun toTextInput() = composeRule.onNode(hasContentDescription("Lülitu tekstisisestusrežiimile")).performClick()

    private fun toCalendar() = composeRule.onNode(hasContentDescription("Lülitu kalendrisisestusrežiimile")).performClick()

    @Test
    fun `a day tapped in the calendar applies at once and closes the dialog without ok`() {
        show()
        assertFalse(okShown())

        day("15. september 2026").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("2026-09-15"), confirmed)
        assertFalse(dialogShown())
    }

    @Test
    fun `the day already chosen applies when it is tapped`() {
        show()

        day("7. september 2026").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("2026-09-07"), confirmed)
        assertFalse(dialogShown())
    }

    @Test
    fun `turning the month and cancelling apply nothing`() {
        show()

        composeRule.onNode(hasContentDescription(AppStrings.get("calendar.next_month", AppLanguage.ET))).performClick()
        composeRule.waitForIdle()
        assertTrue(dialogShown())
        assertTrue(confirmed.isEmpty())

        composeRule.onNode(hasText(AppStrings.get("datepicker.cancel", AppLanguage.ET)) and hasClickAction()).performClick()
        composeRule.waitForIdle()

        assertTrue(confirmed.isEmpty())
        assertEquals(1, dismissed)
        assertFalse(dialogShown())
    }

    @Test
    fun `a day outside the bounds cannot be tapped`() {
        show(bounds = PickerBounds(latestIso = "2026-09-10"))

        day("15. september 2026").assertIsNotEnabled().performClick()
        composeRule.waitForIdle()

        assertTrue(confirmed.isEmpty())
        assertTrue(dialogShown())
    }

    @Test
    fun `a typed date applies only with ok and switching back to the calendar applies nothing`() {
        show()
        toTextInput()
        assertTrue("ok in text input", okShown())

        composeRule.onNode(hasSetTextAction()).performTextReplacement("15092026")
        composeRule.waitForIdle()
        assertTrue("typing applied $confirmed", confirmed.isEmpty())

        toCalendar()
        composeRule.waitForIdle()
        assertTrue("switching applied $confirmed", confirmed.isEmpty())
        assertTrue("dialog closed on switch", dialogShown())
        assertFalse("ok in calendar", okShown())

        toTextInput()
        composeRule.onNode(hasText(AppStrings.get("datepicker.ok", AppLanguage.ET)) and hasClickAction()).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("2026-09-15"), confirmed)
        assertFalse(dialogShown())
    }

    @Test
    fun `a typed day past the end of the month keeps ok disabled in a tall window too`() {
        show()
        toTextInput()

        composeRule.onNode(hasSetTextAction()).performTextReplacement("31042026")
        composeRule.waitForIdle()

        assertTrue(count(hasText(AppStrings.get("datepicker.no_such_date", AppLanguage.ET))) > 0)
        composeRule.onNode(hasText(AppStrings.get("datepicker.ok", AppLanguage.ET)) and hasClickAction()).assertIsNotEnabled()
        assertTrue(confirmed.isEmpty())
    }
}
