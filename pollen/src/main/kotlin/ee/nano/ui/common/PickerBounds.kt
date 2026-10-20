package ee.nano.ui.common

import androidx.compose.material3.SelectableDates
import ee.nano.util.DateUtils
import java.time.DateTimeException
import java.time.LocalDate

data class PickerBounds(val earliestIso: String? = null, val latestIso: String? = null)

internal fun isSelectablePickerDay(utcMillis: Long, bounds: PickerBounds): Boolean {
    val day = DateUtils.utcMillisToIso(utcMillis)
    val earliest = bounds.earliestIso
    val latest = bounds.latestIso
    return (earliest == null || day >= earliest) && (latest == null || day <= latest)
}

internal fun isSelectablePickerYear(year: Int, bounds: PickerBounds): Boolean {
    val earliest = yearOf(bounds.earliestIso)
    val latest = yearOf(bounds.latestIso)
    return (earliest == null || year >= earliest) && (latest == null || year <= latest)
}

private fun yearOf(iso: String?): Int? =
    try {
        iso?.let { LocalDate.parse(it).year }
    } catch (_: DateTimeException) {
        null
    }

internal fun PickerBounds.openingDay(today: String): String = latestIso ?: today

internal class BoundedSelectableDates(private val bounds: PickerBounds) : SelectableDates {
    override fun isSelectableDate(utcTimeMillis: Long): Boolean = isSelectablePickerDay(utcTimeMillis, bounds)
    override fun isSelectableYear(year: Int): Boolean = isSelectablePickerYear(year, bounds)
}
