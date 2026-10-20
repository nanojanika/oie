package ee.nano.ui.pollen

import ee.nano.domain.model.DateRange
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.customRangeOrNull
import ee.nano.util.AppLog
import ee.nano.util.DateUtils
import java.time.DateTimeException
import java.time.LocalDate

private const val TAG = "PollenShownPeriod"

internal fun pollenShownRange(context: SelectedAppContext, today: String, loadedPresetEnd: String? = null): DateRange {
    context.customRangeOrNull()?.let { custom ->
        val (start, end) = notAfter(custom, today)
        return DateRange.of(start, end)
    }
    val end = minOf(readableDay(context.lastMeasuredDate) ?: readableDay(loadedPresetEnd) ?: today, today)
    return DateRange.of(DateUtils.addDays(end, -(context.dateRangePreset.days - 1)), end)
}

internal fun notAfter(range: Pair<String, String>, today: String): Pair<String, String> =
    minOf(range.first, today) to minOf(range.second, today)

private fun readableDay(value: String?): String? {
    if (value == null) return null
    val day = DateUtils.dayKey(value)
    return try {
        LocalDate.parse(day).toString()
    } catch (e: DateTimeException) {
        AppLog.w(TAG, "Unreadable last measured day '$value'; the period ends today", e)
        null
    }
}
