package ee.nano.ui.analysis

import androidx.compose.ui.graphics.Color
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.PollenMeasurement
import ee.nano.ui.theme.DarkColors
import ee.nano.ui.theme.LightColors
import ee.nano.ui.theme.indicatorSeriesColor
import ee.nano.ui.theme.indicatorSeriesColors
import ee.nano.ui.theme.sumSeriesColor
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class ChartSeriesColourTest {

    private val schemes = mapOf("light" to LightColors, "dark" to DarkColors)

    private fun state(vararg selected: PollenIndicator) = AnalysisDataUiState(
        startDate = "2026-06-01",
        endDate = "2026-06-02",
        measurements = PollenIndicator.entries.flatMap { indicator ->
            listOf("2026-06-01", "2026-06-02").map { day ->
                PollenMeasurement(measured = "${day}T00:00:00", value = "5", station = 1, indicator = indicator.id)
            }
        },
        selectedIndicatorIds = selected.map { it.id }.toSet(),
    )

    @Test
    fun `toggling a lower-id species keeps birch in slot 3 and grasses in slot 4 in both schemes`() {
        schemes.forEach { (name, scheme) ->
            val selections = listOf(
                state(PollenIndicator.BIRCH, PollenIndicator.GRASS),
                state(PollenIndicator.ALTERNARIA, PollenIndicator.BIRCH, PollenIndicator.GRASS),
                state(PollenIndicator.BIRCH, PollenIndicator.GRASS),
            )
            selections.forEach { uiState ->
                val colours = buildChartSeries(uiState, AppLanguage.ET, scheme::indicatorSeriesColor, scheme.sumSeriesColor)
                    .filter { it.indicator != null }
                    .associate { it.indicator to it.color }
                assertEquals("$name birch", scheme.indicatorSeriesColors[2], colours[PollenIndicator.BIRCH])
                assertEquals("$name grasses", scheme.indicatorSeriesColors[3], colours[PollenIndicator.GRASS])
                colours[PollenIndicator.ALTERNARIA]?.let { assertEquals("$name alternaria", scheme.indicatorSeriesColors[0], it) }
            }
        }
    }

    @Test
    fun `a lone species keeps its own colour, not the first slot`() {
        val series = buildChartSeries(state(PollenIndicator.MUGWORT), AppLanguage.EN, LightColors::indicatorSeriesColor, Color.Gray)
        assertEquals(listOf(LightColors.indicatorSeriesColors[5]), series.map { it.color })
    }
}
