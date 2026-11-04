package ee.nano.ui.diary

import android.app.Application
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.calendarDayDescription
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SymptomDayCellFocusTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val days = (4..6).map { CalendarDay(dateStr = "2026-05-0$it", dayNum = it) }
    private val padding = CalendarDay(dateStr = "2026-05-07", isPadding = true)
    private val taps = mutableListOf<String>()
    private val longPresses = mutableListOf<String>()
    private val firstRequester = FocusRequester()
    private lateinit var focusManager: FocusManager

    private val readOnly = mutableStateOf(false)

    private fun show(isReadOnly: Boolean = false) = composeRule.setContent {
        focusManager = LocalFocusManager.current
        CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
            MaterialTheme {
                Row {
                    days.forEach { day ->
                        SymptomDayCell(
                            day = day,
                            isMarked = day.dayNum == 5,
                            isReadOnly = isReadOnly || readOnly.value,
                            modifier = Modifier.weight(1f),
                            focusRequester = if (day == days.first()) firstRequester else null,
                            onClick = { taps += day.dateStr },
                            onLongClick = { longPresses += day.dateStr }
                        )
                    }
                    SymptomDayCell(day = padding, isMarked = false, modifier = Modifier.weight(1f), onClick = {}, onLongClick = {})
                }
            }
        }
    }

    private fun day(index: Int) = composeRule.onNodeWithTag("symptom-day-${days[index].dateStr}")

    @Test
    fun `focus moves from day to day in one step`() {
        show()
        composeRule.runOnIdle { firstRequester.requestFocus() }
        day(0).assertIsFocused()

        composeRule.runOnIdle { focusManager.moveFocus(FocusDirection.Next) }
        day(1).assertIsFocused()
        day(0).assertIsNotFocused()

        composeRule.runOnIdle { focusManager.moveFocus(FocusDirection.Next) }
        day(2).assertIsFocused()
        day(1).assertIsNotFocused()
    }

    @Test
    fun `a focused day keeps focus when it turns read-only and back`() {
        show()
        composeRule.runOnIdle { firstRequester.requestFocus() }
        day(0).assertIsFocused()

        composeRule.runOnIdle { readOnly.value = true }
        day(0).assertIsFocused()
        assertNull(day(0).fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick))

        composeRule.runOnIdle { readOnly.value = false }
        day(0).assertIsFocused()
        day(0).performKeyInput { pressKey(Key.Enter) }
        composeRule.runOnIdle { assertEquals(listOf(days[0].dateStr), taps) }
    }

    @Test
    fun `Enter on the focused day taps it`() {
        show()
        composeRule.runOnIdle { firstRequester.requestFocus() }
        day(0).performKeyInput { pressKey(Key.Enter) }
        composeRule.runOnIdle { assertEquals(listOf(days[0].dateStr), taps) }
    }

    @Test
    fun `every click key taps, a held one long-presses, a release alone does nothing`() {
        show()
        composeRule.runOnIdle { firstRequester.requestFocus() }
        listOf(Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar).forEach { key ->
            day(0).performKeyInput { pressKey(key) }
        }
        composeRule.runOnIdle { assertEquals(List(3) { days[0].dateStr }, taps) }

        composeRule.runOnIdle { readOnly.value = true }
        day(0).performKeyInput { keyDown(Key.Enter) }
        composeRule.runOnIdle { readOnly.value = false }
        day(0).performKeyInput { keyUp(Key.Enter) }
        composeRule.runOnIdle { assertEquals(3, taps.size) }

        composeRule.mainClock.autoAdvance = false
        day(0).performKeyInput { keyDown(Key.Enter) }
        composeRule.mainClock.advanceTimeBy(LONG_PRESS_MS)
        day(0).performKeyInput { keyUp(Key.Enter) }
        composeRule.mainClock.autoAdvance = true
        composeRule.runOnIdle {
            assertEquals(listOf(days[0].dateStr), longPresses)
            assertEquals(3, taps.size)
        }
    }

    @Test
    fun `a held key's repeat on a day that turned editable starts no press`() {
        show()
        composeRule.runOnIdle { firstRequester.requestFocus() }
        composeRule.runOnIdle { readOnly.value = true }
        day(0).performKeyInput { keyDown(Key.Enter) }
        composeRule.runOnIdle { readOnly.value = false }
        day(0).performKeyPress(enter(AndroidKeyEvent.ACTION_DOWN, repeat = 1))
        day(0).performKeyPress(enter(AndroidKeyEvent.ACTION_UP, repeat = 0))
        composeRule.runOnIdle {
            assertEquals(emptyList<String>(), taps)
            assertEquals(emptyList<String>(), longPresses)
        }
    }

    private fun enter(action: Int, repeat: Int) =
        KeyEvent(AndroidKeyEvent(0L, 0L, action, AndroidKeyEvent.KEYCODE_ENTER, repeat))

    @Test
    fun `focus moves back day to day in one step`() {
        show()
        composeRule.runOnIdle { firstRequester.requestFocus() }
        composeRule.runOnIdle { focusManager.moveFocus(FocusDirection.Next) }
        composeRule.runOnIdle { focusManager.moveFocus(FocusDirection.Next) }
        day(2).assertIsFocused()
        composeRule.runOnIdle { focusManager.moveFocus(FocusDirection.Previous) }
        day(1).assertIsFocused()
    }

    @Test
    fun `TalkBack gets the sentence and both named actions`() {
        show()
        val node = day(1).fetchSemanticsNode()
        assertEquals(
            listOf(calendarDayDescription(days[1], AppLanguage.EN, isMarked = true)),
            node.config.getOrNull(SemanticsProperties.ContentDescription)
        )
        assertEquals(symptomDayClickLabel(isMarked = true, isReadOnly = false, lang = AppLanguage.EN), node.config[SemanticsActions.OnClick].label)
        assertEquals(AppStrings.get("calendar.day.note_action", AppLanguage.EN), node.config[SemanticsActions.OnLongClick].label)
        assertNotNull(node.config.getOrNull(SemanticsActions.RequestFocus))

        day(1).performSemanticsAction(SemanticsActions.OnLongClick)
        day(1).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.runOnIdle {
            assertEquals(listOf(days[1].dateStr), longPresses)
            assertEquals(listOf(days[1].dateStr), taps)
        }
    }

    @Test
    fun `a read-only day takes focus but offers no action`() {
        show(isReadOnly = true)
        composeRule.runOnIdle { firstRequester.requestFocus() }
        day(0).assertIsFocused()
        composeRule.runOnIdle { focusManager.moveFocus(FocusDirection.Next) }
        day(1).assertIsFocused()

        val node = day(1).fetchSemanticsNode()
        assertNull(node.config.getOrNull(SemanticsActions.OnClick))
        assertNull(node.config.getOrNull(SemanticsActions.OnLongClick))
        day(1).performKeyInput { pressKey(Key.Enter) }
        composeRule.runOnIdle { assertEquals(emptyList<String>(), taps) }
    }

    @Test
    fun `a padding day is no focus target`() {
        show()
        val node = composeRule.onNodeWithTag("symptom-day-${padding.dateStr}").fetchSemanticsNode()
        assertNull(node.config.getOrNull(SemanticsActions.RequestFocus))
        assertNull(node.config.getOrNull(SemanticsActions.OnClick))
    }

    private companion object {
        const val LONG_PRESS_MS = 1_000L
    }
}
