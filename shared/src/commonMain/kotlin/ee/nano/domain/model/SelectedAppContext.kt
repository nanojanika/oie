package ee.nano.domain.model

import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.PollenStation

data class SelectedAppContext(
    val activePerson: PersonTarget = PersonTarget.Self,
    val station: PollenStation = PollenStation.DEFAULT,
    val dateRange: DateRange = DateRange(),
    val dateRangePreset: DateRangePreset = DateRangePreset.DAYS_30,
    val useCustomRange: Boolean = false,
    val monitoredSymptomIds: Set<Long> = emptySet(),
    val chosenCourses: Map<PersonTarget, Set<Long>> = emptyMap(),
    val lastMeasuredDate: String? = null
)

fun SelectedAppContext.customRangeOrNull(): Pair<String, String>? {
    val start = dateRange.startIso
    val end = dateRange.endIso
    return if (useCustomRange && !start.isNullOrBlank() && !end.isNullOrBlank()) start to end else null
}
