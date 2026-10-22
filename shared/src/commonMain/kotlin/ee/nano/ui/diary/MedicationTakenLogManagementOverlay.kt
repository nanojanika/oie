package ee.nano.ui.diary

import ee.nano.ui.common.PlatformBackHandler
import ee.nano.ui.common.LocalAppClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.ui.theme.AppIcons
import ee.nano.ui.theme.MedicationGrey
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import ee.nano.ui.theme.Spacing
import ee.nano.ui.common.outlinedFilterChipBorder

internal data class InclusiveDateRange(val start: String, val end: String) {
    operator fun contains(date: String): Boolean = date in start..end
}

internal fun medicationCourseMonthIntersection(
    entry: MedicationEntry,
    monthStart: String,
    monthEnd: String
): InclusiveDateRange? {
    val start = maxOf(entry.startDate, monthStart)
    val end = minOf(entry.endDate ?: monthEnd, monthEnd)
    return if (start <= end) InclusiveDateRange(start, end) else null
}

internal fun reconciledMedicationEntryId(
    selectedEntryId: Long?,
    entries: List<MedicationEntry>
): Long? = selectedEntryId?.takeIf { selectedId -> entries.any { it.id == selectedId } }
    ?: entries.firstOrNull()?.id

internal fun takenLogOverlayStartMonth(calendarState: CalendarUiState, today: String): YearMonth =
    if (calendarState is CalendarUiState.Ready) YearMonth(calendarState.year, calendarState.month)
    else LocalDate.parse(today).let { YearMonth(it.year, it.month) }

private data class LoadedTakenLogs(
    val entryId: Long,
    val monthStart: String,
    val logs: List<MedicationTakenLog>
)

private data class PendingLogDeletion(
    val entryId: Long,
    val range: InclusiveDateRange,
    val monthLabel: String
)

