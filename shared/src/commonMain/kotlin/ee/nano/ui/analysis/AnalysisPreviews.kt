package ee.nano.ui.analysis

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import ee.nano.domain.enum.PollenIndicator.BIRCH
import ee.nano.domain.enum.PollenIndicator.GRASS
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.UserProfile
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.PollenPreviewTheme

private val sampleMeasurements = listOf("2026-05-02" to 12, "2026-05-03" to 48, "2026-05-04" to 21).flatMap { (date, birch) ->
    listOf(
        PollenMeasurement(measured = "$date 00:00:00", value = birch.toString(), station = PollenStation.DEFAULT.id, indicator = BIRCH.id),
        PollenMeasurement(measured = "$date 00:00:00", value = (birch / 4).toString(), station = PollenStation.DEFAULT.id, indicator = GRASS.id)
    )
}

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f)
@PreviewScreenSizes
@Composable
private fun AnalysisScreenPreview() {
    PollenPreviewTheme {
        ProvideAppWindow {
            AnalysisScreen(
                state = AnalysisScreenState(
                    data = AnalysisDataUiState(
                        measurements = sampleMeasurements,
                        startDate = "2026-05-02",
                        endDate = "2026-05-04",
                        symptomMarkedDates = setOf("2026-05-03")
                    ),
                    profile = UserProfile(nickname = "Mari"),
                    selectedTab = 1
                ),
                onEvent = {}
            )
        }
    }
}
