package ee.nano.ui.diary

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.domain.enum.OieSeverity
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.common.calendarDayDescription
import ee.nano.ui.common.MonthNavigationHeader
import ee.nano.ui.common.rememberIsActualTablet
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.ui.theme.MedicationBlue
import ee.nano.ui.theme.MedicationStripAlpha
import ee.nano.ui.theme.SeverityHigh
import ee.nano.ui.theme.SymptomMarkColor
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

@Composable
fun SymptomCalendarGrid(
    state:           CalendarUiState.Ready,
    markedDates:     Set<String>,
    onPrev:          () -> Unit,
    onNext:          () -> Unit,
    onDayTap:        (String) -> Unit,
    onDayLongPress:  (String) -> Unit,
    dayFocusRequester: (String) -> FocusRequester? = { null },
    onMonthSelected: ((year: Int, month: Int) -> Unit)? = null,
    markedLabel:     String? = null,
    isReadOnly:      Boolean = false
) {
    val lang = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MonthNavigationHeader(
            year            = state.year,
            month           = state.month,
            monthLabel      = DateUtils.formatMonthLabel(state.year, state.month, lang),
            onPrev          = onPrev,
            onNext          = onNext,
            onMonthSelected = onMonthSelected ?: { _, _ -> }
        )
        val weekdays = AppStrings.weekdays(lang)
        Row(modifier = Modifier.fillMaxWidth()) {
            weekdays.forEach { d ->
                Text(
                    text      = d,
                    style     = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    color     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    modifier  = Modifier.weight(1f)
                )
            }
        }
        val rows = state.days.chunked(7)
        rows.forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    SymptomDayCell(
                        day      = day,
                        isMarked = day.dateStr in markedDates,
                        markedLabel = markedLabel,
                        isReadOnly = isReadOnly,
                        modifier = Modifier.weight(1f),
                        focusRequester = dayFocusRequester(day.dateStr),
                        onClick  = { if (!day.isPadding) onDayTap(day.dateStr) },
                        onLongClick = { if (!day.isPadding) onDayLongPress(day.dateStr) }
                    )
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SymptomDayCell(
    day:         CalendarDay,
    isMarked:    Boolean,
    modifier:    Modifier = Modifier,
    markedLabel: String? = null,
    isReadOnly:  Boolean = false,
    focusRequester: FocusRequester? = null,
    onClick:     () -> Unit,
    onLongClick: () -> Unit
) {
    val isLandscape    = rememberIsLandscape()
    val isActualTablet = rememberIsActualTablet()
    val cellRatio      = when {
        isActualTablet && isLandscape -> SymptomCalendarDefaults.RATIO_TABLET_LANDSCAPE
        isActualTablet                -> SymptomCalendarDefaults.RATIO_TABLET_PORTRAIT
        isLandscape                   -> SymptomCalendarDefaults.RATIO_PHONE_LANDSCAPE
        else                          -> SymptomCalendarDefaults.RATIO_PHONE_PORTRAIT
    }
    val lang = LocalAppLanguage.current
    val description = if (day.isPadding) null else calendarDayDescription(
        day = day, lang = lang, isMarked = isMarked, markedLabel = markedLabel
    )
    val backgroundColor = if (isMarked) {
        SymptomMarkColor.copy(alpha = SymptomCalendarDefaults.ALPHA_MARK_BACKGROUND)
    } else {
        Color.Transparent
    }

    Box(
        modifier = modifier
            .aspectRatio(cellRatio)
            .padding(if (isLandscape) SymptomCalendarDefaults.CELL_PADDING_LANDSCAPE else SymptomCalendarDefaults.CELL_PADDING_PORTRAIT)
            .clip(RoundedCornerShape(8.dp))
            .background(backgroundColor)
            .testTag("symptom-day-${day.dateStr}")
            .then(
                if (day.isToday) Modifier.border(
                    SymptomCalendarDefaults.TODAY_BORDER_WIDTH, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)
                ) else Modifier
            )
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
            .focusable(enabled = !day.isPadding)
            .then(
                if (day.isPadding || isReadOnly) Modifier
                else Modifier.combinedClickable(
                    onClickLabel     = symptomDayClickLabel(isMarked, isReadOnly, lang),
                    onLongClickLabel = AppStrings.get("calendar.day.note_action", lang),
                    onClick          = onClick,
                    onLongClick      = onLongClick
                )
            )
            .then(description?.let { d -> Modifier.semantics { contentDescription = d } } ?: Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (!day.isPadding && day.activeMedications.isNotEmpty()) {
            MedicationLeftStrip(
                medications = day.activeMedications,
                modifier = Modifier.testTag("symptom-medication-strip-${day.dateStr}")
            )
        }
        if (!day.isPadding) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (isMarked) {
                    val xMarkSize = with(LocalDensity.current) {
                        (if (isLandscape) SymptomCalendarDefaults.MARKED_DAY_SIZE_LANDSCAPE
                         else SymptomCalendarDefaults.MARKED_DAY_SIZE_PORTRAIT).toSp()
                    }
                    Text(
                        text     = MARKED_DAY_ICON,
                        color    = SymptomMarkColor,
                        fontSize = xMarkSize,
                        lineHeight = xMarkSize,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Text(
                        text      = day.dayNum.toString(),
                        style     = MaterialTheme.typography.bodySmall,
                        fontSize  = if (isLandscape) 10.sp else MaterialTheme.typography.bodySmall.fontSize,
                        fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                        color     = if (day.isToday) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface
                    )
                }
                if (day.oieMaxSeverity != OieSeverity.NONE) {
                    Box(
                        modifier = Modifier
                            .size(SymptomCalendarDefaults.OIE_DOT_SIZE)
                            .clip(CircleShape)
                            .background(day.oieMaxSeverity.color)
                    )
                }
            }
        }
    }
}

