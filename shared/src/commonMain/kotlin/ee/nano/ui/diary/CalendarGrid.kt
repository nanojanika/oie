package ee.nano.ui.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.ui.common.pollenLevelLabel
import ee.nano.ui.theme.*
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@Composable
fun CalendarGrid(
    state:            CalendarUiState.Ready,
    modifier:         Modifier                   = Modifier,
    extraDiaryDates:  Set<String>               = emptySet(),
    extraSymptomIcons: Map<String, List<String>> = emptyMap(),
    extraQuickMarks:  Map<String, List<String>>  = emptyMap(),
    onPrev:           () -> Unit,
    onNext:           () -> Unit,
    onDayTap:         (dateStr: String) -> Unit,
    onMonthSelected:  ((year: Int, month: Int) -> Unit)? = null
) {
    CalendarMonthLayout(
        state           = state,
        onPrev          = onPrev,
        onNext          = onNext,
        onMonthSelected = onMonthSelected,
        modifier        = modifier
    ) { day, cellModifier, weekdayLabel ->
        DayCell(
            day               = day,
            modifier          = cellModifier,
            extraHasDiary     = !day.isPadding && day.dateStr in extraDiaryDates,
            extraSymptomIcons = if (!day.isPadding) extraSymptomIcons[day.dateStr] ?: emptyList() else emptyList(),
            extraQuickIcons   = if (!day.isPadding) extraQuickMarks[day.dateStr] ?: emptyList() else emptyList(),
            weekdayLabel      = weekdayLabel,
            onClick           = { if (!day.isPadding) onDayTap(day.dateStr) }
        )
    }
}

@Composable
fun CalendarLegend(modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        FlowRow(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
            verticalArrangement   = Arrangement.spacedBy(Spacing.xs),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            EmojiLegendItem(symbol = "📝", label = AppStrings.get("calendar.legend.diary_entry", lang))
            PollenLevelLegendItems()
        }
        CalendarLegendItem(label = AppStrings.get("calendar.legend.medication", lang)) { MedicationStripMarker() }
    }
}

@Composable
fun CalendarLegendItem(
    label: String,
    modifier: Modifier = Modifier,
    labelContent: @Composable (String) -> Unit = { CalendarLegendLabel(it) },
    marker: @Composable () -> Unit
) {
    Row(
        modifier              = modifier,
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        Box(contentAlignment = Alignment.Center) { marker() }
        labelContent(label)
    }
}

@Composable
internal fun CalendarLegendLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text     = text,
        style    = MaterialTheme.typography.labelExtraSmall,
        color    = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_HINT),
        modifier = modifier
    )
}

@Composable
internal fun MedicationStripMarker(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(width = SymptomCalendarDefaults.MED_STRIP_WIDTH, height = SymptomCalendarDefaults.MED_STRIP_HEIGHT)
            .background(MedicationBlue.copy(alpha = MedicationStripAlpha))
    )
}

@Composable
fun PollenLevelLegendItems() {
    val lang = LocalAppLanguage.current
    PollenSeverity.entries.forEach { severity ->
        pollenLevelLabel(severity, lang)?.let { label ->
            CalendarLegendItem(label = label, modifier = Modifier.testTag(pollenLegendTag(severity))) {
                PollenLevelDots(severity)
            }
        }
    }
}

internal fun pollenLegendTag(severity: PollenSeverity): String = "pollen-legend-${severity.name}"

@Composable
fun EmojiLegendItem(symbol: String, label: String, modifier: Modifier = Modifier) {
    CalendarLegendItem(label = label, modifier = modifier) {
        Text(
            text  = symbol,
            style = MaterialTheme.typography.labelExtraSmall.copy(fontSize = EmojiSize.Legend)
        )
    }
}

internal fun resolveTakenEntryIds(
    logs: List<MedicationTakenLog>,
    entries: List<MedicationEntry>,
    date: String
): Set<Long> = logs.asSequence()
    .filter { it.date == date }
    .map { log ->
        entries.firstOrNull { it.remoteId == log.medicationEntryId }?.id
            ?: entries.firstOrNull { it.id == log.medicationEntryId }?.id
            ?: log.medicationEntryId
    }
    .toSet()

internal fun courseTakenFacts(
    logs: List<MedicationTakenLog>,
    entryId: Long,
    remoteId: Long?,
    date: String
): List<MedicationTakenLog> = logs.filter { log ->
    log.date == date && (log.medicationEntryId == entryId || (remoteId != null && log.medicationEntryId == remoteId))
}
