package ee.nano.ui.common

import androidx.compose.ui.graphics.asComposeCanvas
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.FontWeight
import org.jetbrains.skia.Surface
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChartTextPaintIosTest {

    private fun ink(text: String, bold: Boolean = false, color: Int? = null): Pair<Int, Int> {
        val surface = Surface.makeRasterN32Premul(160, 48)
        val paint = ChartTextPaint().also {
            it.textSize = 24f
            it.isBold = bold
            if (color != null) it.color = color
        }
        drawChartText(surface.canvas.asComposeCanvas(), text, 8f, 36f, paint)
        val bytes = (surface.makeImageSnapshot().peekPixels() ?: error("no raster pixels")).buffer.bytes
        var drawn = 0
        var coloured = 0
        for (i in bytes.indices step 4) {
            val b = bytes[i].toInt() and 0xFF
            val g = bytes[i + 1].toInt() and 0xFF
            val r = bytes[i + 2].toInt() and 0xFF
            val a = bytes[i + 3].toInt() and 0xFF
            if (a == 0) continue
            drawn++
            if (maxOf(abs(r - g), abs(g - b), abs(r - b)) > 40) coloured++
        }
        return drawn to coloured
    }

    @Test
    fun `digits labels and emoji leave ink on the canvas`() {
        for (text in listOf("12", "5.6", "1. okt", MARKED_DAY_ICON, "🤧", "❤️", "👩‍👧")) {
            assertTrue(ink(text).first > 0, "nothing drawn for '$text'")
        }
        assertTrue(ink("12", bold = true).first > ink("12").first, "bold draws no heavier than regular")
    }

    @Test
    fun `an emoji is drawn in colour and a digit is not`() {
        for (text in listOf("🤧", "❤️")) assertTrue(ink(text).second > 0, "'$text' not drawn in colour")
        assertEquals(0, ink("12").second, "a digit drawn in colour")
    }

    @Test
    fun `the marked day circle is drawn in the colour of the paint`() {
        assertEquals(0, ink(MARKED_DAY_ICON).second, "the circle drawn in a colour of its own")
        assertTrue(ink(MARKED_DAY_ICON, color = 0xFF1E3A8A.toInt()).second > 0, "the circle not drawn in the paint colour")
    }

    @Test
    fun `measurements and metrics come from a real font and a zwj sequence is one glyph`() {
        val paint = ChartTextPaint().also { it.textSize = 20f }
        assertTrue(paint.measureText("12") > 0f)
        assertEquals(0f, paint.measureText(""))
        val one = paint.measureText("🤧")
        assertTrue(one > 0f)
        assertTrue(paint.measureText("👩‍👧") < one * 1.5f, "the zwj sequence is drawn as two glyphs")
        assertTrue(paint.ascent() < 0f && paint.descent() > 0f, "ascent ${paint.ascent()}, descent ${paint.descent()}")
    }

    @Test
    fun `an empty text draws nothing and does not throw`() {
        assertEquals(0, ink("").first)
    }

    @Test
    fun `the system ui font is found in a regular and a real bold face`() {
        val regular = chartFace(FontStyle.NORMAL)
        val bold = chartFace(FontStyle.BOLD)
        assertEquals(CHART_SYSTEM_FAMILY, regular.typeface?.familyName)
        assertEquals(CHART_SYSTEM_FAMILY, bold.typeface?.familyName)
        assertTrue(bold.isBold && (bold.typeface?.fontStyle?.weight ?: 0) >= FontWeight.SEMI_BOLD)
    }
}
