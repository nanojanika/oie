package ee.nano.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.CHILD_COLOR_COUNT
import ee.nano.domain.model.DEPENDENT_COLOR_COUNT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemePaletteContrastTest {

    private val schemes = mapOf("light" to LightColors, "dark" to DarkColors)

    private fun ColorScheme.lineBackdrops(): Map<String, Color> {
        val card = surfaceColorAtElevation(1.dp)
        return mapOf(
            "surface" to surface, "background" to background, "card" to card,
            "legend" to surfaceVariant.copy(alpha = 0.5f).compositeOver(card)
        )
    }

    private fun ColorScheme.backdrops() = mapOf("surface" to surface, "background" to background)

    @Test
    fun `every chart line clears 3 to 1 on the card and the page in both schemes`() {
        schemes.forEach { (name, scheme) ->
            assertEquals(8, scheme.indicatorSeriesColors.size)
            (scheme.indicatorSeriesColors + scheme.sumSeriesColor).forEachIndexed { i, line ->
                scheme.lineBackdrops().forEach { (bgName, bg) -> assertAtLeast(3f, line, bg, "$name series ${i + 1} on $bgName") }
            }
        }
    }

    @Test
    fun `every species keeps its own series colour, whatever else is selected, in both schemes`() {
        val slots = mapOf(
            OieIndicator.ALTERNARIA to 0, OieIndicator.JUNIPER to 1, OieIndicator.BIRCH to 2,
            OieIndicator.GRASS to 3, OieIndicator.ALDER to 4, OieIndicator.MUGWORT to 5,
            OieIndicator.HAZEL to 6, OieIndicator.GOOSEFOOT to 7,
        )
        assertEquals(OieIndicator.entries.toSet(), slots.keys)
        schemes.forEach { (name, scheme) ->
            slots.forEach { (indicator, slot) ->
                assertEquals("$name $indicator", scheme.indicatorSeriesColors[slot], scheme.indicatorSeriesColor(indicator))
            }
            assertEquals("$name distinct", slots.size, OieIndicator.entries.map { scheme.indicatorSeriesColor(it) }.toSet().size)
        }
    }

    @Test
    fun `a selected person chip's label reads at 4,5 to 1 on its tint in both schemes`() {
        schemes.forEach { (name, scheme) ->
            assertEquals(CHILD_COLOR_COUNT, scheme.childColors.size)
            assertEquals(DEPENDENT_COLOR_COUNT, scheme.dependentColors.size)
            (scheme.childColors + scheme.dependentColors).forEachIndexed { i, person ->
                scheme.backdrops().forEach { (bgName, bg) ->
                    val tint = person.accent.copy(alpha = 0.20f).compositeOver(bg)
                    assertAtLeast(4.5f, person.label, tint, "$name person colour $i on $bgName")
                }
            }
        }
    }

    @Test
    fun `chart axis labels read at 4,5 to 1 in both schemes`() {
        schemes.forEach { (name, scheme) ->
            scheme.backdrops().forEach { (bgName, bg) -> assertAtLeast(4.5f, scheme.chartAxisLabel, bg, "$name axis on $bgName") }
        }
    }

    @Test
    fun `colours that passed contrast keep their pre values and the accents never change`() {
        listOf(1, 3, 5, 6).forEach { i -> assertEquals("light series ${i + 1}", PRE_PALETTE_SERIES[i], LightColors.indicatorSeriesColors[i]) }
        listOf(0, 2, 4, 5, 7).forEach { i -> assertEquals("dark series ${i + 1}", PRE_PALETTE_SERIES[i], DarkColors.indicatorSeriesColors[i]) }
        assertEquals(listOf(7), LightColors.childColors.indices.filter { LightColors.childColors[it].label == PRE_PALETTE_CHILD[it] })
        assertEquals(listOf(0, 1, 2, 5, 6), DarkColors.childColors.indices.filter { DarkColors.childColors[it].label == PRE_PALETTE_CHILD[it] })
        assertEquals(listOf(0, 2, 3, 6, 7), DarkColors.dependentColors.indices.filter { DarkColors.dependentColors[it].label == PRE_PALETTE_DEPENDENT[it] })
        schemes.values.forEach { scheme ->
            assertEquals(PRE_PALETTE_CHILD, scheme.childColors.map { it.accent })
            assertEquals(PRE_PALETTE_DEPENDENT, scheme.dependentColors.map { it.accent })
        }
        assertEquals(Color(0xFF424242), LightColors.sumSeriesColor)
        assertEquals(Color(0xFFBDBDBD), DarkColors.sumSeriesColor)
    }

    @Test
    fun `an index outside the palette falls back to the first slot`() {
        assertEquals(LightColors.childColors[0], LightColors.childColor(CHILD_COLOR_COUNT))
        assertEquals(DarkColors.dependentColors[0], DarkColors.dependentColor(-1))
    }

    private fun assertAtLeast(min: Float, fg: Color, bg: Color, what: String) {
        val ratio = contrast(fg, bg)
        assertTrue("$what: ${"%.2f".format(ratio)}:1 is below $min:1", ratio >= min)
    }

    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    private companion object {
        val PRE_PALETTE_SERIES = listOf(
            Color(0xFF43A047), Color(0xFF9C27B0), Color(0xFFF9A825), Color(0xFF8D6E63),
            Color(0xFF26A69A), Color(0xFFEF5350), Color(0xFF5C6BC0), Color(0xFF29B6F6),
        )
        val PRE_PALETTE_CHILD = listOf(
            Color(0xFF4CAF50), Color(0xFF2196F3), Color(0xFFFF9800), Color(0xFF9C27B0),
            Color(0xFFF44336), Color(0xFF00BCD4), Color(0xFFFF5722), Color(0xFF3F51B5),
        )
        val PRE_PALETTE_DEPENDENT = listOf(
            Color(0xFFF06292), Color(0xFFAB47BC), Color(0xFF26C6DA), Color(0xFFFF8A65),
            Color(0xFF8D6E63), Color(0xFF78909C), Color(0xFF9CCC65), Color(0xFFFFCA28),
        )
    }
}
