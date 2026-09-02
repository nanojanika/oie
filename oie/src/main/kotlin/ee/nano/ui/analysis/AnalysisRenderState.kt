package ee.nano.ui.analysis

import ee.nano.domain.model.MedicationPeriodDisplay

data class AnalysisRenderState(
    val measurements: List<ee.nano.domain.model.OieMeasurement>,
    val selectedIndicatorIds: Set<Int>,
    val startDate: String,
    val endDate: String,
    val viewMode: ee.nano.domain.enum.AnalysisViewMode,
    val showSymptoms: Boolean,
    val showMedications: Boolean,
    val showSumSeries: Boolean,
    val symptomMarkedDates: Set<String>,
    val symptomSeverityByDate: Map<String, Int>,
    val medicationPeriods: List<MedicationPeriodDisplay>,
    val symptomIdsByDate: Map<String, List<Long>>,
    val selectedStation: ee.nano.domain.enum.OieStation
)

fun AnalysisDataUiState.toRenderState(): AnalysisRenderState = AnalysisRenderState(
    measurements = this.measurements.toList(),
    selectedIndicatorIds = this.selectedIndicatorIds.toSet(),
    startDate = this.startDate,
    endDate = this.endDate,
    viewMode = this.viewMode,
    showSymptoms = this.showSymptoms,
    showMedications = this.showMedications,
    showSumSeries = this.showSumSeries,
    symptomMarkedDates = this.symptomMarkedDates.toSet(),
    symptomSeverityByDate = this.symptomSeverityByDate.toMap(),
    medicationPeriods = this.medicationPeriods.toList(),
    symptomIdsByDate = this.symptomIdsByDate.mapValues { (_, v) -> v.toList() },
    selectedStation = this.selectedStation
)
