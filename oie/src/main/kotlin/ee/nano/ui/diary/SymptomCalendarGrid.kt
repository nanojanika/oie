package ee.nano.ui.diary

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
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
import ee.nano.ui.theme.MedicationBlue
import ee.nano.ui.theme.MedicationStripAlpha
import ee.nano.ui.theme.SymptomMarkColor
import ee.nano.ui.theme.color
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.labelExtraSmall
import ee.nano.ui.theme.bodyExtraSmall
import ee.nano.ui.theme.Spacing
import ee.nano.ui.theme.EmojiSize

@Composable
fun SymptomCalendarGrid(
    state:           CalendarUiState.Ready,
    markedDates:     Set<String>,
    onPrev:          () -> Unit,
    onNext:          () -> Unit,
    onDayTap:        (String) -> Unit,
    onDayLongPress:  (String) -> Unit,
    modifier:        Modifier = Modifier,
    dayFocusRequester: (String) -> FocusRequester? = { null },
    onMonthSelected: ((year: Int, month: Int) -> Unit)? = null,
    markedLabel:     String? = null,
    isReadOnly:      Boolean = false
) {
    val lang = LocalAppLanguage.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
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
    val cellLayout     = rememberCalendarCellLayout()
    val compactHeight  = cellLayout.compactHeight
    val cellRatio      = cellLayout.ratio
    val lang = LocalAppLanguage.current
    val description = if (day.isPadding) null else remember(day, lang, isMarked, markedLabel) {
        lazy(LazyThreadSafetyMode.NONE) { calendarDayDescription(day = day, lang = lang, isMarked = isMarked, markedLabel = markedLabel) }
    }
    val interactions = remember { MutableInteractionSource() }
    val backgroundColor = if (isMarked) {
        SymptomMarkColor.copy(alpha = SymptomCalendarDefaults.ALPHA_MARK_BACKGROUND)
    } else {
        Color.Transparent
    }

    Box(
        modifier = modifier
            .aspectRatio(cellRatio)
            .padding(if (compactHeight) SymptomCalendarDefaults.CELL_PADDING_COMPACT_HEIGHT else SymptomCalendarDefaults.CELL_PADDING_REGULAR)
            .clip(RoundedCornerShape(SymptomCalendarDefaults.CELL_CORNER_RADIUS))
            .background(backgroundColor)
            .testTag("symptom-day-${day.dateStr}")
            .then(
                if (day.isToday) Modifier.border(
                    SymptomCalendarDefaults.TODAY_BORDER_WIDTH, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)
                ) else Modifier
            )
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
            .then(
                if (day.isPadding) Modifier
                else Modifier
                    .dayKeyboard(
                        clickable         = !isReadOnly,
                        interactionSource = interactions,
                        focusOutline      = DayFocusOutline(
                            color        = MaterialTheme.colorScheme.onSurface,
                            width        = SymptomCalendarDefaults.FOCUS_OUTLINE_WIDTH,
                            cornerRadius = SymptomCalendarDefaults.CELL_CORNER_RADIUS
                        ),
                        onClick           = onClick,
                        onLongClick       = onLongClick
                    )
                    .focusable()
            )
            .then(
                if (day.isPadding || isReadOnly) Modifier
                else NonFocusableClick.combinedClickable(
                    interactionSource = interactions,
                    indication       = LocalIndication.current,
                    onClickLabel     = symptomDayClickLabel(isMarked, isReadOnly, lang),
                    onLongClickLabel = AppStrings.get("calendar.day.note_action", lang),
                    onClick          = onClick,
                    onLongClick      = onLongClick
                )
            )
            .then(
                if (description == null) Modifier
                else Modifier.semantics { contentDescription = description.value }
            ),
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
                        (if (compactHeight) SymptomCalendarDefaults.MARKED_DAY_SIZE_COMPACT_HEIGHT
                         else SymptomCalendarDefaults.MARKED_DAY_SIZE_REGULAR).toSp()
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
                        style     = if (compactHeight) MaterialTheme.typography.bodyExtraSmall else MaterialTheme.typography.bodySmall,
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

private val NonFocusableClick = Modifier.focusProperties { canFocus = false }

internal fun symptomDayClickLabel(isMarked: Boolean, isReadOnly: Boolean, lang: AppLanguage): String? = when {
    isReadOnly -> null
    isMarked   -> AppStrings.get("calendar.day.unmark_action", lang)
    else       -> AppStrings.get("calendar.day.mark_action", lang)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SymptomCalendarLegend(monitoredSymptomLabel: String?, modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    FlowRow(
        modifier              = modifier.fillMaxWidth().testTag(SYMPTOM_LEGEND_TAG),
        horizontalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_WIDE),
        verticalArrangement   = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_COMPACT)
    ) {
        Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_COMPACT)
        ) {
            Text(
                text     = MARKED_DAY_ICON,
                color    = SymptomMarkColor,
                fontSize = EmojiSize.Body,
                fontWeight = FontWeight.Black
            )
            Text(
                text     = monitoredSymptomLabel ?: AppStrings.get("calendar.legend.symptom", lang),
                style    = MaterialTheme.typography.labelExtraSmall,
                color    = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_HINT),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).testTag("symptom-legend-label")
            )
        }
        OieLevelLegendItems()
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
                style    = MaterialTheme.typography.labelExtraSmall,
                color    = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_HINT)
            )
        }
    }
}

internal const val SYMPTOM_LEGEND_TAG = "symptom-calendar-legend"
