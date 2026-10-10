package ee.nano.ui.analysis

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.PreviewLightDark
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.UserProfile
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.OiePreviewTheme

private val sampleMeasurements = listOf("2026-05-02" to 12, "2026-05-03" to 48, "2026-05-04" to 21).flatMap { (date, birch) ->
    listOf(
        OieMeasurement(measured = "$date 00:00:00", value = birch.toString(), station = OieStation.DEFAULT.id, indicator = OieIndicator.BIRCH.id),
        OieMeasurement(measured = "$date 00:00:00", value = (birch / 4).toString(), station = OieStation.DEFAULT.id, indicator = OieIndicator.GRASS.id)
    )
}

@PreviewLightDark
@Composable
private fun AnalysisScreenPreview() {
    OiePreviewTheme {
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
