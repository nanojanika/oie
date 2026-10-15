package ee.nano.ui.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.ui.common.MonthNavigationHeader
import ee.nano.ui.common.oieLevelLabel
import ee.nano.ui.theme.*
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

@Composable
fun CalendarGrid(
    state:            CalendarUiState.Ready,
    modifier:         Modifier                   = Modifier,
    showOwnData:      Boolean                    = true,
    extraDiaryDates:  Set<String>               = emptySet(),
    extraSymptomIcons: Map<String, List<String>> = emptyMap(),
    extraQuickMarks:  Map<String, List<String>>  = emptyMap(),
    onPrev:           () -> Unit,
    onNext:           () -> Unit,
    onDayTap:         (dateStr: String) -> Unit,
    onMonthSelected:  ((year: Int, month: Int) -> Unit)? = null
) {
    val lang = LocalAppLanguage.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {

        MonthNavigationHeader(
            year             = state.year,
            month            = state.month,
            monthLabel       = DateUtils.formatMonthLabel(state.year, state.month, lang),
            onPrev           = onPrev,
            onNext           = onNext,
            onMonthSelected  = onMonthSelected ?: { _, _ -> }
        )

        val weekdays = AppStrings.weekdays(lang)
        Row(modifier = Modifier.fillMaxWidth()) {
            weekdays.forEach { day ->
                Text(
                    text      = day,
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
                    DayCell(
                        day             = day,
                        modifier        = Modifier.weight(1f),
                        showOwnData     = showOwnData,
                        extraHasDiary   = !day.isPadding && day.dateStr in extraDiaryDates,
                        extraSymptomIcons = if (!day.isPadding) extraSymptomIcons[day.dateStr] ?: emptyList() else emptyList(),
                        extraQuickIcons = if (!day.isPadding) extraQuickMarks[day.dateStr] ?: emptyList() else emptyList(),
                        onClick         = { if (!day.isPadding) onDayTap(day.dateStr) }
                    )
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun CalendarLegend(modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        FlowRow(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
            verticalArrangement   = Arrangement.spacedBy(Spacing.xs)
        ) {
            EmojiLegendItem(symbol = "📝", label = AppStrings.get("calendar.legend.diary_entry", lang))
            OieLevelLegendItems()
        }
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.lg)
        ) {
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 3.dp, height = 12.dp)
                        .background(MedicationBlue.copy(alpha = MedicationStripAlpha))
                )
                Text(
                    text     = AppStrings.get("calendar.legend.medication", lang),
                    style    = MaterialTheme.typography.labelExtraSmall,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
                )
            }
        }
    }
}

@Composable
fun OieLevelLegendItems() {
    val lang = LocalAppLanguage.current
    OieSeverity.entries.forEach { severity ->
        oieLevelLabel(severity, lang)?.let { label ->
            LegendItem(
                color    = severity.color,
                label    = label,
                modifier = Modifier.testTag(oieLegendTag(severity))
            )
        }
    }
}

internal fun oieLegendTag(severity: OieSeverity): String = "oie-legend-${severity.name}"

@Composable
fun LegendItem(color: Color, label: String, modifier: Modifier = Modifier) {
    Row(
        modifier              = modifier,
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(color)
        )
        Text(
            text     = label,
            style    = MaterialTheme.typography.labelExtraSmall,
            color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
        )
    }
}

@Composable
fun EmojiLegendItem(symbol: String, label: String, modifier: Modifier = Modifier) {
    Row(
        modifier              = modifier,
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        Text(text = symbol, fontSize = EmojiSize.Legend)
        Text(
            text     = label,
            style    = MaterialTheme.typography.labelExtraSmall,
            color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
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
