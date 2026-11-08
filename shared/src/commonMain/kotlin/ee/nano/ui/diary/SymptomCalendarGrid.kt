package ee.nano.ui.diary

import ee.nano.ui.theme.symptomMark
import ee.nano.ui.common.describedByParent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.PollenSeverity
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.common.calendarDayDescription
import ee.nano.ui.theme.MedicationBlue
import ee.nano.ui.theme.MedicationStripAlpha
import ee.nano.ui.theme.color
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.labelExtraSmall
import ee.nano.ui.theme.bodyExtraSmall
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
    isReadOnly:      Boolean = false
) {
    CalendarMonthLayout(
        state           = state,
        onPrev          = onPrev,
        onNext          = onNext,
        onMonthSelected = onMonthSelected,
        modifier        = modifier
    ) { day, cellModifier, weekdayLabel ->
        SymptomDayCell(
            day            = day,
            isMarked       = day.dateStr in markedDates,
            isReadOnly     = isReadOnly,
            modifier       = cellModifier,
            focusRequester = dayFocusRequester(day.dateStr),
            weekdayLabel   = weekdayLabel,
            onClick        = { if (!day.isPadding) onDayTap(day.dateStr) },
            onLongClick    = { if (!day.isPadding) onDayLongPress(day.dateStr) }
        )
    }
}

@Composable
fun SymptomDayCell(
    day:         CalendarDay,
    isMarked:    Boolean,
    modifier:    Modifier = Modifier,
    isReadOnly:  Boolean = false,
    focusRequester: FocusRequester? = null,
    weekdayLabel: String? = null,
    onClick:     () -> Unit,
    onLongClick: () -> Unit
) {
    val markColor = MaterialTheme.colorScheme.symptomMark
    val cellLayout     = rememberCalendarCellLayout()
    val compactHeight  = cellLayout.compactHeight
    val cellRatio      = cellLayout.ratio
    val lang = LocalAppLanguage.current
    val description = if (day.isPadding) null else remember(day, lang, isMarked) {
        lazy(LazyThreadSafetyMode.NONE) { calendarDayDescription(day = day, lang = lang, isMarked = isMarked) }
    }
    val interactions = remember { MutableInteractionSource() }
    val outline = DayFocusOutline(
        color           = MaterialTheme.colorScheme.onSurface,
        width           = SymptomCalendarDefaults.FOCUS_OUTLINE_WIDTH,
        cornerRadius    = SymptomCalendarDefaults.CELL_CORNER_RADIUS,
        insetHorizontal = calendarCellPadding(compactHeight),
        insetVertical   = calendarCellInsetVertical(compactHeight)
    )
    Box(
        modifier = modifier
            .calendarDaySlot(cellRatio, weekRow = weekdayLabel != null)
            .testTag("symptom-day-${day.dateStr}")
            .symptomDayInput(
                day            = day,
                isReadOnly     = isReadOnly,
                clickLabel     = symptomDayClickLabel(isMarked, isReadOnly, lang),
                longClickLabel = AppStrings.get("calendar.day.note_action", lang),
                input          = SymptomDayInput(interactions, outline, focusRequester, description, onClick, onLongClick)
            )
            .calendarDayInset(compactHeight)
            .clip(RoundedCornerShape(SymptomCalendarDefaults.CELL_CORNER_RADIUS))
            .background(if (isMarked) markColor.copy(alpha = SymptomCalendarDefaults.ALPHA_MARK_BACKGROUND) else Color.Transparent)
            .then(
                if (day.isToday) Modifier.border(
                    SymptomCalendarDefaults.TODAY_BORDER_WIDTH, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)
                ) else Modifier
            )
            .indication(interactions, LocalIndication.current),
        contentAlignment = Alignment.Center
    ) {
        if (!day.isPadding && day.activeMedications.isNotEmpty()) {
            MedicationLeftStrip(
                medications = day.activeMedications,
                modifier = Modifier.testTag("symptom-medication-strip-${day.dateStr}")
            )
        }
        if (!day.isPadding) {
            SymptomDayMarks(day, isMarked, compactHeight, describedByCell = description != null)
            weekdayLabel?.let { WeekdayLabel(it, describedByCell = description != null) }
        }
    }
}

private fun Modifier.symptomDayInput(
    day: CalendarDay,
    isReadOnly: Boolean,
    clickLabel: String?,
    longClickLabel: String,
    input: SymptomDayInput
): Modifier = this
    .then(input.focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
    .then(
        if (day.isPadding) Modifier
        else Modifier
            .dayKeyboard(
                clickable         = !isReadOnly,
                interactionSource = input.interactions,
                focusOutline      = input.outline,
                onClick           = input.onClick,
                onLongClick       = input.onLongClick
            )
            .focusable()
    )
    .then(
        if (day.isPadding || isReadOnly) Modifier
        else NonFocusableClick.combinedClickable(
            interactionSource = input.interactions,
            indication       = null,
            onClickLabel     = clickLabel,
            onLongClickLabel = longClickLabel,
            onClick          = input.onClick,
            onLongClick      = input.onLongClick
        )
    )
    .then(
        input.description?.let { d -> Modifier.semantics { contentDescription = d.value } } ?: Modifier
    )

private class SymptomDayInput(
    val interactions: MutableInteractionSource,
    val outline: DayFocusOutline,
    val focusRequester: FocusRequester?,
    val description: Lazy<String>?,
    val onClick: () -> Unit,
    val onLongClick: () -> Unit
)

@Composable
private fun SymptomDayMarks(day: CalendarDay, isMarked: Boolean, compactHeight: Boolean, describedByCell: Boolean) {
    val markColor = MaterialTheme.colorScheme.symptomMark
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
                color    = markColor,
                fontSize = xMarkSize,
                lineHeight = xMarkSize,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.describedByParent(describedByCell)
            )
        } else {
            Text(
                text      = day.dayNum.toString(),
                style     = if (compactHeight) MaterialTheme.typography.bodyExtraSmall else MaterialTheme.typography.bodySmall,
                fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                color     = if (day.isToday) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                modifier  = Modifier.describedByParent(describedByCell)
            )
        }
        if (day.pollenMaxSeverity != PollenSeverity.NONE) {
            PollenLevelDots(day.pollenMaxSeverity)
        }
    }
}

private val NonFocusableClick = Modifier.focusProperties { canFocus = false }

internal fun symptomDayClickLabel(isMarked: Boolean, isReadOnly: Boolean, lang: AppLanguage): String? = when {
    isReadOnly -> null
    isMarked   -> AppStrings.get("calendar.day.unmark_action", lang)
    else       -> AppStrings.get("calendar.day.mark_action", lang)
}

@Composable
fun SymptomCalendarLegend(modifier: Modifier = Modifier) {
    val markColor = MaterialTheme.colorScheme.symptomMark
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
                color    = markColor,
                fontSize = EmojiSize.Body,
                fontWeight = FontWeight.Black
            )
            Text(
                text     = AppStrings.get("calendar.legend.symptom", lang),
                style    = MaterialTheme.typography.labelExtraSmall,
                color    = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_HINT),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).testTag("symptom-legend-label")
            )
        }
        PollenLevelLegendItems()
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
