package ee.nano.ui.diary

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.PollenSeverity
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.MARKED_DAY_ICON
import org.junit.Assert.assertNotNull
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
class MarkedDayCellRenderTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var hostView: View

    private val marked = CalendarDay(dateStr = "2026-05-06", dayNum = 6, pollenMaxSeverity = PollenSeverity.LOW)

    private fun setWeek(rowWidth: Int, fontScale: Float) {
        composeRule.setContent {
            hostView = LocalView.current
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = fontScale)) {
                MaterialTheme {
                    Row(Modifier.width(rowWidth.dp).background(Color.White)) {
                        (3..9).forEach { n ->
                            val day = if (n == 6) marked else CalendarDay(dateStr = "2026-05-0$n", dayNum = n)
                            SymptomDayCell(
                                day = day,
                                isMarked = n == 6,
                                modifier = Modifier.weight(1f),
                                onClick = {},
                                onLongClick = {}
                            )
                        }
                    }
                }
            }
        }
    }

    private fun captureCell(): PixelMap {
        composeRule.waitForIdle()
        val cell = composeRule.onNodeWithTag("symptom-day-${marked.dateStr}").fetchSemanticsNode().boundsInWindow
        val root = hostView.rootView
        val full = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        composeRule.runOnUiThread { root.draw(Canvas(full)) }
        val left = cell.left.roundToInt().coerceIn(0, full.width)
        val top = cell.top.roundToInt().coerceIn(0, full.height)
        val right = cell.right.roundToInt().coerceIn(left, full.width)
        val bottom = cell.bottom.roundToInt().coerceIn(top, full.height)
        assertTrue("the marked cell has no visible area: $cell in ${full.width}x${full.height}", right > left && bottom > top)
        val crop = Bitmap.createBitmap(full, left, top, right - left, bottom - top)
        return crop.asImageBitmap().toPixelMap()
    }

    private data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val height get() = bottom - top + 1
    }

    private fun PixelMap.boxOf(match: (Color) -> Boolean): Box? {
        var l = Int.MAX_VALUE; var t = Int.MAX_VALUE; var r = -1; var b = -1
        for (y in 0 until height) for (x in 0 until width) {
            if (match(this[x, y])) {
                if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y
            }
        }
        return if (r < 0) null else Box(l, t, r, b)
    }

    private fun isMarkBlue(c: Color) = c.blue > 0.4f && c.red < 0.25f && c.green < 0.35f

    private fun isDotGreen(c: Color) = c.green > 0.5f && c.red < 0.45f && c.blue < 0.45f

    private fun assertMarkFits(rowWidth: Int, fontScale: Float) {
        setWeek(rowWidth, fontScale)
        composeRule.onNodeWithText(MARKED_DAY_ICON, useUnmergedTree = true).assertExists()
        val pixels = captureCell()
        val cellHeight = pixels.height

        val mark = pixels.boxOf(::isMarkBlue)
        assertNotNull("the ⬤ drew no dark-blue pixels (${pixels.width}x$cellHeight)", mark)
        val dot = pixels.boxOf(::isDotGreen)
        assertNotNull("the pollen dot drew no pixels", dot)
        mark!!; dot!!

        val where = "width $rowWidth dp, font scale $fontScale, cell ${pixels.width}x$cellHeight px"
        assertTrue("⬤ touches the cell's left or right edge (clipped?) at $where: $mark", mark.left > 0 && mark.right < pixels.width - 1)
        assertTrue("⬤ touches the cell's top edge (clipped?) at $where: $mark", mark.top > 0)
        assertTrue("⬤ touches the cell's bottom edge (clipped?) at $where: $mark", mark.bottom < cellHeight - 1)
        assertTrue("⬤ overlaps the pollen dot at $where: $mark / $dot", mark.bottom < dot.top)
        assertTrue("⬤ looks cut ($mark) at $where", mark.height * 10 >= (mark.right - mark.left + 1) * 7)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port")
    fun `portrait at font scale 1`() = assertMarkFits(rowWidth = 360, fontScale = 1f)

    @Test
    @Config(qualifiers = "w360dp-h640dp-port")
    fun `portrait at font scale 2`() = assertMarkFits(rowWidth = 360, fontScale = 2f)

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun `phone landscape at font scale 1`() {
        assertMarkFits(rowWidth = 320, fontScale = 1f)
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun `phone landscape at font scale 2`() {
        assertMarkFits(rowWidth = 320, fontScale = 2f)
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun `phone landscape full width`() {
        assertMarkFits(rowWidth = 624, fontScale = 2f)
    }
}
