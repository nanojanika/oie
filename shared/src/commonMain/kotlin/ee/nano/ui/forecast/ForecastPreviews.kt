package ee.nano.ui.forecast

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.PollenForecastLocation
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenIndicator.ALDER
import ee.nano.domain.enum.PollenIndicator.BIRCH
import ee.nano.domain.enum.PollenIndicator.GRASS
import ee.nano.domain.model.PollenForecastDay
import ee.nano.domain.model.PollenForecastSnapshot
import ee.nano.domain.model.PollenForecastSpecies
import ee.nano.domain.model.UserProfile
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.ui.theme.Spacing

private fun sampleSpecies(indicator: PollenIndicator, value: Double?) = PollenForecastSpecies(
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

private val sampleForecastDay = PollenForecastDay(
    date      = "2026-05-04",
    validFrom = null,
    validTo   = null,
    species   = listOf(
        sampleSpecies(BIRCH, 2.4),
        sampleSpecies(GRASS, 0.6),
        sampleSpecies(ALDER, null)
    )
)

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f)
@Composable
private fun ForecastDayValueCardPreview() {
    PollenPreviewTheme {
        Column(Modifier.padding(Spacing.lg)) {
            ForecastDayValueCard(day = sampleForecastDay, isMarked = true, symptoms = listOf("🤧"))
        }
    }
}

private val sampleSnapshot = PollenForecastSnapshot(
    locationId          = "tallinn",
    locationName        = "Tallinn",
    source              = "Open-Meteo/CAMS",
    runId               = null,
    modelRunAt          = "2026-05-04T08:00:00Z",
    validFrom           = null,
    validTo             = null,
    aggregationMethod   = null,
    thresholdVersion    = null,
    coverageStatus      = null,
    partial             = true,
    speciesDispositions = emptyMap(),
    missingSpecies      = listOf("ALDER"),
    failedSpecies       = emptyList(),
    failedLocations     = emptyList(),
    days                = listOf(sampleForecastDay)
)

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f)
@PreviewScreenSizes
@Composable
private fun ForecastScreenPreview() {
    PollenPreviewTheme {
        ProvideAppWindow {
            ForecastScreen(
                state = ForecastScreenState(
                    forecast = PollenForecastUiState.Content(
                        selectedLocation   = PollenForecastLocation.TALLINN,
                        locations          = PollenForecastLocation.entries,
                        snapshot           = sampleSnapshot,
                        selectableDays     = listOf(sampleForecastDay),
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
