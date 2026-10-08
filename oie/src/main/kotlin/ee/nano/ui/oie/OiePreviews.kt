package ee.nano.ui.oie

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.enum.OieTrend
import ee.nano.domain.model.OieDataPoint
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.OieStats
import ee.nano.domain.model.UserProfile
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.OiePreviewTheme
import ee.nano.ui.theme.Spacing

internal val sampleOieMeasurement = OieMeasurement(
    measured  = "2026-05-04 00:00:00",
    value     = "420",
    station   = 23,
    indicator = OieIndicator.BIRCH.id
)

internal val sampleOieStats = OieStats(
    indicatorId   = OieIndicator.BIRCH.id,
    maxValue      = 420f,
    avgValue      = 180f,
    peakDate      = "2026-05-04",
    totalReadings = 7,
    trend         = OieTrend.UP,
    dataPoints    = listOf(
        OieDataPoint("2026-04-28", 20f),
        OieDataPoint("2026-04-29", 45f),
        OieDataPoint("2026-04-30", 90f),
        OieDataPoint("2026-05-01", 150f),
        OieDataPoint("2026-05-02", 210f),
        OieDataPoint("2026-05-03", 330f),
        OieDataPoint("2026-05-04", 420f)
    )
)

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f)
@Composable
private fun OieCardPreview() {
    OiePreviewTheme {
        Column(Modifier.padding(Spacing.lg)) {
            OieCard(measurement = sampleOieMeasurement, stats = sampleOieStats)
        }
    }
}

@PreviewLightDark
@Composable
private fun SeverityBadgePreview() {
    OiePreviewTheme {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            OieSeverity.entries.forEach { SeverityBadge(it) }
        }
    }
}

@PreviewLightDark
@Composable
private fun OieScreenPreview() {
    OiePreviewTheme {
        ProvideAppWindow {
            OieScreen(
                state = OieScreenState(
                    oie = OieUiState.Success(
                        measurements       = listOf(sampleOieMeasurement),
                        stats              = mapOf(OieIndicator.BIRCH.id to sampleOieStats),
                        sortedIndicatorIds = listOf(OieIndicator.BIRCH.id),
                        station            = OieStation.TALLINN,
                        lastMeasuredDate   = "2026-05-04"
                    ),
                    profile = UserProfile(nickname = "Mari")
                ),
                onEvent = {}
            )
        }
    }
}
