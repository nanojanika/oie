package ee.nano.ui.common

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.theme.PollenTheme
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
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UndoBarLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `at 320 dp and font scale 1, 1,5 and 2 the message and the action never overlap, in Estonian and English`() {
        var fontScale by mutableStateOf(1f)
        var case by mutableStateOf(cases().first())
        lateinit var density: Density
        composeRule.setContent {
            density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                PollenTheme {
                    Box(Modifier.width(320.dp).height(600.dp)) {
                        UndoSnackbar(message = case.message, actionLabel = case.action, modifier = Modifier.testTag(BAR), onUndo = {})
                    }
                }
            }
        }
        val failures = mutableListOf<String>()
        for (scale in listOf(1f, 1.5f, 2f)) for (c in cases()) {
            fontScale = scale
            case = c
            composeRule.waitForIdle()
            val label = "${c.message} @ $scale"
            val message = composeRule.onNodeWithText(c.message, useUnmergedTree = true)
            val action = composeRule.onNodeWithText(c.action, useUnmergedTree = true)
            val m = message.getBoundsInRoot().let { Rect(it.left.value, it.top.value, it.right.value, it.bottom.value) }
            val a = action.getBoundsInRoot().let { Rect(it.left.value, it.top.value, it.right.value, it.bottom.value) }
            val b = composeRule.onNodeWithTag(BAR).getBoundsInRoot().let { Rect(it.left.value, it.top.value, it.right.value, it.bottom.value) }
            if (m.overlaps(a)) failures += "$label: message $m overlaps action $a"
            if (!b.contains(m.topLeft) || !b.contains(Offset(m.right - 1, m.bottom - 1))) failures += "$label: message $m outside the bar $b"
            if (!b.contains(a.topLeft) || !b.contains(Offset(a.right - 1, a.bottom - 1))) failures += "$label: action $a outside the bar $b"
            if (a.top < m.bottom && a.left < m.right) failures += "$label: the action is not after the message"
            if (a.top >= m.bottom && a.center.x < b.center.x) failures += "$label: the action below is not at the end"
            if (cutOff(message)) failures += "$label: the message is cut off"
            if (cutOff(action)) failures += "$label: the action is cut off"
            val touch = composeRule.onNode(hasClickAction() and hasText(c.action)).fetchSemanticsNode().touchBoundsInRoot
            if (with(density) { touch.height.toDp() < 48.dp || touch.width.toDp() < 48.dp }) failures += "$label: the action's touch target is $touch"
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun `a message that fits keeps the action on its line`() {
        composeRule.setContent {
            PollenTheme {
                Box(Modifier.width(411.dp).height(600.dp)) {
                    UndoSnackbar(message = "Päevamärge eemaldatud", actionLabel = "Võta tagasi", onUndo = {})
                }
            }
        }
        val m = composeRule.onNodeWithText("Päevamärge eemaldatud", useUnmergedTree = true).getBoundsInRoot()
        val a = composeRule.onNodeWithText("Võta tagasi", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("one line: the action sits beside the message, not below it ($m, $a)", a.top < m.bottom && a.bottom > m.top)
        assertFalse(cutOff(composeRule.onNodeWithText("Päevamärge eemaldatud", useUnmergedTree = true)))
    }

    @Test
    fun `tapping the action on its own line runs the undo`() {
        var undone = 0
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                PollenTheme {
                    Box(Modifier.width(320.dp).height(600.dp)) {
                        UndoSnackbar(message = "Päevamärge eemaldatud", actionLabel = "Võta tagasi", onUndo = { undone++ })
                    }
                }
            }
        }
        composeRule.onNode(hasClickAction() and hasText("Võta tagasi")).performClick()
        assertEquals(1, undone)
    }

    @Test
    fun `a notice without an action keeps its one line inside the bar`() {
        composeRule.setContent {
            PollenTheme {
                Box(Modifier.width(320.dp).height(600.dp)) {
                    UndoSnackbar(
                        message = AppStrings.get("undo.mark_not_restored", AppLanguage.ET),
                        actionLabel = null,
                        modifier = Modifier.testTag(BAR),
                        onUndo = {}
                    )
                }
            }
        }
        val text = composeRule.onNodeWithText(AppStrings.get("undo.mark_not_restored", AppLanguage.ET), useUnmergedTree = true)
        assertFalse(cutOff(text))
        val m = text.getBoundsInRoot()
        val b = composeRule.onNodeWithTag(BAR).getBoundsInRoot()
        assertTrue("$m inside $b", m.top >= b.top && m.bottom <= b.bottom && m.left >= b.left && m.right <= b.right)
    }

    private fun cutOff(node: SemanticsNodeInteraction): Boolean {
        val results = mutableListOf<TextLayoutResult>()
        val _ = node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        val layout = results.single()
        val text = layout.layoutInput.text.text
        return layout.didOverflowHeight || layout.getLineEnd(layout.lineCount - 1, visibleEnd = true) < text.length
    }

    private companion object {
        const val BAR = "undo-bar"
    }

    private data class Case(val message: String, val action: String)

    private fun cases(): List<Case> = AppLanguage.entries.flatMap { lang ->
        listOf(
            Case(AppStrings.get("undo.mark_removed", lang), AppStrings.get("undo.restore_mark", lang)),
            Case(
                String.format(Locale.ROOT, AppStrings.get("undo.location_changed", lang), "Kohtla-Järve"),
                AppStrings.get("undo.action", lang)
            ),
        )
    }
}
