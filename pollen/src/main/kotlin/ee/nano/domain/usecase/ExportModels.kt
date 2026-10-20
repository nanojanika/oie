package ee.nano.domain.usecase

import ee.nano.domain.model.DateRange
import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.PollenMeasurement

data class ExportInput(
    val measurements: List<PollenMeasurement>,
    val selectedIndicatorIds: Set<Int>,
    val dateRange: DateRange = DateRange(),
    val stationName: String = "",
    val people: List<PersonExportBlock> = emptyList(),
    val defaultPersonName: String = "Person"
)
