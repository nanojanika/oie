package ee.nano.ui.analysis

import ee.nano.domain.model.MedicationPeriodDisplay
import org.junit.Assert.assertEquals
import org.junit.Test

class AnalysisRenderStateTest {

    @Test
    fun `toRenderState maps key fields correctly`() {
        val uiState = AnalysisDataUiState(
            measurements = emptyList(),
            selectedIndicatorIds = setOf(1, 2),
            startDate = "2026-06-01",
            endDate = "2026-06-02",
            viewMode = ee.nano.domain.enum.AnalysisViewMode.GRAPH,
            showSymptoms = true,
            showMedications = false,
            showSumSeries = true,
            symptomMarkedDates = setOf("2026-06-01"),
            symptomSeverityByDate = mapOf("2026-06-01" to 4),
            medicationPeriods = emptyList(),
            symptomIdsByDate = mapOf()
        )

        val render = uiState.toRenderState()

        assertEquals(uiState.startDate, render.startDate)
        assertEquals(uiState.endDate, render.endDate)
        assertEquals(uiState.selectedIndicatorIds, render.selectedIndicatorIds)
        assertEquals(uiState.showSymptoms, render.showSymptoms)
        assertEquals(uiState.showMedications, render.showMedications)
        assertEquals(uiState.showSumSeries, render.showSumSeries)
        assertEquals(uiState.symptomMarkedDates, render.symptomMarkedDates)
        assertEquals(uiState.symptomSeverityByDate, render.symptomSeverityByDate)
        assertEquals(uiState.medicationPeriods, render.medicationPeriods)
        assertEquals(uiState.symptomIdsByDate, render.symptomIdsByDate)
    }
}
