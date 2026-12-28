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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.canMarkTakenOn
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
import ee.nano.ui.theme.labelExtraSmall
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
    save = { pending -> pending?.let { arrayListOf(it.entryId, it.range.start, it.range.end, it.monthLabel) } },
    restore = { saved ->
        val (entryId, start, end, monthLabel) = saved as List<*>
        PendingLogDeletion(entryId as Long, InclusiveDateRange(start as String, end as String), monthLabel as String)
    }
)

@Composable
fun MedicationTakenLogManagementOverlay(
    entries: List<MedicationEntry>,
    medications: List<MedicationRecord>,
    calendarState: CalendarUiState,
    localEntryIds: Set<Long>,
    activeTargetUid: String?,
    selectedChildUid: String?,
    activeRemoteMedicationTakenLogs: List<MedicationTakenLog>,
    onMarkTaken: (Long, String) -> Unit,
    onUnmarkTaken: (Long, Long, String) -> Unit,
    onDismiss: () -> Unit,
    onDeleteAllLogsInRange: (Long, String, String) -> Unit,
    modifier: Modifier = Modifier,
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
    var overlayYear by rememberSaveable { mutableStateOf(startMonth.year) }
    var overlayMonth by rememberSaveable { mutableStateOf(startMonth.month.number) }

    val overlayMonthStr = overlayMonth.toString().padStart(2, '0')
    val lastDayOfMonth = YearMonth(overlayYear, overlayMonth).numberOfDays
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
                dateStr = dateStr,
                dayNum = day,
                isToday = dateStr == todayStr,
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
        selectedEntryId,
        monthStart,
        reloadTrigger,
        activeRemoteMedicationTakenLogs,
        manageableEntries
    ) {
        val requestId = latestLoadRequestId + 1
        latestLoadRequestId = requestId
        val entry = selectedEntry
        if (entry != null) {
            val entryId = entry.id
            val rId = entry.remoteId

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

    var pendingLogUnmark by rememberSaveable(stateSaver = PendingLogDeletionSaver) {
        mutableStateOf<PendingLogDeletion?>(null)
    }

    pendingLogUnmark?.takeIf { it.entryId == selectedEntry?.id && it.range == mutableRange && logsLoaded }?.let { pending ->
        DeleteConfirmDialog(
            title = AppStrings.get("med.unmark_all_month_doses", lang),
            body = "${AppStrings.get("med.unmark_all_month_doses", lang)}: \"${pending.monthLabel}\"?",
            confirmLabel = AppStrings.get("action.remove", lang),
            cancelLabel = AppStrings.get("action.cancel", lang),
            onConfirm = confirm@{
                if (pendingLogUnmark != pending) return@confirm
                pendingLogUnmark = null
                val entry = selectedEntry?.takeIf { it.id == pending.entryId } ?: return@confirm
                val range = mutableRange?.takeIf { it == pending.range } ?: return@confirm
                if (!logsLoaded) return@confirm
                if (entry.id in localEntryIds) {
                    onDeleteAllLogsInRange(entry.id, range.start, range.end)
                } else {
                    takenLogs.filter { it.date in range }.forEach { log ->
                        onUnmarkTaken(entry.id, log.id, log.date)
                    }
                }
                loadedTakenLogs = loadedTakenLogs?.copy(
                    logs = takenLogs.filterNot { it.date in range }
                )
                mutationInProgress = true
                reloadTrigger++
            },
            onDismiss = { pendingLogUnmark = null },
            testTagPrefix = "medication-log-deselect-all"
        )
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xs, vertical = Spacing.xxs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = AppStrings.get("action.close", lang))
                }
                Text(
                    text = AppStrings.get("med.taken_days", lang),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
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
                        text = AppStrings.get("med.no_local_courses", lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm)
                    )
                } else {
                    Text(
                        text = AppStrings.get("med.taken_days_hint", lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f),
                        modifier = Modifier
                            .padding(horizontal = Spacing.lg, vertical = Spacing.xs)
                            .testTag("medication-log-hint")
                    )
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
                                onClick = { selectedEntryId = entry.id },
                                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = color.copy(alpha = 0.20f),
                                    selectedLabelColor = color
                                )
                            )
                        }
                    }

                    if (selectedEntry != null) {
                        Text(
                            text = coursePeriodLabel(selectedEntry),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                            modifier = Modifier
                                .padding(horizontal = Spacing.lg)
                                .testTag("medication-log-course-period")
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(onClick = {
                            overlayMonth--
                            if (overlayMonth < 1) {
                                overlayMonth = 12
                                overlayYear--
                            }
                        }) {
                            Icon(AppIcons.ChevronLeft, contentDescription = AppStrings.get("calendar.prev_month", lang))
                        }
                        Text(
                            text = monthLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        IconButton(onClick = {
                            overlayMonth++
                            if (overlayMonth > 12) {
                                overlayMonth = 1
                                overlayYear++
                            }
                        }) {
                            Icon(AppIcons.ChevronRight, contentDescription = AppStrings.get("calendar.next_month", lang))
                        }
                    }

                    FlowRow(
                        modifier = Modifier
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
                                val datesToMark = selectAllDates(entry, overlayDays, range, takenDates, todayStr)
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
                                selectAllDates(selectedEntry, overlayDays, mutableRange, takenDates, todayStr).isNotEmpty(),
                            modifier = Modifier.testTag("medication-log-select-all"),
                            shape = MaterialTheme.shapes.small
                        ) { Text(AppStrings.get("med.mark_month_taken", lang), style = MaterialTheme.typography.labelMedium) }
                        TextButton(
                            onClick = {
                                if (mutationInProgress) return@TextButton
                                val entry = selectedEntry ?: return@TextButton
                                val range = mutableRange ?: return@TextButton
                                pendingLogUnmark = PendingLogDeletion(entry.id, range, monthLabel)
                            },
                            enabled = selectedEntry != null && mutableRange != null && !mutationInProgress &&
                                takenDates.any { it in mutableRange },
                            modifier = Modifier.testTag("medication-log-deselect-all"),
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            shape = MaterialTheme.shapes.small
                        ) { Text(AppStrings.get("med.clear_month", lang), style = MaterialTheme.typography.labelMedium) }
                    }

                    val weekdayLabels = AppStrings.weekdays(lang)
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg)) {
                        weekdayLabels.forEach { label ->
                            Text(
                                text = label,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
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
                                        val isMutable = mutableRange?.let { day.dateStr in it } == true &&
                                            (isTaken || canMarkTakenOn(day.dateStr, todayStr))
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
                                                    color = if (!isTaken && isMutable) selectedColor.copy(alpha = 0.30f)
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
                                                .semantics { selected = isTaken }
                                                .testTag("medication-log-day-${day.dateStr}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = day.dayNum.toString(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = when {
                                                    isTaken   -> Color.White
                                                    isMutable -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                                                    else      -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                                },
                                                fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    TakenDaysLegend(
                        color = selectedColor,
                        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm)
                    )
                }
            }
        }
    }
}

