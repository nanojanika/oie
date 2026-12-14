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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.PollenSeverity
import ee.nano.ui.common.symptomDayDescription
import ee.nano.ui.theme.color
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.bodyExtraSmall
import ee.nano.ui.theme.SmallCornerRadius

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
    isReadOnly:      Boolean = false,
    noteOnlyDates:   Set<String> = emptySet(),
    notedDates:      Set<String> = emptySet()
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
            isNoteOnly     = day.dateStr !in markedDates && day.dateStr in noteOnlyDates,
            hasNote        = day.dateStr in notedDates || day.dateStr in noteOnlyDates,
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
    isNoteOnly:  Boolean = false,
    hasNote:     Boolean = false,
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
    val description = if (day.isPadding) null else remember(day, lang, isMarked, isNoteOnly) {
        lazy(LazyThreadSafetyMode.NONE) { symptomDayDescription(day = day, lang = lang, isMarked = isMarked, isNoteOnly = isNoteOnly) }
    }
    val interactions = remember { MutableInteractionSource() }
    val outline = DayFocusOutline(
        color           = MaterialTheme.colorScheme.onSurface,
        width           = SymptomCalendarDefaults.FOCUS_OUTLINE_WIDTH,
        cornerRadius    = SmallCornerRadius,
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
                clickLabel     = symptomDayClickLabel(isMarked, isReadOnly, lang, hasNote),
                longClickLabel = AppStrings.get("calendar.day.note_action", lang),
                input          = SymptomDayInput(interactions, outline, focusRequester, description, onClick, onLongClick)
            )
            .calendarDayInset(compactHeight)
            .clip(MaterialTheme.shapes.small)
            .background(if (isMarked) markColor.copy(alpha = SymptomCalendarDefaults.ALPHA_MARK_BACKGROUND) else Color.Transparent)
            .then(
                if (day.isToday) Modifier.border(
                    SymptomCalendarDefaults.TODAY_BORDER_WIDTH, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small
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
            SymptomDayMarks(day, isMarked, isNoteOnly, compactHeight, describedByCell = description != null)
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
private fun SymptomDayMarks(day: CalendarDay, isMarked: Boolean, isNoteOnly: Boolean, compactHeight: Boolean, describedByCell: Boolean) {
    val markSize = if (compactHeight) SymptomCalendarDefaults.MARKED_DAY_SIZE_COMPACT_HEIGHT else SymptomCalendarDefaults.MARKED_DAY_SIZE_REGULAR
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (isMarked) {
            MarkedDayDot(
                size     = markSize,
                modifier = Modifier.padding(bottom = SymptomCalendarDefaults.MARKED_DAY_GAP)
            )
        } else if (isNoteOnly) {
            NoteOnlyDayRing(size = markSize, modifier = Modifier.padding(bottom = SymptomCalendarDefaults.MARKED_DAY_GAP)) {
                Text(
                    text       = day.dayNum.toString(),
                    style      = if (compactHeight) MaterialTheme.typography.bodyExtraSmall else MaterialTheme.typography.bodySmall,
                    fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                    color      = if (day.isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    modifier   = Modifier.describedByParent(describedByCell)
                )
            }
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

internal fun symptomDayClickLabel(isMarked: Boolean, isReadOnly: Boolean, lang: AppLanguage, hasNote: Boolean = false): String? = when {
    isReadOnly -> null
    hasNote    -> AppStrings.get("calendar.day.open_note_action", lang)
    isMarked   -> AppStrings.get("calendar.day.unmark_action", lang)
    else       -> AppStrings.get("calendar.day.mark_action", lang)
}

@Composable
internal fun MarkedDayDot(size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .testTag(MARKED_DAY_DOT_TAG)
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.symptomMark)
    )
}

internal const val MARKED_DAY_DOT_TAG = "marked-day-dot"

@Composable
internal fun NoteOnlyDayRing(size: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit = {}) {
    Box(
        modifier = modifier
            .testTag(NOTE_ONLY_DAY_RING_TAG)
            .defaultMinSize(minWidth = size, minHeight = size)
            .border(SymptomCalendarDefaults.NOTE_ONLY_RING_WIDTH, MaterialTheme.colorScheme.symptomMark, CircleShape)
            .padding(horizontal = SymptomCalendarDefaults.NOTE_ONLY_RING_PADDING),
        contentAlignment = Alignment.Center
    ) { content() }
}

internal const val NOTE_ONLY_DAY_RING_TAG = "note-only-day-ring"

@Composable
fun SymptomCalendarLegend(modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    FlowRow(
        modifier              = modifier.fillMaxWidth().testTag(SYMPTOM_LEGEND_TAG),
        horizontalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_WIDE),
        verticalArrangement   = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_COMPACT),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        CalendarLegendItem(
            label         = AppStrings.get("calendar.legend.symptom", lang),
            labelModifier = Modifier.testTag("symptom-legend-label"),
            trailing      = { DayMarkInfoButton() }
        ) {
            MarkedDayDot(size = SymptomCalendarDefaults.LEGEND_DOT_SIZE)
        }
        CalendarLegendItem(label = AppStrings.get("calendar.legend.note_only", lang)) {
            NoteOnlyDayRing(size = SymptomCalendarDefaults.LEGEND_DOT_SIZE)
        }
        PollenLevelLegendItems()
        CalendarLegendItem(label = AppStrings.get("calendar.legend.medication", lang)) { MedicationStripMarker() }
    }
}

@Composable
private fun DayMarkInfoButton() {
    val lang = LocalAppLanguage.current
    var showInfo by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { showInfo = true }, modifier = Modifier.testTag(DAY_MARK_INFO_TAG)) {
        Icon(
            imageVector        = Icons.Outlined.Info,
            contentDescription = AppStrings.get("symmark.info_button", lang),
            tint               = MaterialTheme.colorScheme.primary.copy(alpha = SymptomCalendarDefaults.ALPHA_INFO),
            modifier           = Modifier.size(SymptomCalendarDefaults.INFO_ICON_SIZE)
        )
    }
    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title            = { Text(AppStrings.get("symmark.info_title", lang)) },
            text             = { Text(AppStrings.get("symmark.info_body", lang)) },
            confirmButton    = {
                TextButton(
                    onClick  = { showInfo = false },
                    modifier = Modifier.testTag(DAY_MARK_INFO_CLOSE_TAG),
                    shape = MaterialTheme.shapes.small
                ) { Text(AppStrings.get("action.close", lang)) }
            }
        )
    }
}

internal const val DAY_MARK_INFO_TAG = "day-mark-info"
internal const val DAY_MARK_INFO_CLOSE_TAG = "day-mark-info-close"

internal const val SYMPTOM_LEGEND_TAG = "symptom-calendar-legend"