private val PendingLogDeletionSaver = Saver<PendingLogDeletion?, Any>(
    save    = { pending -> pending?.let { arrayListOf(it.entryId, it.range.start, it.range.end, it.monthLabel) } },
    restore = { saved ->
        val (entryId, start, end, monthLabel) = saved as List<*>
        PendingLogDeletion(entryId as Long, InclusiveDateRange(start as String, end as String), monthLabel as String)
    }
)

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
    modifier:                       Modifier = Modifier,
    onLoadTakenLogsForEntryInRange: suspend (Long, String, String) -> List<MedicationTakenLog>
) {
    val lang = LocalAppLanguage.current
    PlatformBackHandler(onBack = onDismiss)
    val medMap = medications.associateBy { it.id }

    val manageableEntries = entries

    var selectedEntryId by rememberSaveable {
        mutableStateOf(manageableEntries.firstOrNull()?.id)
    }
    LaunchedEffect(manageableEntries) {
        if (manageableEntries.isEmpty()) return@LaunchedEffect
        val reconciled = reconciledMedicationEntryId(selectedEntryId, manageableEntries)
        if (selectedEntryId != reconciled) {
            selectedEntryId = reconciled
        }
    }

    val todayStr = DateUtils.today(LocalAppClock.current)
    val startMonth = takenLogOverlayStartMonth(calendarState, todayStr)
    var overlayYear  by rememberSaveable { mutableStateOf(startMonth.year) }
    var overlayMonth by rememberSaveable { mutableStateOf(startMonth.month.number) }

    val overlayMonthStr = overlayMonth.toString().padStart(2, '0')
    val lastDayOfMonth  = YearMonth(overlayYear, overlayMonth).numberOfDays
    val monthStart = "$overlayYear-$overlayMonthStr-01"
    val monthEnd   = "$overlayYear-$overlayMonthStr-${lastDayOfMonth.toString().padStart(2, '0')}"
    val selectedEntry = manageableEntries.firstOrNull { it.id == selectedEntryId }
    val mutableRange = selectedEntry?.let {
        medicationCourseMonthIntersection(it, monthStart, monthEnd)
    }

    val monthLabel = DateUtils.formatMonthLabel(overlayYear, overlayMonth, lang)

    val overlayDays = remember(overlayYear, overlayMonth) {
        val firstOfMonth = LocalDate(overlayYear, overlayMonth, 1)
        val isoDayOfWeek = firstOfMonth.dayOfWeek.isoDayNumber
        val startOffset = (isoDayOfWeek - 1) % 7
        val daysInMonth = YearMonth(overlayYear, overlayMonth).numberOfDays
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

    var reloadTrigger by remember { mutableIntStateOf(0) }
    var latestLoadRequestId by remember { mutableLongStateOf(0L) }
    var loadedTakenLogs by remember { mutableStateOf<LoadedTakenLogs?>(null) }
    var mutationInProgress by remember { mutableStateOf(false) }
    LaunchedEffect(
        selectedEntryId, monthStart, reloadTrigger,
        activeRemoteMedicationTakenLogs, manageableEntries
    ) {
        val requestId = latestLoadRequestId + 1
        latestLoadRequestId = requestId
        val entry = selectedEntry
        if (entry != null) {
            val entryId = entry.id
            val rId   = entry.remoteId

            val remoteLogs = activeRemoteMedicationTakenLogs
                .filter { (it.medicationEntryId == entryId || (rId != null && it.medicationEntryId == rId)) && it.date >= monthStart && it.date <= monthEnd }

            val logs = if (entryId in localEntryIds) {
                val localLogs = onLoadTakenLogsForEntryInRange(entryId, monthStart, monthEnd)
                (localLogs + remoteLogs).distinctBy { it.date }
            } else {
                remoteLogs
            }
            if (latestLoadRequestId == requestId) {
                loadedTakenLogs = LoadedTakenLogs(entryId, monthStart, logs)
                mutationInProgress = false
            }
        } else {
            loadedTakenLogs = null
            mutationInProgress = false
        }
    }

    val takenLogs = loadedTakenLogs
        ?.takeIf { it.entryId == selectedEntryId && it.monthStart == monthStart }
        ?.logs
        .orEmpty()
    val takenDates = takenLogs.map { it.date }.toSet()
    val logsLoaded = !mutationInProgress && loadedTakenLogs
        ?.let { it.entryId == selectedEntryId && it.monthStart == monthStart } == true

    var pendingEntryDeletionId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingLogDeletion by rememberSaveable(stateSaver = PendingLogDeletionSaver) {
        mutableStateOf<PendingLogDeletion?>(null)
    }
    var pendingLogUnmark by rememberSaveable(stateSaver = PendingLogDeletionSaver) {
        mutableStateOf<PendingLogDeletion?>(null)
    }

    val pendingEntry = pendingEntryDeletionId?.let { pendingEntryId ->
        manageableEntries.firstOrNull { it.id == pendingEntryId && it.id == selectedEntryId }
    }
    pendingEntry?.let { entry ->
        val entryName = medMap[entry.medicationId]
            ?.let { AppStrings.translateMedicationName(it.name, lang, it.isCustom) } ?: "?"
        AlertDialog(
            onDismissRequest = { pendingEntryDeletionId = null },
            title            = { Text(AppStrings.get("med.delete_course_confirm", lang)) },
            text             = { Text("${AppStrings.get("med.delete_course_confirm", lang)} \"$entryName\"?") },
            confirmButton    = {
                Button(
                    onClick = {
                        pendingEntryDeletionId = null
                        onEntryDelete(entry)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) { Text(AppStrings.get("action.delete", lang)) }
            },
            dismissButton    = {
                TextButton(
                    onClick = { pendingEntryDeletionId = null }
                ) { Text(AppStrings.get("action.cancel", lang)) }
            }
        )
    }

    pendingLogDeletion?.takeIf {
        it.entryId == selectedEntry?.id && it.range == mutableRange &&
            (it.entryId in localEntryIds || logsLoaded)
    }?.let { pending ->
        AlertDialog(
            onDismissRequest = { pendingLogDeletion = null },
            title            = { Text(AppStrings.get("med.delete_all_month_doses", lang)) },
            text             = { Text("${AppStrings.get("med.delete_all_month_doses", lang)}: \"${pending.monthLabel}\"?") },
            confirmButton    = {
                Button(
                    onClick = {
                        pendingLogDeletion = null
                        val entry = selectedEntry?.takeIf { it.id == pending.entryId }
                            ?: return@Button
                        val currentRange = mutableRange?.takeIf { it == pending.range }
                            ?: return@Button
                        if (entry.id in localEntryIds) {
                            onDeleteAllLogsInRange(entry.id, currentRange.start, currentRange.end)
                        } else {
                            takenLogs.filter { it.date in currentRange }.forEach { log ->
                                onUnmarkTaken(entry.id, log.id, log.date)
                            }
                        }
                        loadedTakenLogs = loadedTakenLogs?.copy(
                            logs = takenLogs.filterNot { it.date in currentRange }
                        )
                        mutationInProgress = true
                        reloadTrigger++
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) { Text(AppStrings.get("action.delete", lang)) }
            },
            dismissButton    = {
                TextButton(
                    onClick = { pendingLogDeletion = null }
                ) { Text(AppStrings.get("action.cancel", lang)) }
            }
        )
    }

    pendingLogUnmark?.takeIf { it.entryId == selectedEntry?.id && it.range == mutableRange && logsLoaded }?.let { pending ->
        DeleteConfirmDialog(
            title        = AppStrings.get("med.unmark_all_month_doses", lang),
            body         = "${AppStrings.get("med.unmark_all_month_doses", lang)}: \"${pending.monthLabel}\"?",
            confirmLabel = AppStrings.get("action.remove", lang),
            cancelLabel  = AppStrings.get("action.cancel", lang),
            onConfirm    = confirm@{
                if (pendingLogUnmark != pending) return@confirm
                pendingLogUnmark = null
                val entry = selectedEntry?.takeIf { it.id == pending.entryId } ?: return@confirm
                val range = mutableRange?.takeIf { it == pending.range } ?: return@confirm
                if (!logsLoaded) return@confirm
                val datesToUnmark = overlayDays.filter {
                    !it.isPadding && it.dateStr in range && it.dateStr in takenDates
                }
                datesToUnmark.forEach { day ->
                    val logId = takenLogs.find { it.date == day.dateStr }?.id ?: 0L
                    onUnmarkTaken(entry.id, logId, day.dateStr)
                }
                loadedTakenLogs = loadedTakenLogs?.copy(
                    logs = takenLogs.filterNot { it.date in range }
                )
                mutationInProgress = true
                reloadTrigger++
            },
            onDismiss    = { pendingLogUnmark = null },
            testTagPrefix = "medication-log-deselect-all"
        )
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color    = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier          = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xs, vertical = Spacing.xxs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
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

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .testTag("medication-log-overlay-body")
            ) {
                if (manageableEntries.isEmpty()) {
                    Text(
                        text     = AppStrings.get("med.no_local_courses", lang),
                        style    = MaterialTheme.typography.bodySmall,
                        color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm)
                    )
                } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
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
                            border = outlinedFilterChipBorder(selected = entry.id == selectedEntryId),
                            onClick  = { selectedEntryId = entry.id },
                            label    = { Text(label, style = MaterialTheme.typography.labelMedium) },
                            colors   = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = color.copy(alpha = 0.20f),
                                selectedLabelColor     = color
                            )
                        )
                    }
                }

                if (selectedEntry != null) {
                    Row(
                        modifier              = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.sm),
                        horizontalArrangement = Arrangement.Start
                    ) {
                        TextButton(
                            onClick = { pendingEntryDeletionId = selectedEntry.id },
                            colors  = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(Spacing.xs))
                            Text(AppStrings.get("med.delete_course_btn", lang), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                Row(
                    modifier              = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = {
                        overlayMonth--
                        if (overlayMonth < 1) { overlayMonth = 12; overlayYear-- }
                    }) {
                        Icon(AppIcons.ChevronLeft, contentDescription = AppStrings.get("calendar.prev_month", lang))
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
                        Icon(AppIcons.ChevronRight, contentDescription = AppStrings.get("calendar.next_month", lang))
                    }
                }

                FlowRow(
                    modifier              = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.lg, vertical = 0.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalArrangement = Arrangement.Center
                ) {
                    TextButton(
                        onClick = {
                            if (mutationInProgress) return@TextButton
                            val entry = selectedEntry ?: return@TextButton
                            val range = mutableRange ?: return@TextButton
                            val datesToMark = selectAllDates(entry, overlayDays, range, takenDates)
                            if (datesToMark.isEmpty()) return@TextButton
                            datesToMark.forEach { date ->
                                onMarkTaken(entry.id, date)
                            }
                            loadedTakenLogs = loadedTakenLogs?.copy(
                                logs = takenLogs + datesToMark.map { date ->
                                    MedicationTakenLog(medicationEntryId = entry.id, date = date)
                                }
                            )
                            mutationInProgress = true
                            reloadTrigger++
                        },
                        enabled = !mutationInProgress && selectedEntry != null && mutableRange != null &&
                            selectAllDates(selectedEntry, overlayDays, mutableRange, takenDates).isNotEmpty(),
                        modifier = Modifier.testTag("medication-log-select-all")
                    ) { Text(AppStrings.get("analysis.select_all", lang), style = MaterialTheme.typography.labelMedium) }
                    TextButton(
                        onClick = {
                            if (mutationInProgress) return@TextButton
                            val entry = selectedEntry ?: return@TextButton
                            val range = mutableRange ?: return@TextButton
                            pendingLogUnmark = PendingLogDeletion(entry.id, range, monthLabel)
                        },
                        enabled = selectedEntry != null && mutableRange != null && !mutationInProgress,
                        modifier = Modifier.testTag("medication-log-deselect-all")
                    ) { Text(AppStrings.get("analysis.deselect_all", lang), style = MaterialTheme.typography.labelMedium) }
                    TextButton(
                        onClick = {
                            val entry = selectedEntry ?: return@TextButton
                            val range = mutableRange ?: return@TextButton
                            pendingLogDeletion = PendingLogDeletion(entry.id, range, monthLabel)
                        },
                        enabled = selectedEntry != null && mutableRange != null && !mutationInProgress,
                        modifier = Modifier.testTag("medication-log-delete-all"),
                        colors  = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) { Text(AppStrings.get("med.delete_all", lang), style = MaterialTheme.typography.labelMedium) }
                }

                val weekdayLabels = AppStrings.weekdays(lang)
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg)) {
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

                val selectedColor = selectedEntry?.let { entry ->
                    medMap[entry.medicationId]?.let {
                        medicationCategoryColor(it.category, it.name)
                    }
                } ?: MedicationGrey

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                ) {
                    overlayDays.chunked(7).forEach { week ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            week.forEach { day ->
                                if (day.isPadding) {
                                    Box(modifier = Modifier.weight(1f).aspectRatio(1f))
                                } else {
                                    val isTaken = day.dateStr in takenDates
                                    val isMutable = mutableRange?.let { day.dateStr in it } == true
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .padding(Spacing.xxs)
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
                                            .clickable(enabled = isMutable && !mutationInProgress) {
                                                val entry = selectedEntry ?: return@clickable
                                                if (isTaken) {
                                                    val logId = takenLogs.find { it.date == day.dateStr }?.id ?: 0L
                                                    onUnmarkTaken(entry.id, logId, day.dateStr)
                                                    loadedTakenLogs = loadedTakenLogs?.copy(
                                                        logs = takenLogs.filterNot { it.date == day.dateStr }
                                                    )
                                                } else {
                                                    onMarkTaken(entry.id, day.dateStr)
                                                    loadedTakenLogs = loadedTakenLogs?.copy(
                                                        logs = takenLogs + MedicationTakenLog(
                                                            medicationEntryId = entry.id,
                                                            date = day.dateStr
                                                        )
                                                    )
                                                }
                                                mutationInProgress = true
                                                reloadTrigger++
                                            }
                                            .testTag("medication-log-day-${day.dateStr}"),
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
}

internal fun selectAllDates(
    entry: MedicationEntry,
    days: List<CalendarDay>,
    range: InclusiveDateRange,
    takenDates: Set<String>
): List<String> = days
    .filter { !it.isPadding && it.dateStr in range && it.dateStr !in takenDates && entry.isActiveOnDate(it.dateStr) }
    .map { it.dateStr }
