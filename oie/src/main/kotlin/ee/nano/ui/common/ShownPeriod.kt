package ee.nano.ui.common

import ee.nano.domain.model.DateRange
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.customRangeOrNull

data class ShownPeriod(val range: DateRange, val today: String)

internal enum class PeriodEnd { START, END }

internal fun pickerBounds(end: PeriodEnd, shown: ShownPeriod?): PickerBounds = when {
    shown == null -> PickerBounds()
    end == PeriodEnd.START -> PickerBounds(latestIso = shown.range.endIso?.let { minOf(it, shown.today) } ?: shown.today)
    else -> PickerBounds(earliestIso = shown.range.startIso, latestIso = shown.today)
}

internal fun periodAfterEdit(
    end: PeriodEnd,
    picked: String,
    context: SelectedAppContext,
    seed: DateRange,
    shown: ShownPeriod?
): Pair<String, String> {
    val stored = if (shown != null) context.customRangeOrNull() else null
    return when (end) {
        PeriodEnd.START -> picked to (stored?.second?.takeIf { it >= picked } ?: seed.endIso.orEmpty())
        PeriodEnd.END -> (stored?.first?.takeIf { it <= picked } ?: seed.startIso.orEmpty()) to picked
    }
}
