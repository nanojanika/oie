package ee.nano.ui.diary

import ee.nano.ui.theme.symptomMark
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import ee.nano.domain.enum.PollenSeverity
import ee.nano.ui.common.LocalUndoController
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.common.calendarDayDescription
import ee.nano.ui.common.describedByParent
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.Spacing
import ee.nano.ui.theme.bodyExtraSmall
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

internal const val UNIFIED_CALENDAR_TAG = "unified-diary-calendar"

internal fun unifiedDayTag(dateStr: String): String = "unified-day-$dateStr"

@Composable
fun UnifiedDiaryCalendar(
    state: CalendarSectionState,
    actions: CalendarSectionActions,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val courseFocus = state.courseFocus
    LaunchedEffect(courseFocus) { if (courseFocus != null) actions.onCourseFocused() }
    val screenPadding = if (rememberIsCompactHeight()) SymptomCalendarDefaults.SCREEN_PADDING_COMPACT_HEIGHT else SymptomCalendarDefaults.SCREEN_PADDING
    when (val calendarState = state.calendarState) {
        is CalendarUiState.Loading -> Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }

        is CalendarUiState.Ready -> Column(
            modifier = modifier
                .fillMaxSize()
                .testTag(UNIFIED_CALENDAR_TAG)
                .verticalScroll(rememberScrollState())
                .padding(vertical = screenPadding),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            val markedDates = state.markedDates()
            CalendarMonthLayout(
                state           = calendarState,
                onPrev          = { actions.onNavigateMonth(-1) },
                onNext          = { actions.onNavigateMonth(1) },
                onMonthSelected = { y, m -> actions.onNavigateToMonth(y, m) }
            ) { day, cellModifier, weekdayLabel ->
                UnifiedDayCell(
                    day          = day,
                    isMarked     = !day.isPadding && day.dateStr in markedDates,
                    extraDiary   = !day.isPadding && day.dateStr in state.activeRemoteDiaryDates,
                    extraSymptomIcons = if (day.isPadding) emptyList() else state.activeRemoteSymptomIconsByDate[day.dateStr].orEmpty(),
                    extraQuickIcons   = if (day.isPadding) emptyList() else state.activeRemoteQuickMarksByDate[day.dateStr].orEmpty(),
                    modifier     = cellModifier,
                    weekdayLabel = weekdayLabel,
                    onClick      = { if (!day.isPadding) actions.onDayTap(day.dateStr) }
                )
            }
            Column(
                modifier = Modifier.padding(horizontal = screenPadding),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                Spacer(Modifier.height(Spacing.sm))
                SymptomCalendarLegend()
                EmojiLegendItem(symbol = "📝", label = AppStrings.get("calendar.legend.diary_entry", lang))
            }
        }
    }
}

@Composable
internal fun UnifiedDayCell(
    day: CalendarDay,
    isMarked: Boolean,
    extraDiary: Boolean,
    extraSymptomIcons: List<String>,
    extraQuickIcons: List<String>,
    modifier: Modifier = Modifier,
    weekdayLabel: String? = null,
    onClick: () -> Unit
) {
    val markColor = MaterialTheme.colorScheme.symptomMark
    val cellLayout = rememberCalendarCellLayout()
    val lang = LocalAppLanguage.current
    val showsDiary = day.hasDiaryEntry || extraDiary
    val symptomIcons = (day.symptomIcons + extraSymptomIcons).distinct()
    val quickIcons = day.quickMarkIcons + extraQuickIcons
    val description = if (day.isPadding) null else calendarDayDescription(
        day            = day,
        lang           = lang,
        isMarked       = isMarked,
        hasDiaryEntry  = showsDiary,
        symptomIcons   = if (symptomIcons.size > 1 || showsDiary) symptomIcons else emptyList(),
        quickMarkIcons = quickIcons
    )
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .calendarDaySlot(cellLayout.ratio, weekRow = weekdayLabel != null)
            .testTag(if (day.isPadding) "unified-padding" else unifiedDayTag(day.dateStr))
            .clickable(
                interactionSource = interactions,
                indication = null,
                enabled = !day.isPadding,
                onClickLabel = AppStrings.get("diary.unified.open_day", lang),
                onClick = onClick
            )
            .then(description?.let { d -> Modifier.semantics { contentDescription = d } } ?: Modifier)
            .calendarDayInset(cellLayout.compactHeight)
            .clip(RoundedCornerShape(SymptomCalendarDefaults.CELL_CORNER_RADIUS))
            .background(if (isMarked) markColor.copy(alpha = SymptomCalendarDefaults.ALPHA_MARK_BACKGROUND) else Color.Transparent)
            .then(
                if (day.isToday) Modifier.border(
                    SymptomCalendarDefaults.TODAY_BORDER_WIDTH, MaterialTheme.colorScheme.primary,
                    RoundedCornerShape(SymptomCalendarDefaults.CELL_CORNER_RADIUS)
                ) else Modifier
            )
            .indication(interactions, LocalIndication.current),
        contentAlignment = Alignment.Center
    ) {
        if (!day.isPadding && day.activeMedications.isNotEmpty()) MedicationLeftStrip(medications = day.activeMedications)
        if (!day.isPadding) {
            UnifiedDayMarks(day, isMarked, showsDiary, symptomIcons, quickIcons, cellLayout.compactHeight, describedByCell = description != null)
        }
        weekdayLabel?.let { WeekdayLabel(it, describedByCell = description != null) }
    }
}

