package ee.nano.ui.diary

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.PREDEFINED_QUICK_MARK_ICONS
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.TestClock
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp")
class QuickMarkPickerHourTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val picks = mutableListOf<Triple<String, TimeSlot, Int?>>()

    private val content: @Composable () -> Unit = {
        CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
            MaterialTheme {
                QuickMarkPicker(
                    customIcons     = emptyList(),
                    onAddCustomIcon = {},
                    onPick          = { icon, slot, hour -> picks += Triple(icon, slot, hour) },
                    onDismiss       = {},
                    startHour       = { 14 }
                )
            }
        }
    }

    private fun picker() = composeRule.setContent(content)

    private fun addMark() {
        composeRule.onNodeWithTag("quickmark-emoji-${PREDEFINED_QUICK_MARK_ICONS[0]}").performScrollTo().performClick()
        composeRule.onNodeWithText("Lisa").performClick()
    }

    private fun openKeyboardPicker(hour: String) {
        composeRule.onNodeWithTag("quickmark-hour").performClick()
        composeRule.onNodeWithText("Vali tund").assertExists()
        composeRule.onNodeWithContentDescription("Sisesta kellaaeg klaviatuuriga").performScrollTo().performClick()
        composeRule.onNode(hasSetTextAction() and hasText(hour)).assertExists()
    }

    private fun typeTime(fromHour: String, hour: String, minute: String) {
        composeRule.onNode(hasSetTextAction() and hasText(fromHour)).performTextReplacement(hour)
        composeRule.onNode(hasSetTextAction() and hasText("00")).performTextReplacement(minute)
    }

    @Test
    fun `Tund starts on the given hour, which the mark keeps`() {
        picker()
        composeRule.onNodeWithTag("quickmark-hour").assertDoesNotExist()
        composeRule.onNodeWithText("Tund").performClick()
        composeRule.onNodeWithText("Kell 14:00").assertExists()
        addMark()
        composeRule.runOnIdle { assertEquals(listOf(Triple(PREDEFINED_QUICK_MARK_ICONS[0], TimeSlot.HOURLY, 14)), picks) }
    }

    @Test
    fun `the hour button reads as one button TalkBack says opens the hour picker`() {
        picker()
        composeRule.onNodeWithText("Tund").performClick()
        val node = composeRule.onNodeWithTag("quickmark-hour")
        node.assertHeightIsAtLeast(48.dp)
        val config = node.fetchSemanticsNode().config
        assertEquals(listOf("Kell 14:00"), config.getOrNull(SemanticsProperties.Text)?.map { it.text })
        assertEquals(Role.Button, config.getOrNull(SemanticsProperties.Role))
        assertEquals("Vali tund", config.getOrNull(SemanticsActions.OnClick)?.label)
    }

    @Test
    fun `the picker opens on the shown hour, and a keyboard-entered hour is saved without its minutes`() {
        picker()
        composeRule.onNodeWithText("Tund").performClick()
        openKeyboardPicker("14")
        typeTime(fromHour = "14", hour = "9", minute = "45")
        composeRule.onNodeWithText("OK").performClick()
        composeRule.onNodeWithText("Kell 09:00").assertExists()
        addMark()
        composeRule.runOnIdle { assertEquals(TimeSlot.HOURLY to 9, picks.single().second to picks.single().third) }
    }

    @Test
    fun `cancelling the hour picker keeps the hour`() {
        picker()
        composeRule.onNodeWithText("Tund").performClick()
        openKeyboardPicker("14")
        typeTime(fromHour = "14", hour = "9", minute = "00")
        composeRule.onAllNodesWithText("Tühista").onLast().performClick()
        composeRule.onNodeWithText("Vali tund").assertDoesNotExist()
        composeRule.onNodeWithText("Kell 14:00").assertExists()
    }

    @Test
    fun `a picked hour survives a named slot in between`() {
        picker()
        composeRule.onNodeWithText("Tund").performClick()
        openKeyboardPicker("14")
        typeTime(fromHour = "14", hour = "9", minute = "00")
        composeRule.onNodeWithText("OK").performClick()
        composeRule.onNodeWithText("Hommik").performClick()
        composeRule.onNodeWithTag("quickmark-hour").assertDoesNotExist()
        composeRule.onNodeWithText("Tund").performClick()
        composeRule.onNodeWithText("Kell 09:00").assertExists()
    }

    @Test
    fun `a named slot carries no hour`() {
        picker()
        composeRule.onNodeWithText("Tund").performClick()
        composeRule.onNodeWithText("Hommik").performClick()
        addMark()
        composeRule.runOnIdle { assertEquals(listOf(Triple(PREDEFINED_QUICK_MARK_ICONS[0], TimeSlot.MORNING, null)), picks) }
    }

    @Test
    fun `an open hour picker is restored on top and still sets the hour`() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent(content)
        composeRule.onNodeWithText("Tund").performClick()
        composeRule.onNodeWithTag("quickmark-hour").performClick()

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Vali tund").assertExists()
        composeRule.onNodeWithContentDescription("Sisesta kellaaeg klaviatuuriga").performScrollTo().performClick()
        typeTime(fromHour = "14", hour = "7", minute = "00")
        composeRule.onNodeWithText("OK").performClick()
        composeRule.onNodeWithText("Kell 07:00").assertExists()
    }

    @Test
    fun `the start hour is the Tallinn hour on today and a neutral hour on another day`() {
        val clock = TestClock("2026-01-09T21:30:00Z")
        assertEquals(23, quickMarkStartHour("2026-01-09", clock))
        assertEquals(QUICK_MARK_NEUTRAL_HOUR, quickMarkStartHour("2026-01-08", clock))
        clock.now = Instant.parse("2026-01-09T22:30:00Z")
        assertEquals(0, quickMarkStartHour("2026-01-10", clock))
        assertEquals(QUICK_MARK_NEUTRAL_HOUR, quickMarkStartHour("2026-01-09", clock))
    }
}
