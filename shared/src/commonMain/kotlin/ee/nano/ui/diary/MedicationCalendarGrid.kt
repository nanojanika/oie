package ee.nano.ui.diary

import ee.nano.ui.common.describedByParent
import ee.nano.domain.model.statusOn
import androidx.compose.foundation.border
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import ee.nano.ui.common.calendarDayDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.PollenSeverity
import ee.nano.ui.theme.color
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.bodyExtraSmall

@Composable
fun MedicationCalendarGrid(
    state:                   CalendarUiState.Ready,
    today:                   String,
    modifier:                Modifier                   = Modifier,
    extraMedicationEntries:  List<MedicationEntry>      = emptyList(),
    extraMedicationRecords:  Map<Long, MedicationRecord> = emptyMap(),
    onPrev:          () -> Unit,
    onNext:          () -> Unit,
    onDayTap:        (String) -> Unit,
    onMonthSelected: ((year: Int, month: Int) -> Unit)? = null
) {
    CalendarMonthLayout(
        state           = state,
        onPrev          = onPrev,
        onNext          = onNext,
        onMonthSelected = onMonthSelected,
        modifier        = modifier
    ) { day, cellModifier, weekdayLabel ->
        val extraMeds: List<MedicationDayInfo> = if (!day.isPadding && extraMedicationEntries.isNotEmpty()) {
            extraMedicationEntries
                .filter { entry -> entry.isActiveOnDate(day.dateStr) }
                .mapNotNull { entry ->
                    val record = extraMedicationRecords[entry.medicationId] ?: return@mapNotNull null
                    MedicationDayInfo(
                        entryId  = entry.id,
                        category = record.category,
                        status   = entry.statusOn(today),
                        name     = record.name,
                        isCustom = record.isCustom
                    )
                }
        } else emptyList()
        val dayWithExtra = if (extraMeds.isNotEmpty())
            day.copy(activeMedications = day.activeMedications + extraMeds)
        else day
        MedicationDayCell(
            day          = dayWithExtra,
            modifier     = cellModifier,
            weekdayLabel = weekdayLabel,
            onClick      = { if (!day.isPadding) onDayTap(day.dateStr) }
        )
    }
}

@Composable
fun MedicationDayCell(
    day:      CalendarDay,
    modifier: Modifier = Modifier,
    weekdayLabel: String? = null,
    onClick:  () -> Unit
) {
    val lang           = LocalAppLanguage.current
    val cellLayout     = rememberCalendarCellLayout()
    val compactHeight  = cellLayout.compactHeight
    val cellRatio      = cellLayout.ratio
    val interactions   = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .calendarDaySlot(cellRatio, weekRow = weekdayLabel != null)
            .testTag(if (day.isPadding) "medication-padding" else "medication-day-${day.dateStr}")
            .clickable(interactionSource = interactions, indication = null, enabled = !day.isPadding, onClick = onClick)
            .then(
                if (day.isPadding) Modifier
                else Modifier.semantics { contentDescription = calendarDayDescription(day = day, lang = lang) }
            )
            .calendarDayInset(compactHeight)
            .clip(RoundedCornerShape(8.dp))
            .then(
                if (day.isToday) Modifier.border(
                    SymptomCalendarDefaults.TODAY_BORDER_WIDTH, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)
                ) else Modifier
            )
            .indication(interactions, LocalIndication.current),
        contentAlignment = Alignment.Center
    ) {
        if (!day.isPadding && day.activeMedications.isNotEmpty()) {
            MedicationLeftStrip(medications = day.activeMedications)
        }
        if (!day.isPadding) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text      = day.dayNum.toString(),
                    style     = if (compactHeight) MaterialTheme.typography.bodyExtraSmall else MaterialTheme.typography.bodySmall,
                    fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                    color     = if (day.isToday) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                    modifier  = Modifier.describedByParent()
                )
                if (day.activeMedications.isNotEmpty()) {
                    Text(text = "💊", fontSize = EmojiSize.CellLarge, modifier = Modifier.describedByParent())
                }
                if (day.pollenMaxSeverity != PollenSeverity.NONE) {
                    PollenLevelDots(day.pollenMaxSeverity)
                }
            }
            weekdayLabel?.let { WeekdayLabel(it, describedByCell = !day.isPadding) }
        }
    }
}