@Composable
private fun UnifiedDayMarks(
    day: CalendarDay,
    isMarked: Boolean,
    showsDiary: Boolean,
    symptomIcons: List<String>,
    quickIcons: List<String>,
    compactHeight: Boolean,
    describedByCell: Boolean
) {
    val markColor = MaterialTheme.colorScheme.symptomMark
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        if (isMarked) {
            val markSize = with(LocalDensity.current) {
                (if (compactHeight) SymptomCalendarDefaults.MARKED_DAY_SIZE_COMPACT_HEIGHT else SymptomCalendarDefaults.MARKED_DAY_SIZE_REGULAR).toSp()
            }
            Text(
                text = MARKED_DAY_ICON, color = markColor, fontSize = markSize, lineHeight = markSize,
                fontWeight = FontWeight.Bold, modifier = Modifier.describedByParent(describedByCell)
            )
        } else {
            Text(
                text       = day.dayNum.toString(),
                style      = if (compactHeight) MaterialTheme.typography.bodyExtraSmall else MaterialTheme.typography.bodySmall,
                fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                color      = if (day.isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier   = Modifier.describedByParent(describedByCell)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xxs), verticalAlignment = Alignment.CenterVertically) {
            if (day.pollenMaxSeverity != PollenSeverity.NONE) PollenLevelDots(day.pollenMaxSeverity)
            if (showsDiary) {
                Text(text = symptomIcons.singleOrNull() ?: "📝", fontSize = EmojiSize.Cell, modifier = Modifier.describedByParent(describedByCell))
            }
        }
        if (symptomIcons.size > 1) CalendarIconRow(icons = symptomIcons, describedByCell = describedByCell)
        if (quickIcons.isNotEmpty()) CalendarIconRow(icons = quickIcons, describedByCell = describedByCell)
        if (day.activeMedications.isNotEmpty()) {
            Text(text = "💊", fontSize = EmojiSize.CellMedication, modifier = Modifier.describedByParent(describedByCell))
        }
    }
}

@Composable
internal fun UnifiedDiaryEntryHost(state: CalendarSectionState, actions: CalendarSectionActions) {
    val lang = LocalAppLanguage.current
    val undoController = LocalUndoController.current
    val currentActions by rememberUpdatedState(actions)
    var pendingRemoval by remember { mutableStateOf<RemovedDayMark?>(null) }
    val formOpen = state.selectedDay != null
    LaunchedEffect(pendingRemoval, formOpen) {
        val removed = pendingRemoval ?: return@LaunchedEffect
        if (formOpen) return@LaunchedEffect
        pendingRemoval = null
        offerDayMarkRestore(undoController, removed, lang, currentActions.currentPersonKey, currentActions.onRestoreDayMark)
    }
    state.selectedDay?.let { data ->
        key(data.opening, state.activeTargetUid) {
            UnifiedEntrySheet(
                initialData     = data,
                state           = state,
                actions         = actions,
                onMarkRemoved   = { pendingRemoval = it },
                personLabel     = medicationPickerPersonLabel(state, lang),
                readOnlyMessage = if (state.isInactive) diaryReadOnlyMessage(state.readOnlyReason, lang) else null
            )
        }
    }
}
