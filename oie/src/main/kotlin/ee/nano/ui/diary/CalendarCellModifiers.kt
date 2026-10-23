package ee.nano.ui.diary

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ee.nano.ui.common.MIN_TOUCH_TARGET
import ee.nano.ui.theme.Spacing
import kotlin.math.max
import kotlin.math.roundToInt

internal val CALENDAR_MIN_MONTH_WIDTH: Dp = MIN_TOUCH_TARGET * DAYS_PER_WEEK

internal const val DAYS_PER_WEEK = 7

@Immutable
internal data class CalendarFit(val sidePadding: Dp, val weekView: Boolean)

internal fun calendarFit(width: Dp, regularPadding: Dp): CalendarFit = when {
    width - regularPadding * 2 >= CALENDAR_MIN_MONTH_WIDTH -> CalendarFit(regularPadding, weekView = false)
    width - SymptomCalendarDefaults.SCREEN_PADDING_COMPACT_HEIGHT * 2 >= CALENDAR_MIN_MONTH_WIDTH ->
        CalendarFit(SymptomCalendarDefaults.SCREEN_PADDING_COMPACT_HEIGHT, weekView = false)
    width >= CALENDAR_MIN_MONTH_WIDTH -> CalendarFit(0.dp, weekView = false)
    else -> CalendarFit(regularPadding, weekView = true)
}

internal val CALENDAR_ROW_GAP: Dp = Spacing.xs

internal fun Modifier.calendarDaySlot(ratio: Float, weekRow: Boolean): Modifier =
    if (weekRow) fillMaxWidth().heightIn(min = MIN_TOUCH_TARGET)
    else layout { measurable, constraints ->
        val min = MIN_TOUCH_TARGET.roundToPx()
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else max(constraints.minWidth, min)
        val height = max((width / ratio).roundToInt() + CALENDAR_ROW_GAP.roundToPx(), min)
            .coerceIn(constraints.minHeight, if (constraints.hasBoundedHeight) constraints.maxHeight else Constraints.Infinity)
        val placeable = measurable.measure(Constraints.fixed(width, height))
        layout(width, height) { placeable.place(0, 0) }
    }

internal fun Modifier.calendarDayInset(compactHeight: Boolean): Modifier =
    padding(horizontal = calendarCellPadding(compactHeight), vertical = calendarCellInsetVertical(compactHeight))

internal fun calendarCellPadding(compactHeight: Boolean): Dp =
    if (compactHeight) SymptomCalendarDefaults.CELL_PADDING_COMPACT_HEIGHT else SymptomCalendarDefaults.CELL_PADDING_REGULAR

internal fun calendarCellInsetVertical(compactHeight: Boolean): Dp = calendarCellPadding(compactHeight) + CALENDAR_ROW_GAP / 2