@Composable
private fun TakenDaysLegend(color: Color, modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    FlowRow(
        modifier = modifier.fillMaxWidth().testTag("medication-log-legend"),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        TakenDaysLegendItem(
            label = AppStrings.get("med.legend_taken", lang),
            color = color,
            taken = true
        )
        TakenDaysLegendItem(
            label = AppStrings.get("med.legend_not_taken", lang),
            color = color,
            taken = false
        )
    }
}

@Composable
private fun TakenDaysLegendItem(label: String, color: Color, taken: Boolean) {
    val dot = if (taken) {
        Modifier.background(color.copy(alpha = 0.60f), CircleShape)
    } else {
        Modifier.border(1.dp, color.copy(alpha = 0.30f), CircleShape)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        Box(modifier = Modifier.size(12.dp).then(dot))
        Text(
            text = label,
            style = MaterialTheme.typography.labelExtraSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
        )
    }
}

internal fun coursePeriodLabel(entry: MedicationEntry): String = coursePeriodLabel(entry.startDate, entry.endDate)

internal fun coursePeriodLabel(startDate: String, endDate: String?): String = buildString {
    append(DateUtils.isoToDisplay(startDate))
    append(" –")
    if (endDate != null) append(" ${DateUtils.isoToDisplay(endDate)}")
}

internal fun selectAllDates(
    entry: MedicationEntry,
    days: List<CalendarDay>,
    range: InclusiveDateRange,
    takenDates: Set<String>,
    today: String
): List<String> = days
    .filter {
        !it.isPadding && it.dateStr in range && it.dateStr !in takenDates &&
            canMarkTakenOn(it.dateStr, today) && entry.isActiveOnDate(it.dateStr)
    }
    .map { it.dateStr }
