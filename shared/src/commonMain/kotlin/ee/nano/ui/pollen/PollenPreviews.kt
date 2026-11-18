package ee.nano.ui.pollen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.enum.PollenTrend
import ee.nano.domain.model.PollenDataPoint
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.PollenStats
import ee.nano.domain.model.UserProfile
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.ui.theme.Spacing

internal val samplePollenMeasurement = PollenMeasurement(
    measured  = "2026-05-04 00:00:00",
    value     = "420",
    station   = 23,
    indicator = PollenIndicator.BIRCH.id
)

internal val samplePollenStats = PollenStats(
    indicatorId   = PollenIndicator.BIRCH.id,
    maxValue      = 420f,
    avgValue      = 180f,
    peakDate      = "2026-05-04",
    totalReadings = 7,
    trend         = PollenTrend.UP,
    dataPoints    = listOf(
        PollenDataPoint("2026-04-28", 20f),
        PollenDataPoint("2026-04-29", 45f),
        PollenDataPoint("2026-04-30", 90f),
        PollenDataPoint("2026-05-01", 150f),
        PollenDataPoint("2026-05-02", 210f),
        PollenDataPoint("2026-05-03", 330f),
        PollenDataPoint("2026-05-04", 420f)
    )
)

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f)
@Composable
private fun PollenCardPreview() {
    PollenPreviewTheme {
        Column(Modifier.padding(Spacing.lg)) {
            PollenCard(measurement = samplePollenMeasurement, stats = samplePollenStats)
        }
    }
}

@PreviewLightDark
@Composable
private fun SeverityBadgePreview() {
    PollenPreviewTheme {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            PollenSeverity.entries.forEach { SeverityBadge(it) }
        }
    }
}

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f)
@PreviewScreenSizes
@Composable
private fun PollenScreenPreview() {
    PollenPreviewTheme {
        ProvideAppWindow {
            PollenScreen(
                state = PollenScreenState(
                    pollen = PollenUiState.Success(
                        measurements       = listOf(samplePollenMeasurement),
                        stats              = mapOf(PollenIndicator.BIRCH.id to samplePollenStats),
                        sortedIndicatorIds = listOf(PollenIndicator.BIRCH.id),
                        station            = PollenStation.TALLINN,
                        lastMeasuredDate   = "2026-05-04"
                    ),
                    profile = UserProfile(nickname = "Mari")
                ),
                onEvent = {}
            )
        }
    }
}
