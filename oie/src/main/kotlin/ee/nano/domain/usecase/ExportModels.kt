package ee.nano.domain.usecase

import ee.nano.domain.model.DateRange
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.OieMeasurement

data class ExportInput(
    val measurements: List<OieMeasurement>,
    val selectedIndicatorIds: Set<Int>,
    val symptomMarkedDates: Set<String>,
    val symptomSeverityByDate: Map<String, Int>,
    val medicationPeriods: List<MedicationPeriodDisplay>,
    val enesetunneMarkedDates: Set<String> = emptySet(),
    val allergensByDate: Map<String, List<String>> = emptyMap(),
    val symptomsByDate: Map<String, List<String>> = emptyMap(),
    val enesetunneHeaderOverride: String? = null,
    val dateRange: DateRange = DateRange(),
    val stationName: String = "",
    val people: List<PersonExportBlock> = emptyList(),
    val defaultPersonName: String = "Person"
)

data class ExportPreview(
    val fileName: String,
    val people: List<String>,
    val dateRangeLabel: String,
    val dataGroups: List<String>
)
