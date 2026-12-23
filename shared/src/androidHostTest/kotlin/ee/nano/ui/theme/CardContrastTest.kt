package ee.nano.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import ee.nano.domain.enum.PollenSeverity
import ee.nano.testsupport.contrastRatio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardContrastTest {

    private val dark = DarkColors
    private val card = dark.cardContainer

    private val nested = mapOf(
        "chart legend" to dark.surfaceVariant.copy(alpha = 0.50f).compositeOver(card),
        "comparison card" to dark.surfaceVariant.copy(alpha = SeverityTints.ComparisonCard).compositeOver(card),
        "symptom section" to section(),
        "value tile" to dark.secondaryContainer.copy(alpha = SeverityTints.ValueTile).compositeOver(section()),
        "missing pollen note" to dark.secondaryContainer.copy(alpha = 0.50f).compositeOver(card),
    )

    private fun section() = dark.surfaceVariant.copy(alpha = 0.35f).compositeOver(card)

    @Test
    fun `the dark card stands out from the page and a sheet by a lighter container and an outline`() {
        mapOf("page" to dark.background, "sheet" to dark.sheetContainer).forEach { (name, behind) ->
            assertAtLeast(1.1f, card, behind, "card container on the $name")
            assertNotNull("the dark card has an outline", dark.cardOutline)
            assertAtLeast(1.9f, dark.cardOutline ?: behind, behind, "card outline on the $name")
        }
        assertAtLeast(1.5f, dark.cardOutline ?: card, card, "card outline on the card")
    }

    @Test
    fun `the light card stays the plain white surface without an outline`() {
        assertEquals(LightColors.surface, LightColors.cardContainer)
        assertNull(LightColors.cardOutline)
        listOf(0.40f, 0.45f, 0.60f).forEach { alpha ->
            assertEquals(LightColors.onSurface.copy(alpha = alpha), LightColors.cardHintText(alpha))
            assertEquals(LightColors.onSurfaceVariant.copy(alpha = alpha), LightColors.nestedCardHintText(alpha))
        }
    }

    @Test
    fun `boxes inside the dark card stand out from the card`() {
        nested.forEach { (name, box) -> assertAtLeast(1.15f, box, card, "$name on the card") }
    }

    @Test
    fun `text on the dark card and on the boxes inside it reads at 4,5 to 1`() {
        val texts = mapOf(
            "text" to dark.onSurface, "secondary text" to dark.onSurfaceVariant, "primary text" to dark.primary, "forecast label" to dark.secondary,
        ) + PollenSeverity.entries.associate { "$it value" to it.textColor(dark) }
        (nested + ("card" to card)).forEach { (name, bg) ->
            texts.forEach { (text, colour) -> assertAtLeast(4.5f, colour, bg, "$text on the $name") }
        }
    }

    @Test
    fun `greyed text reads at 4,5 to 1 on the dark card and on the boxes inside it`() {
        listOf(0.40f, 0.45f, 0.55f, 0.60f).forEach { alpha ->
            assertReads(dark.cardHintText(alpha), card, "hint $alpha on the card")
        }
        val selectedHeader = dark.primary.copy(alpha = 0.12f).compositeOver(nested.getValue("comparison card"))
        listOf(0.60f, 0.70f).forEach { alpha ->
            (nested + ("selected comparison header" to selectedHeader) + ("card" to card)).forEach { (name, bg) ->
                assertReads(dark.nestedCardHintText(alpha), bg, "nested hint $alpha on the $name")
            }
        }
    }

    @Test
    fun `chart lines, level marks and the forecast legend clear 3 to 1 on the dark card and its legend`() {
        val lines = dark.indicatorSeriesColors.mapIndexed { i, c -> "series ${i + 1}" to c } +
            listOf("sum" to dark.sumSeriesColor, "day mark" to dark.symptomMark, "forecast legend" to dark.forecastLineLegend) +
            PollenSeverity.entries.map { "$it line" to it.color }
        mapOf("card" to card, "chart legend" to nested.getValue("chart legend")).forEach { (name, bg) ->
            lines.forEach { (line, colour) -> assertAtLeast(3f, colour.compositeOver(bg), bg, "$line on the $name") }
        }
    }

    private fun assertReads(text: Color, bg: Color, what: String) = assertAtLeast(4.5f, text.compositeOver(bg), bg, what)

    private fun assertAtLeast(min: Float, fg: Color, bg: Color, what: String) {
        val ratio = contrastRatio(fg, bg)
        assertTrue("$what: ${"%.2f".format(ratio)}:1 is below $min:1", ratio >= min)
    }
}
