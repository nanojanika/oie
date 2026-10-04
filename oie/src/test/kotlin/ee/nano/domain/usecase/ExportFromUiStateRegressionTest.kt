package ee.nano.domain.usecase

import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.util.AppLanguage
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation
import ee.nano.ui.analysis.AnalysisDataUiState
import org.junit.Assert.assertEquals
import org.junit.Test

class ExportFromUiStateRegressionTest {

    @Test
    fun `export output identical when built from the UI state or from its literal inputs`() {
        val measurements = listOf(
            OieMeasurement(measured = "2026-06-21T08:00:00Z", value = "12", station = 23, indicator = OieIndicator.ALTERNARIA.id)
        )
        val medicationPeriods = listOf(
            MedicationPeriodDisplay(
                medicationName = "Cetirizine",
                category = ee.nano.domain.enum.MedicationCategory.ANTIHISTAMINE,
                startDate = "2026-06-20",
                endDate = null,
                status = ee.nano.domain.enum.MedicationStatus.ACTIVE,
                isCustom = false
            )
        )

        val uiState = AnalysisDataUiState(
            measurements = measurements,
            selectedIndicatorIds = setOf(OieIndicator.ALTERNARIA.id, OieIndicator.GOOSEFOOT.id),
            startDate = "2026-06-21",
            endDate = "2026-06-21",
            viewMode = ee.nano.domain.enum.AnalysisViewMode.GRAPH,
            showSymptoms = true,
            showMedications = true,
            showSumSeries = true,
            symptomMarkedDates = setOf("2026-06-21"),
            symptomSeverityByDate = mapOf("2026-06-21" to 7),
            medicationPeriods = medicationPeriods,
            symptomIdsByDate = mapOf()
        )

        val person = PersonExportBlock(displayName = "Mari")

        val inputFromUi = ExportInput(
            measurements = uiState.measurements,
            selectedIndicatorIds = uiState.selectedIndicatorIds,
            stationName = uiState.selectedStation.name(AppLanguage.EN),
            people = listOf(person),
            dateRange = DateRange.of(uiState.startDate, uiState.endDate)
        )

        val inputFromLiterals = ExportInput(
            measurements = measurements,
            selectedIndicatorIds = setOf(OieIndicator.ALTERNARIA.id, OieIndicator.GOOSEFOOT.id),
            stationName = OieStation.DEFAULT.name(AppLanguage.EN),
            people = listOf(person),
            dateRange = DateRange.of("2026-06-21", "2026-06-21")
        )

        val csv1 = ExportCsvUseCase().invoke(inputFromUi, lang = AppLanguage.EN)
        val csv2 = ExportCsvUseCase().invoke(inputFromLiterals, lang = AppLanguage.EN)

        assertEquals(csv1, csv2)
    }
}
