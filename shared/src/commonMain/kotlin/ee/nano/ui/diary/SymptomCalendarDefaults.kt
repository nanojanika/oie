package ee.nano.ui.diary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.dp
import ee.nano.ui.common.AppWindow
import ee.nano.ui.common.isCompactHeight
import ee.nano.ui.common.isLargeWindow
import ee.nano.ui.common.isWiderThanTall
import ee.nano.ui.common.rememberAppWindow

internal object SymptomCalendarDefaults {
    const val NOTE_MAX_LENGTH = 120
    const val NOTE_MAX_LINES = 3
    val LOADING_BOX_HEIGHT = 300.dp

    const val RATIO_WIDE = 1.4f
    const val RATIO_LARGE_TALL = 1.0f
    const val RATIO_COMPACT_HEIGHT = 1.8f
    const val RATIO_REGULAR = 0.85f

    val MARKED_DAY_SIZE_COMPACT_HEIGHT = 12.dp
    val MARKED_DAY_SIZE_REGULAR = 16.dp
    val MARKED_DAY_GAP = 2.dp
    val NOTE_ONLY_RING_WIDTH = 1.5.dp
    val NOTE_ONLY_RING_PADDING = 3.dp
    val LEGEND_DOT_SIZE = 10.dp
    val INFO_ICON_SIZE = 16.dp
    val POLLEN_DOT_SIZE = 5.dp
    val LEGEND_ICON_SIZE = 24.dp
    val MED_STRIP_WIDTH = 3.dp
    val MED_STRIP_HEIGHT = 16.dp

    val CELL_PADDING_COMPACT_HEIGHT = 1.dp
    val CELL_PADDING_REGULAR = 2.dp
    val TODAY_BORDER_WIDTH = 1.5.dp
    val FOCUS_OUTLINE_WIDTH = 2.dp
    val SCREEN_PADDING = 16.dp
    val SCREEN_PADDING_COMPACT_HEIGHT = 8.dp
    val SPACING_COMPACT = 4.dp
    val SPACING_NORMAL = 8.dp
    val SPACING_WIDE = 16.dp

    const val ALPHA_MUTED = 0.45f
    const val ALPHA_SECONDARY = 0.55f
    const val ALPHA_HINT = 0.60f
    const val ALPHA_INFO = 0.70f
    const val ALPHA_BACKGROUND = 0.08f
    const val ALPHA_MARK_BACKGROUND = 0.15f
}

internal fun calendarCellRatio(window: AppWindow): Float = when {
    window.sizeClass.isCompactHeight -> SymptomCalendarDefaults.RATIO_COMPACT_HEIGHT
    window.isWiderThanTall           -> SymptomCalendarDefaults.RATIO_WIDE
    window.sizeClass.isLargeWindow   -> SymptomCalendarDefaults.RATIO_LARGE_TALL
    else                             -> SymptomCalendarDefaults.RATIO_REGULAR
}

@Immutable
internal data class CalendarCellLayout(val compactHeight: Boolean, val ratio: Float)

@Composable
internal fun rememberCalendarCellLayout(): CalendarCellLayout =
    rememberAppWindow().let { CalendarCellLayout(compactHeight = it.sizeClass.isCompactHeight, ratio = calendarCellRatio(it)) }
