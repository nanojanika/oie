package ee.nano.ui.analysis

import ee.nano.domain.model.OieMeasurement
import org.junit.Assert.assertEquals
import org.junit.Test

class AnalysisRenderStateImmutabilityTest {

    @Test
    fun `toRenderState makes defensive copies of collections`() {
        val mutableMeasurements = mutableListOf(
            OieMeasurement(measured = "2026-06-01T08:00:00Z", value = "10", station = 1, indicator = 1)
        )
        val mutableSymptomIds = mutableListOf(42L)
        val uiState = AnalysisDataUiState(
            measurements = mutableMeasurements,
            selectedIndicatorIds = setOf(1),
            startDate = "2026-06-01",
            endDate = "2026-06-02",
            viewMode = ee.nano.domain.enum.AnalysisViewMode.GRAPH,
            showSymptoms = true,
            showMedications = true,
            showSumSeries = true,
            symptomMarkedDates = setOf("2026-06-01"),
            symptomSeverityByDate = mapOf("2026-06-01" to 3),
            medicationPeriods = emptyList(),
            symptomIdsByDate = mapOf("2026-06-01" to mutableSymptomIds)
        )

        val render = uiState.toRenderState()

        mutableMeasurements.clear()
        mutableSymptomIds.clear()

        assertEquals(1, render.measurements.size)
        assertEquals(1, render.symptomIdsByDate["2026-06-01"]?.size ?: 0)
    }
}