internal fun symptomDayClickLabel(isMarked: Boolean, isReadOnly: Boolean, lang: AppLanguage): String? = when {
    isReadOnly -> null
    isMarked   -> AppStrings.get("calendar.day.unmark_action", lang)
    else       -> AppStrings.get("calendar.day.mark_action", lang)
}

@Composable
fun SymptomCalendarLegend(monitoredSymptomLabel: String?) {
    val lang = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_COMPACT)) {
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_WIDE)
        ) {
            Row(
                modifier              = Modifier.weight(1f),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_COMPACT)
            ) {
                Text(
                    text     = MARKED_DAY_ICON,
                    color    = SymptomMarkColor,
                    fontSize = SymptomCalendarDefaults.MARKED_DAY_SIZE_LEGEND.value.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text     = monitoredSymptomLabel ?: AppStrings.get("calendar.legend.symptom", lang),
                    style    = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_HINT),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).testTag("symptom-legend-label")
                )
            }
            Row(
                modifier              = Modifier.testTag("symptom-oie-legend"),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_COMPACT)
            ) {
                Box(
                    modifier = Modifier
                        .size(SymptomCalendarDefaults.OIE_LEGEND_DOT_SIZE)
                        .clip(CircleShape)
                        .background(SeverityHigh)
                )
                Text(
                    text     = AppStrings.get("calendar.legend.oie", lang),
                    style    = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_HINT)
                )
            }
        }
        Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_COMPACT)
        ) {
            Box(
                modifier = Modifier
                    .size(width = SymptomCalendarDefaults.MED_STRIP_WIDTH, height = SymptomCalendarDefaults.MED_STRIP_HEIGHT)
                    .background(MedicationBlue.copy(alpha = MedicationStripAlpha))
            )
            Text(
                text     = AppStrings.get("calendar.legend.medication", lang),
                style    = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                color    = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_HINT)
            )
        }
    }
}
