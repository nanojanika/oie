package ee.nano.ui.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.ui.theme.MedicationGrey
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedicationTakenLogManagementOverlay(
    entries:                        List<MedicationEntry>,
    medications:                    List<MedicationRecord>,
    calendarState:                  CalendarUiState,
    localEntryIds:                  Set<Long>,
    activeTargetUid:                String?,
    selectedChildUid:               String?,
    activeRemoteMedicationTakenLogs: List<MedicationTakenLog>,
    onMarkTaken: (Long, String) -> Unit,
    onUnmarkTaken: (Long, Long, String) -> Unit,
    onEntryDelete:                  (MedicationEntry) -> Unit,
    onDismiss:                      () -> Unit,
    onDeleteAllLogsInRange: (Long, String, String) -> Unit,
    onLoadTakenLogsForEntryInRange: suspend (Long, String, String) -> List<MedicationTakenLog>
) {
    val lang = LocalAppLanguage.current
    val medMap = medications.associateBy { it.id }

    val manageableEntries = entries

    var selectedEntryId by rememberSaveable {
        mutableStateOf(manageableEntries.firstOrNull()?.id)
    }

    val initYear  = if (calendarState is CalendarUiState.Ready) calendarState.year
                    else LocalDate.now().year
    val initMonth = if (calendarState is CalendarUiState.Ready) calendarState.month
                    else LocalDate.now().monthValue
    var overlayYear  by rememberSaveable { mutableStateOf(initYear) }
    var overlayMonth by rememberSaveable { mutableStateOf(initMonth) }

    val overlayMonthStr = overlayMonth.toString().padStart(2, '0')
    val lastDayOfMonth  = YearMonth.of(overlayYear, overlayMonth).lengthOfMonth()
    val monthStart = "$overlayYear-$overlayMonthStr-01"
    val monthEnd   = "$overlayYear-$overlayMonthStr-${lastDayOfMonth.toString().padStart(2, '0')}"

    val monthLabel = DateUtils.formatMonthLabel(overlayYear, overlayMonth, lang)

    val todayStr = LocalDate.now().toString()
    val overlayDays = remember(overlayYear, overlayMonth) {
        val firstOfMonth = LocalDate.of(overlayYear, overlayMonth, 1)
        val firstDow = firstOfMonth.dayOfWeek.value
        val startOffset = (firstDow - 1) % 7
        val daysInMonth = firstOfMonth.lengthOfMonth()
        val cells = mutableListOf<CalendarDay>()
        repeat(startOffset) { cells += CalendarDay(isPadding = true) }
        for (day in 1..daysInMonth) {
            val dateStr = "$overlayYear-$overlayMonthStr-${day.toString().padStart(2, '0')}"
            cells += CalendarDay(
                dateStr   = dateStr,
                dayNum    = day,
                isToday   = dateStr == todayStr,
                isPadding = false
            )
        }
        val trailing = (7 - cells.size % 7) % 7
        repeat(trailing) { cells += CalendarDay(isPadding = true) }
        cells
    }

    var reloadTrigger by remember { mutableStateOf(0) }

    var takenLogs by remember { mutableStateOf(emptyList<MedicationTakenLog>()) }
    LaunchedEffect(
        selectedEntryId, monthStart, reloadTrigger,
        activeRemoteMedicationTakenLogs, manageableEntries
    ) {
        val entryId = selectedEntryId
        if (entryId != null) {
            val entry = manageableEntries.find { it.id == entryId }
            val rId   = entry?.remoteId

            val remoteLogs = activeRemoteMedicationTakenLogs
                .filter { (it.medicationEntryId == entryId || (rId != null && it.medicationEntryId == rId)) && it.date >= monthStart && it.date <= monthEnd }

            if (entryId in localEntryIds) {
                val localLogs = onLoadTakenLogsForEntryInRange(entryId, monthStart, monthEnd)
                takenLogs = (localLogs + remoteLogs).distinctBy { it.date }
            } else {
                takenLogs = remoteLogs
            }
        } else {
            takenLogs = emptyList()
        }
    }

    val takenDates = takenLogs.map { it.date }.toSet()

    var showDeleteEntryDialog   by remember { mutableStateOf(false) }
    var showDeleteAllLogsDialog by remember { mutableStateOf(false) }

    if (showDeleteEntryDialog) {
        val entry     = manageableEntries.firstOrNull { it.id == selectedEntryId }
        val entryName = entry?.let { selected ->
            medMap[selected.medicationId]?.let { AppStrings.translateMedicationName(it.name, lang, it.isCustom) }
        } ?: "?"
        AlertDialog(
            onDismissRequest = { showDeleteEntryDialog = false },
            title            = { Text(AppStrings.get("med.delete_course_confirm", lang)) },
            text             = { Text("${AppStrings.get("med.delete_course_confirm", lang)} \"$entryName\"?") },
            confirmButton    = {
                Button(
                    onClick = {
                        showDeleteEntryDialog = false
                        if (entry != null) onEntryDelete(entry)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) { Text(AppStrings.get("action.delete", lang)) }
            },
            dismissButton    = {
                TextButton(
                    onClick = { showDeleteEntryDialog = false }
                ) { Text(AppStrings.get("action.cancel", lang)) }
            }
        )
    }

    if (showDeleteAllLogsDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAllLogsDialog = false },
            title            = { Text(AppStrings.get("med.delete_all_month_doses", lang)) },
            text             = { Text("${AppStrings.get("med.delete_all_month_doses", lang)}: \"$monthLabel\"?") },
            confirmButton    = {
                Button(
                    onClick = {
                        showDeleteAllLogsDialog = false
                        val entryId = selectedEntryId ?: return@Button
                        onDeleteAllLogsInRange(entryId, monthStart, monthEnd)
                        reloadTrigger++
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) { Text(AppStrings.get("action.delete", lang)) }
            },
            dismissButton    = {
                TextButton(
                    onClick = { showDeleteAllLogsDialog = false }
                ) { Text(AppStrings.get("action.cancel", lang)) }
            }
        )
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color    = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier          = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = AppStrings.get("action.close", lang))
                }
                Text(
                    text       = AppStrings.get("med.manage_doses", lang),
                    style      = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier   = Modifier.weight(1f)
                )
            }

            if (manageableEntries.isEmpty()) {
                Text(
                    text     = AppStrings.get("med.no_local_courses", lang),
                    style    = MaterialTheme.typography.bodySmall,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    manageableEntries.forEach { entry ->
                        val label = medMap[entry.medicationId]?.let {
                            AppStrings.translateMedicationName(it.name, lang, it.isCustom)
                        } ?: AppStrings.get("med.unknown_short", lang)
                        val color = medMap[entry.medicationId]?.let {
                            medicationCategoryColor(it.category, it.name)
                        } ?: MedicationGrey
                        FilterChip(
                            selected = entry.id == selectedEntryId,
                            onClick  = { selectedEntryId = entry.id },
                            label    = { Text(label, style = MaterialTheme.typography.labelMedium) },
                            colors   = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = color.copy(alpha = 0.20f),
                                selectedLabelColor     = color
                            )
                        )
                    }
                }

                if (selectedEntryId != null) {
                    Row(
                        modifier              = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.Start
                    ) {
                        TextButton(
                            onClick = { showDeleteEntryDialog = true },
                            colors  = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(AppStrings.get("med.delete_course_btn", lang), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                Row(
                    modifier              = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = {
                        overlayMonth--
                        if (overlayMonth < 1) { overlayMonth = 12; overlayYear-- }
                    }) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = AppStrings.get("calendar.prev_month", lang))
                    }
                    Text(
                        text       = monthLabel,
                        style      = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    IconButton(onClick = {
                        overlayMonth++
                        if (overlayMonth > 12) { overlayMonth = 1; overlayYear++ }
                    }) {
                        Icon(Icons.Default.ChevronRight, contentDescription = AppStrings.get("calendar.next_month", lang))
                    }
                }

                Row(
                    modifier              = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 0.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = {
                            val entryId = selectedEntryId ?: return@TextButton
                            overlayDays.filter { !it.isPadding }.forEach { day ->
                                if (day.dateStr !in takenDates) {
                                    onMarkTaken(entryId, day.dateStr)
                                }
                            }
                            reloadTrigger++
                        }
                    ) { Text(AppStrings.get("analysis.select_all", lang), style = MaterialTheme.typography.labelMedium) }
                    TextButton(
                        onClick = {
                            val entryId = selectedEntryId ?: return@TextButton
                            overlayDays.filter { !it.isPadding && it.dateStr in takenDates }.forEach { day ->
                                val logId = (takenLogs).find { it.date == day.dateStr }?.id ?: 0L
                                onUnmarkTaken(entryId, logId, day.dateStr)
                            }
                            reloadTrigger++
                        }
                    ) { Text(AppStrings.get("analysis.deselect_all", lang), style = MaterialTheme.typography.labelMedium) }
                    TextButton(
                        onClick = { showDeleteAllLogsDialog = true },
                        colors  = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) { Text(AppStrings.get("med.delete_all", lang), style = MaterialTheme.typography.labelMedium) }
                }

                val weekdayLabels = AppStrings.weekdays(lang)
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    weekdayLabels.forEach { label ->
                        Text(
                            text      = label,
                            modifier  = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            style     = MaterialTheme.typography.labelSmall,
                            color     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                        )
                    }
                }

                val selectedColor = selectedEntryId?.let { id ->
                    medMap[entries.firstOrNull { it.id == id }?.medicationId]?.let {
                        medicationCategoryColor(it.category, it.name)
                    }
                } ?: MedicationGrey

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    overlayDays.chunked(7).forEach { week ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            week.forEach { day ->
                                if (day.isPadding) {
                                    Box(modifier = Modifier.weight(1f).aspectRatio(1f))
                                } else {
                                    val isTaken = day.dateStr in takenDates
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .padding(2.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isTaken) selectedColor.copy(alpha = 0.60f)
                                                else Color.Transparent
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = if (!isTaken) selectedColor.copy(alpha = 0.30f)
                                                        else Color.Transparent,
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                val entryId = selectedEntryId ?: return@clickable
                                                if (isTaken) {
                                                    val logId = takenLogs.find { it.date == day.dateStr }?.id ?: 0L
                                                    onUnmarkTaken(entryId, logId, day.dateStr)
                                                } else {
                                                    onMarkTaken(entryId, day.dateStr)
                                                }
                                                reloadTrigger++
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text  = day.dayNum.toString(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isTaken) Color.White
                                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                            fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
