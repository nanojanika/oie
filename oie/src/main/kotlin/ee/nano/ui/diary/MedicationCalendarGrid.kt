package ee.nano.ui.diary

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import ee.nano.ui.common.calendarDayDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.domain.enum.OieSeverity
import ee.nano.ui.theme.color
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.ui.common.MonthNavigationHeader
import ee.nano.ui.common.rememberIsActualTablet
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

@Composable
fun MedicationCalendarGrid(
    state:                   CalendarUiState.Ready,
    extraMedicationEntries:  List<MedicationEntry>      = emptyList(),
    extraMedicationRecords:  Map<Long, MedicationRecord> = emptyMap(),
    onPrev:          () -> Unit,
    onNext:          () -> Unit,
    onDayTap:        (String) -> Unit,
    onMonthSelected: ((year: Int, month: Int) -> Unit)? = null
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
                    val extraMeds: List<MedicationDayInfo> = if (!day.isPadding && extraMedicationEntries.isNotEmpty()) {
                        extraMedicationEntries
                            .filter { entry -> entry.isActiveOnDate(day.dateStr) }
                            .mapNotNull { entry ->
                                val record = extraMedicationRecords[entry.medicationId] ?: return@mapNotNull null
                                MedicationDayInfo(
                                    entryId  = entry.id,
                                    category = record.category,
                                    status   = entry.status,
                                    name     = record.name,
                                    isCustom = record.isCustom
                                )
                            }
                    } else emptyList()
                    val dayWithExtra = if (extraMeds.isNotEmpty())
                        day.copy(activeMedications = day.activeMedications + extraMeds)
                    else day
                    MedicationDayCell(
                        day      = dayWithExtra,
                        modifier = Modifier.weight(1f),
                        onClick  = { if (!day.isPadding) onDayTap(day.dateStr) }
                    )
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun MedicationDayCell(
    day:      CalendarDay,
    modifier: Modifier = Modifier,
    onClick:  () -> Unit
) {
    val lang           = LocalAppLanguage.current
    val isLandscape    = rememberIsLandscape()
    val isActualTablet = rememberIsActualTablet()
    val cellRatio      = when {
        isActualTablet && isLandscape -> SymptomCalendarDefaults.RATIO_TABLET_LANDSCAPE
        isActualTablet                -> SymptomCalendarDefaults.RATIO_TABLET_PORTRAIT
        isLandscape                   -> SymptomCalendarDefaults.RATIO_PHONE_LANDSCAPE
        else                          -> SymptomCalendarDefaults.RATIO_PHONE_PORTRAIT
    }
    Box(
        modifier = modifier
            .aspectRatio(cellRatio)
            .padding(if (isLandscape) SymptomCalendarDefaults.CELL_PADDING_LANDSCAPE else SymptomCalendarDefaults.CELL_PADDING_PORTRAIT)
            .clip(RoundedCornerShape(8.dp))
            .then(
                if (day.isToday) Modifier.border(
                    SymptomCalendarDefaults.TODAY_BORDER_WIDTH, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)
                ) else Modifier
            )
            .clickable(enabled = !day.isPadding, onClick = onClick)
            .then(
                if (day.isPadding) Modifier
                else Modifier.semantics { contentDescription = calendarDayDescription(day = day, lang = lang) }
            ),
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
                    style     = MaterialTheme.typography.bodySmall,
                    fontSize  = if (isLandscape) 10.sp else MaterialTheme.typography.bodySmall.fontSize,
                    fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                    color     = if (day.isToday) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface
                )
                if (day.activeMedications.isNotEmpty()) {
                    Text(text = "💊", fontSize = 9.sp)
                }
                if (day.oieMaxSeverity != OieSeverity.NONE) {
                    DotIndicator(color = day.oieMaxSeverity.color)
                }
            }
        }
    }
}
