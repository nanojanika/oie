package ee.nano.ui.forecast

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.model.OieForecastSpecies
import ee.nano.domain.model.UserProfile
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.OiePreviewTheme
import ee.nano.ui.theme.Spacing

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
        Column(Modifier.padding(Spacing.lg)) {
            ForecastDayValueCard(day = sampleForecastDay, isMarked = true, symptoms = listOf("🤧"))
        }
    }
}

private val sampleSnapshot = OieForecastSnapshot(
    locationId          = "tallinn",
    locationName        = "Tallinn",
    source              = "Open-Meteo/CAMS",
    runId               = null,
    modelRunAt          = "2026-05-04T08:00:00Z",
    validFrom           = null,
    validTo             = null,
    aggregationMethod   = null,
    thresholdVersion    = null,
    disclaimerEt        = null,
    disclaimerEn        = null,
    coverageStatus      = null,
    partial             = true,
    speciesDispositions = emptyMap(),
    missingSpecies      = listOf("ALDER"),
    failedSpecies       = emptyList(),
    failedLocations     = emptyList(),
    days                = listOf(sampleForecastDay)
)

@PreviewLightDark
@Composable
private fun ForecastScreenPreview() {
    OiePreviewTheme {
        ProvideAppWindow {
            ForecastScreen(
                state = ForecastScreenState(
                    forecast = OieForecastUiState.Content(
                        selectedLocation   = OieForecastLocation.TALLINN,
                        locations          = OieForecastLocation.entries,
                        snapshot           = sampleSnapshot,
                        selectableDays     = listOf(sampleForecastDay),
                        selectedDay        = sampleForecastDay,
                        partialSpeciesKeys = listOf("ALDER")
                    ),
                    activeTab = ActiveTab.HISTORY,
                    profile = UserProfile(nickname = "Mari")
                ),
                onEvent = {}
            )
        }
    }
}
