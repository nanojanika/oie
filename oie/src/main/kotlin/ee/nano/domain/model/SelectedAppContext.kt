package ee.nano.domain.model

import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieStation

data class SelectedAppContext(
    val activePerson: PersonTarget = PersonTarget.Self,
    val station: OieStation = OieStation.DEFAULT,
    val dateRange: DateRange = DateRange(),
    val dateRangePreset: DateRangePreset = DateRangePreset.DAYS_30,
    val useCustomRange: Boolean = false,
    val monitoredSymptomIds: Set<Long> = emptySet(),
    val forecastDateRange: DateRange = DateRange(),
    val lastMeasuredDate: String? = null
)

fun SelectedAppContext.customRangeOrNull(): Pair<String, String>? {
    val start = dateRange.startIso
    val end = dateRange.endIso
    return if (useCustomRange && !start.isNullOrBlank() && !end.isNullOrBlank()) start to end else null
}
