package ee.nano.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.PollenSeverity
import ee.nano.testsupport.contrastRatio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class SeverityTextContrastTest {

    private val schemes = mapOf("light" to LightColors, "dark" to DarkColors)

    private fun ColorScheme.bases(): Map<String, Color> =
        mapOf("surface" to surface, "background" to background, "card" to surfaceColorAtElevation(1.dp))

    private fun ColorScheme.over(color: Color, alpha: Float): Map<String, Color> =
        bases().mapValues { (_, base) -> color.copy(alpha = alpha).compositeOver(base) }

    private fun ColorScheme.tableRows(): Map<String, Color> {
        val tints = buildMap {
            put("plain", Color.Transparent)
            put("forecast", surfaceVariant.copy(alpha = SeverityTints.ForecastRow))
            put("even", surfaceVariant.copy(alpha = SeverityTints.EvenRow))
            put("marked", SymptomMarkColor.copy(alpha = SeverityTints.MarkedRow))
            put("medication", MedicationBlue.copy(alpha = MedicationRowAlpha))
            SymptomFeelingColors.forEachIndexed { i, c -> put("feeling ${i + 1}", c.copy(alpha = SeverityTints.FeelingRow)) }
        }
        return bases().flatMap { (baseName, base) ->
            tints.map { (tintName, tint) -> "$tintName over $baseName" to tint.compositeOver(base) }
        }.toMap()
    }

    @Test
    fun `the badge label reads at 4,5 to 1 on its tint`() = forEachLevel { name, scheme, level ->
        scheme.over(level.color, SeverityTints.Badge).forEach { (bg, c) -> assertAtLeast(level.textColor(scheme), c, "$name $level badge on $bg") }
    }

    @Test
    fun `the card value reads at 4,5 to 1 on the card, though large text needs only 3`() = forEachLevel { name, scheme, level ->
        scheme.bases().forEach { (bg, c) -> assertAtLeast(level.textColor(scheme), c, "$name $level card value on $bg") }
    }

    @Test
    fun `trend arrows read at 4,5 to 1 on the card and the banner legends`() = forEachLevel { name, scheme, level ->
        val backdrops = scheme.bases() + scheme.over(scheme.surfaceVariant, SeverityTints.Banner).mapKeys { "banner over ${it.key}" }
        backdrops.forEach { (bg, c) -> assertAtLeast(level.textColor(scheme), c, "$name $level arrow on $bg") }
    }

    @Test
    fun `day total and diary chips read at 4,5 to 1 on their tint and species chips on surfaceVariant`() =
        forEachLevel { name, scheme, level ->
            scheme.over(level.color, SeverityTints.Chip).forEach { (bg, c) -> assertAtLeast(level.textColor(scheme), c, "$name $level chip on $bg") }
            assertAtLeast(level.textColor(scheme), scheme.surfaceVariant, "$name $level species chip")
        }

    @Test
    fun `Analuus values read at 4,5 to 1 on their secondaryContainer tile`() = forEachLevel { name, scheme, level ->
        scheme.over(scheme.secondaryContainer, SeverityTints.ValueTile).forEach { (bg, c) ->
            assertAtLeast(level.textColor(scheme), c, "$name $level Analüüs value on $bg")
        }
    }

    @Test
    fun `Analuus table cells read at 4,5 to 1 on every row tint over the table card`() = forEachLevel { name, scheme, level ->
        scheme.tableRows().forEach { (bg, c) -> assertAtLeast(level.textColor(scheme), c, "$name $level cell on $bg") }
    }

    @Test
    fun `the medication comparison's larger count reads at 4,5 to 1 on its card`() = forEachLevel { name, scheme, level ->
        scheme.over(scheme.surfaceVariant, SeverityTints.ComparisonCard).forEach { (bg, c) ->
            assertAtLeast(level.textColor(scheme), c, "$name $level comparison count on $bg")
        }
    }

    @Test
    fun `fills keep their values and the text keeps the level's hue, darker in light and lighter in dark`() {
        val fills = mapOf(
            PollenSeverity.NONE to Color(0xFF9E9E9E), PollenSeverity.LOW to Color(0xFF43A047),
            PollenSeverity.MODERATE to Color(0xFFF9A825), PollenSeverity.HIGH to Color(0xFFE65100),
        )
        assertEquals(PollenSeverity.entries.toSet(), fills.keys)
        fills.forEach { (level, fill) ->
            assertEquals("$level fill", fill, level.color)
            assertEquals("$level style fill", fill, level.style.color)
            val light = level.textColor(LightColors)
            val dark = level.textColor(DarkColors)
            assertTrue("$level light text is darker", lightness(light) < lightness(fill))
            if (level in FILL_PASSES_IN_DARK) {
                assertEquals("$level dark text is its fill", fill, dark)
            } else {
                assertTrue("$level dark text is lighter", lightness(dark) > lightness(fill))
            }
            listOf(light, dark).forEach { text ->
                if (level == PollenSeverity.NONE) {
                    assertTrue("$level text stays grey", text.red == text.green && text.green == text.blue)
                } else {
                    assertTrue("$level hue ${hue(text)} vs ${hue(fill)}", hueDistance(hue(text), hue(fill)) <= 1f)
                    assertTrue("$level saturation", abs(saturation(text) - saturation(fill)) <= 0.01f)
                }
            }
        }
    }

    @Test
    fun `hue distance wraps around 0 and 360`() {
        assertEquals(2f, hueDistance(359f, 1f), 0.001f)
        assertEquals(hue(Color(0xFFFF0000)), 0f, 0.001f)
        assertEquals(hue(Color(0xFFFF0004)), 359.06f, 0.01f)
    }

    private fun forEachLevel(check: (String, ColorScheme, PollenSeverity) -> Unit) {
        schemes.forEach { (name, scheme) -> PollenSeverity.entries.forEach { check(name, scheme, it) } }
    }

    private fun assertAtLeast(fg: Color, bg: Color, what: String) {
        val ratio = contrastRatio(fg, bg)
        assertTrue("$what: ${"%.2f".format(ratio)}:1 is below $CHOSEN_MIN:1", ratio >= CHOSEN_MIN)
    }

    private fun lightness(c: Color): Float = (max(c.red, max(c.green, c.blue)) + min(c.red, min(c.green, c.blue))) / 2f

    private fun saturation(c: Color): Float {
        val hi = max(c.red, max(c.green, c.blue))
        val lo = min(c.red, min(c.green, c.blue))
        val l = (hi + lo) / 2f
        return if (hi == lo) 0f else (hi - lo) / (1f - abs(2f * l - 1f))
    }

    private fun hue(c: Color): Float {
        val hi = max(c.red, max(c.green, c.blue))
        val lo = min(c.red, min(c.green, c.blue))
        val d = hi - lo
        val h = when (hi) {
            c.red -> ((c.green - c.blue) / d).mod(6f)
            c.green -> (c.blue - c.red) / d + 2f
            else -> (c.red - c.green) / d + 4f
        }
        return h * 60f
    }

    private fun hueDistance(a: Float, b: Float): Float = abs(a - b).let { min(it, 360f - it) }

    private companion object {
        const val CHOSEN_MIN = 4.6f
        val FILL_PASSES_IN_DARK = setOf(PollenSeverity.MODERATE)
    }
}
