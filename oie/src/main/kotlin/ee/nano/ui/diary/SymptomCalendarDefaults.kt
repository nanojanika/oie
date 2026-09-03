package ee.nano.ui.diary

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object SymptomCalendarDefaults {
    const val NOTE_MAX_LENGTH = 120
    const val NOTE_MAX_LINES = 3
    val LOADING_BOX_HEIGHT = 300.dp

    const val RATIO_TABLET_LANDSCAPE = 1.4f
    const val RATIO_TABLET_PORTRAIT = 1.0f
    const val RATIO_PHONE_LANDSCAPE = 1.8f
    const val RATIO_PHONE_PORTRAIT = 0.85f

    val X_MARK_SIZE_LANDSCAPE = 11.sp
    val X_MARK_SIZE_PORTRAIT = 14.sp
    val X_MARK_SIZE_LEGEND = 16.dp
    val OIE_DOT_SIZE = 5.dp
    val LEGEND_ICON_SIZE = 24.dp
    val OIE_LEGEND_DOT_SIZE = 8.dp
    val MED_STRIP_WIDTH = 3.dp
    val MED_STRIP_HEIGHT = 16.dp

    val CELL_PADDING_LANDSCAPE = 1.dp
    val CELL_PADDING_PORTRAIT = 2.dp
    val TODAY_BORDER_WIDTH = 1.5.dp
    val SCREEN_PADDING = 16.dp
    val SCREEN_PADDING_LANDSCAPE = 8.dp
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
