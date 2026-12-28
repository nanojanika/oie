package ee.nano.ui.diary

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import ee.nano.testsupport.RobolectricSdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SymptomDayFocusOutlineTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var hostView: View
    private val day = CalendarDay(dateStr = "2026-05-06", dayNum = 6)
    private val other = CalendarDay(dateStr = "2026-05-07", dayNum = 7)
    private val requester = FocusRequester()
    private val readOnly = mutableStateOf(false)

    private lateinit var inputModes: InputModeManager

    private fun show() = composeRule.setContent {
        hostView = LocalView.current
        inputModes = LocalInputModeManager.current
        MaterialTheme {
            Row(Modifier.width(240.dp).background(Color.White)) {
                SymptomDayCell(
                    day = day,
                    isMarked = false,
                    isReadOnly = readOnly.value,
                    modifier = Modifier.weight(1f),
                    focusRequester = requester,
                    onClick = {},
                    onLongClick = {}
                )
                SymptomDayCell(day = other, isMarked = false, isReadOnly = readOnly.value, modifier = Modifier.weight(1f), onClick = {}, onLongClick = {})
            }
        }
    }

    private fun darkPixels(date: String): Int {
        composeRule.waitForIdle()
        val cell = composeRule.onNodeWithTag("symptom-day-$date").fetchSemanticsNode().boundsInWindow
        val root = hostView.rootView
        val full = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        composeRule.runOnUiThread { root.draw(Canvas(full)) }
        val crop = Bitmap.createBitmap(
            full,
            cell.left.roundToInt(),
            cell.top.roundToInt(),
            (cell.width.roundToInt()).coerceAtLeast(1),
            (cell.height.roundToInt()).coerceAtLeast(1)
        ).asImageBitmap().toPixelMap()
        var dark = 0
        for (y in 0 until crop.height) for (x in 0 until crop.width) {
            val c = crop[x, y]
            if (c.red < 0.4f && c.green < 0.4f && c.blue < 0.4f) dark++
        }
        return dark
    }

    @Test
    fun `a focused day draws its outline in keyboard mode only`() {
        show()
        val unfocused = darkPixels(day.dateStr)
        composeRule.onNodeWithTag("symptom-day-${other.dateStr}").performClick()
        assertEquals(InputMode.Touch, composeRule.runOnIdle { inputModes.inputMode })
        composeRule.runOnIdle { requester.requestFocus() }
        composeRule.onNodeWithTag("symptom-day-${day.dateStr}").assertIsFocused()
        assertTrue(darkPixels(day.dateStr) <= unfocused + 5)

        composeRule.runOnIdle { inputModes.requestInputMode(InputMode.Keyboard) }
        assertEquals(InputMode.Keyboard, composeRule.runOnIdle { inputModes.inputMode })
        val focused = darkPixels(day.dateStr)
        assertTrue("focused $focused vs unfocused $unfocused dark pixels", focused > unfocused + 40)
        assertTrue("the other day draws no outline", darkPixels(other.dateStr) <= unfocused + 5)

        composeRule.runOnIdle { readOnly.value = true }
        assertTrue(darkPixels(day.dateStr) > unfocused + 40)
    }
}
