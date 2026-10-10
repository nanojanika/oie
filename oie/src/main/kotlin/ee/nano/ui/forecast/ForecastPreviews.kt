package ee.nano.ui.forecast

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSpecies
import ee.nano.ui.theme.OiePreviewTheme

private fun sampleSpecies(indicator: OieIndicator, value: Double?) = OieForecastSpecies(
    speciesKey    = indicator.name,
    labelEt       = indicator.displayNameEt,
    labelEn       = indicator.displayNameEn,
    value         = value,
    unit          = "grains/m3",
    trend         = null,
    quality       = null,
    isAvailable   = value != null,
    disposition   = null,
    visibility    = "visible",
    forecastLabel = null
)

private val sampleForecastDay = OieForecastDay(
    date      = "2026-05-04",
    validFrom = null,
    validTo   = null,
    species   = listOf(
        sampleSpecies(OieIndicator.BIRCH, 2.4),
        sampleSpecies(OieIndicator.GRASS, 0.6),
        sampleSpecies(OieIndicator.ALDER, null)
    )
)

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f)
@Composable
private fun ForecastDayValueCardPreview() {
    OiePreviewTheme {
        Column(Modifier.padding(16.dp)) {
            ForecastDayValueCard(day = sampleForecastDay, isMarked = true, symptoms = listOf("🤧"))
        }
    }
}
