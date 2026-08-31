package ee.nano.ui.diary

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.*
import ee.nano.sync.SyncViewModel
import ee.nano.ui.common.LanguageSwitcher
import ee.nano.ui.common.MonthNavigationHeader
import ee.nano.ui.common.rememberIsActualTablet
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.ui.theme.*
import ee.nano.util.AppLanguage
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
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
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
                                    name     = record.name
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
    val isLandscape    = rememberIsLandscape()
    val isActualTablet = rememberIsActualTablet()
    val cellRatio      = when {
        isActualTablet && isLandscape -> 1.4f
        isActualTablet                -> 1.0f
        isLandscape                   -> 1.8f
        else                          -> 0.85f
    }
    Box(
        modifier = modifier
            .aspectRatio(cellRatio)
            .padding(if (isLandscape) 1.dp else 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .then(
                if (day.isToday) Modifier.border(
                    1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)
                ) else Modifier
            )
            .clickable(enabled = !day.isPadding, onClick = onClick),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MedicationListSection(
    entries:         List<MedicationEntry>,
    medications:     List<MedicationRecord>,
    onEdit:          (MedicationEntry) -> Unit,
    onDelete:        (MedicationEntry) -> Unit,
    onAdd:           () -> Unit,
    takenToday:      Set<Long>               = emptySet(),
    onMarkTaken:     ((Long) -> Unit)?       = null,
    onUnmarkTaken:   ((Long) -> Unit)?       = null
) {
    val lang = LocalAppLanguage.current
    val medMap = medications.associateBy { it.id }

    val sorted = entries.sortedWith(
        compareBy<MedicationEntry> { when (it.status) {
            MedicationStatus.ACTIVE    -> 0
            MedicationStatus.PLANNED   -> 1
            MedicationStatus.COMPLETED -> 2
        } }.thenByDescending { it.startDate }
    )

    var confirmDeleteEntry by remember { mutableStateOf<MedicationEntry?>(null) }

    confirmDeleteEntry?.let { entryToDelete ->
        val deleteRecord    = medMap[entryToDelete.medicationId]
        val deleteName      = deleteRecord?.let { AppStrings.translateMedicationName(it.name, lang, it.isCustom) }
            ?: AppStrings.get("med.unknown", lang)
        val deleteDateRange = buildString {
            append(DateUtils.isoToDisplay(entryToDelete.startDate))
            if (entryToDelete.endDate != null) append(" – ${DateUtils.isoToDisplay(entryToDelete.endDate)}")
        }
        AlertDialog(
            onDismissRequest = { confirmDeleteEntry = null },
            title            = { Text(AppStrings.get("med.delete_course_title", lang)) },
            text             = {
                Text("$deleteName\n$deleteDateRange")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDelete(entryToDelete)
                        confirmDeleteEntry = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(AppStrings.get("action.delete", lang))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteEntry = null }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier              = Modifier.fillMaxWidth(),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text       = AppStrings.get("med.title", lang),
                style      = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f)
            )
            TextButton(onClick = onAdd) {
                Text(AppStrings.get("med.add_course", lang), style = MaterialTheme.typography.labelMedium)
            }
        }

        if (sorted.isEmpty()) {
            Text(
                text  = AppStrings.get("med.no_medications", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            )
        } else {
            sorted.forEach { entry ->
                val record = medMap[entry.medicationId]
                val alpha  = if (entry.status == MedicationStatus.COMPLETED) 0.55f else 1.0f
                val color  = record?.let { medicationCategoryColor(it.category, it.name) } ?: MedicationGrey
                val displayName = record?.let { AppStrings.translateMedicationName(it.name, lang, it.isCustom) }
                    ?: AppStrings.get("med.unknown", lang)

                Card(
                    modifier  = Modifier.fillMaxWidth(),
                    shape     = MaterialTheme.shapes.small,
                    colors    = CardDefaults.cardColors(
                        containerColor = color.copy(alpha = 0.08f)
                    ),
                    elevation = CardDefaults.cardElevation(0.dp)
                ) {
                    Row(
                        modifier          = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text  = record?.icon?.ifEmpty { "💊" } ?: "💊",
                            fontSize = 18.sp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text  = displayName,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
                            )
                            val dateRange = buildString {
                                append(DateUtils.isoToDisplay(entry.startDate))
                                if (entry.endDate != null) append(" – ${DateUtils.isoToDisplay(entry.endDate)}")
                                else if (entry.status == MedicationStatus.ACTIVE) append(" –")
                            }
                            Text(
                                text  = dateRange,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha * 0.65f)
                            )
                        }
                        if (entry.reminderEnabled) {
                            Icon(
                                imageVector        = Icons.Default.Notifications,
                                contentDescription = AppStrings.get("med.reminder_active", lang),
                                modifier           = Modifier.size(14.dp),
                                tint               = color.copy(alpha = 0.70f)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(color.copy(alpha = 0.20f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text  = entry.status.label(lang),
                                style = MaterialTheme.typography.labelSmall,
                                color = color,
                                fontSize = 9.sp
                            )
                        }
                        IconButton(
                            onClick  = { confirmDeleteEntry = entry },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector        = Icons.Default.Delete,
                                contentDescription = AppStrings.get("action.delete", lang),
                                modifier           = Modifier.size(16.dp),
                                tint               = MaterialTheme.colorScheme.error.copy(alpha = 0.70f)
                            )
                        }
                        IconButton(
                            onClick  = { onEdit(entry) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector        = Icons.Default.ChevronRight,
                                contentDescription = AppStrings.get("action.edit", lang),
                                modifier           = Modifier.size(16.dp),
                                tint               = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                            )
                        }
                    }

                    if (entry.status == MedicationStatus.ACTIVE && onMarkTaken != null) {
                        val isTaken = entry.id in takenToday
                        Row(
                            modifier              = Modifier
                                .fillMaxWidth()
                                .padding(start = 42.dp, bottom = 4.dp),
                            verticalAlignment     = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isTaken) {
                                Text(
                                    text  = AppStrings.get("med.taken_today", lang),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = color.copy(alpha = 0.70f)
                                )
                                if (onUnmarkTaken != null) {
                                    TextButton(
                                        onClick      = { onUnmarkTaken(entry.id) },
                                        contentPadding = PaddingValues(
                                            horizontal = 6.dp, vertical = 0.dp
                                        )
                                    ) {
                                        Text(
                                            text  = AppStrings.get("med.undo_taken", lang),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                                        )
                                    }
                                }
                            } else {
                                Button(
                                    onClick        = { onMarkTaken(entry.id) },
                                    modifier       = Modifier.height(28.dp),
                                    contentPadding = PaddingValues(
                                        horizontal = 10.dp, vertical = 2.dp
                                    ),
                                    colors         = ButtonDefaults.buttonColors(
                                        containerColor = color.copy(alpha = 0.15f),
                                        contentColor   = color
                                    )
                                ) {
                                    Text(
                                        text  = AppStrings.get("med.mark_taken", lang),
                                        style = MaterialTheme.typography.labelSmall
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

@Composable
fun MedicationCalendarLegend() {
    val lang = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 3.dp, height = 16.dp)
                        .background(MedicationBlue.copy(alpha = MedicationStripAlpha))
                )
                Text(
                    text     = AppStrings.get("calendar.med_active_legend", lang),
                    style    = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
                )
            }
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                androidx.compose.foundation.Canvas(modifier = Modifier.size(width = 3.dp, height = 16.dp)) {
                    drawLine(
                        color       = MedicationGrey.copy(alpha = MedicationStripAlpha),
                        start       = androidx.compose.ui.geometry.Offset(size.width / 2f, 0f),
                        end         = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height),
                        strokeWidth = size.width,
                        pathEffect  = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
                    )
                }
                Text(
                    text     = AppStrings.get("calendar.med_planned_legend", lang),
                    style    = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedicationDayBottomSheet(
    allDates:       List<String>,
    initialDate:    String?,
    mergedEntries:  List<MedicationEntry>,
    medications:    Map<Long, MedicationRecord>,
    localEntryIds:  Set<Long>,
    medicationTakenLogs: List<MedicationTakenLog>,
    activeRemoteMedicationTakenLogs: List<MedicationTakenLog>,
    viewModel:      CalendarViewModel,
    syncViewModel:  SyncViewModel?,
    selectedChildUid: String?,
    onEdit:         (MedicationEntry) -> Unit,
    onDelete:       (MedicationEntry) -> Unit,
    onLanguageChanged: (AppLanguage) -> Unit,
    onDismiss:      () -> Unit
) {
    val lang = LocalAppLanguage.current
    val sheetState = rememberModalBottomSheetState()

    val initialPage = remember(allDates, initialDate) {
        allDates.indexOfFirst { it == initialDate }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialPage) { allDates.size }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                LanguageSwitcher(
                    onLanguageChanged = onLanguageChanged,
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) { page ->
                val dateStr = allDates[page]
                val entriesOnDay = mergedEntries.filter { it.isActiveOnDate(dateStr) }

                val localTakenIds = medicationTakenLogs
                    .filter { it.date == dateStr }
                    .map { it.medicationEntryId }
                    .toSet()
                val remoteTakenIds = resolveTakenEntryIds(
                    logs = activeRemoteMedicationTakenLogs,
                    entries = mergedEntries,
                    date = dateStr
                )
                val dialogTakenEntryIds = localTakenIds + remoteTakenIds

                MedicationDayContent(
                    dateStr       = dateStr,
                    entries       = entriesOnDay,
                    medications   = medications,
                    localEntryIds = localEntryIds,
                    takenEntryIds = dialogTakenEntryIds,
                    onMarkTaken   = { entryId ->
                        if (entryId in localEntryIds) {
                            viewModel.markMedicationTaken(entryId, dateStr)
                        } else {
                            val entry = mergedEntries.find { it.id == entryId }
                            val target = if (selectedChildUid != null) selectedChildUid else entry?.targetUid
                            val log = MedicationTakenLog(
                                id                = System.currentTimeMillis(),
                                medicationEntryId = entry?.remoteId ?: entryId,
                                date              = dateStr,
                                takenByUid        = syncViewModel?.currentUid?.value
                            )
                            syncViewModel?.uploadMedicationTakenLog(log, target)
                        }
                    },
                    onUnmarkTaken = { entryId ->
                        if (entryId in localEntryIds) {
                            viewModel.unmarkMedicationTaken(entryId, dateStr)
                        }
                        val entry = mergedEntries.find { it.id == entryId }
                        val rId = entry?.remoteId
                        (activeRemoteMedicationTakenLogs + medicationTakenLogs).filter { log ->
                            log.date == dateStr && (log.medicationEntryId == entryId || (rId != null && log.medicationEntryId == rId))
                        }.forEach { log ->
                            if (selectedChildUid != null || syncViewModel?.currentUid?.value != null) {
                                syncViewModel?.deleteMedicationTakenLogRemote(log.id, if (selectedChildUid != null) selectedChildUid else entry?.targetUid)
                            } else {
                                viewModel.unmarkRemoteEntryTakenToday(log.medicationEntryId, log.id)
                            }
                        }
                    },
                    onEdit        = onEdit,
                    onDelete      = onDelete,
                    lang          = lang
                )
            }
        }
    }
}

@Composable
fun MedicationDayContent(
    dateStr:       String,
    entries:       List<MedicationEntry>,
    medications:   Map<Long, MedicationRecord>,
    localEntryIds: Set<Long>,
    takenEntryIds: Set<Long>,
    onMarkTaken:   (Long) -> Unit,
    onUnmarkTaken: (Long) -> Unit,
    onEdit:        (MedicationEntry) -> Unit,
    onDelete:      (MedicationEntry) -> Unit,
    lang:          AppLanguage
) {
    var confirmDeleteEntry by remember { mutableStateOf<MedicationEntry?>(null) }

    confirmDeleteEntry?.let { entryToDelete ->
        val record = medications[entryToDelete.medicationId]
        val displayName = record?.let { AppStrings.translateMedicationName(it.name, lang, it.isCustom) }
            ?: AppStrings.get("med.unknown", lang)
        AlertDialog(
            onDismissRequest = { confirmDeleteEntry = null },
            title            = { Text(AppStrings.get("med.delete_course_title", lang)) },
            text             = {
                Text(
                    "$displayName\n" + buildString {
                        append(DateUtils.isoToDisplay(entryToDelete.startDate))
                        if (entryToDelete.endDate != null) append(" – ${DateUtils.isoToDisplay(entryToDelete.endDate)}")
                    }
                )
            },
            confirmButton    = {
                Button(
                    onClick = {
                        onDelete(entryToDelete)
                        confirmDeleteEntry = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(AppStrings.get("action.delete", lang)) }
            },
            dismissButton    = {
                TextButton(onClick = { confirmDeleteEntry = null }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }

    Column(
        modifier            = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = DateUtils.isoToDisplay(dateStr),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        if (entries.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().height(100.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text  = AppStrings.get("med.no_medications", lang),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                )
            }
        } else {
            entries.forEach { entry ->
                val record = medications[entry.medicationId]
                val color  = record?.let { medicationCategoryColor(it.category, it.name) } ?: MedicationGrey
                val displayName = record?.let { AppStrings.translateMedicationName(it.name, lang, it.isCustom) }
                    ?: AppStrings.get("med.unknown", lang)
                Card(
                    modifier  = Modifier.fillMaxWidth(),
                    shape     = MaterialTheme.shapes.small,
                    colors    = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.08f)),
                    elevation = CardDefaults.cardElevation(0.dp)
                ) {
                    Row(
                        modifier              = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(text = record?.icon?.ifEmpty { "💊" } ?: "💊", fontSize = 18.sp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text       = displayName,
                                style      = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            val dateRange = buildString {
                                append(DateUtils.isoToDisplay(entry.startDate))
                                if (entry.endDate != null) append(" – ${DateUtils.isoToDisplay(entry.endDate)}")
                                else if (entry.status == MedicationStatus.ACTIVE) append(" –")
                            }
                            Text(
                                text  = dateRange,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(color.copy(alpha = 0.20f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text  = entry.status.label(lang),
                                style = MaterialTheme.typography.labelSmall,
                                color = color,
                                fontSize = 9.sp
                            )
                        }
                        IconButton(
                            onClick  = { confirmDeleteEntry = entry },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector        = Icons.Default.Delete,
                                contentDescription = AppStrings.get("action.delete", lang),
                                modifier           = Modifier.size(16.dp),
                                tint               = MaterialTheme.colorScheme.error.copy(alpha = 0.70f)
                            )
                        }
                        IconButton(
                            onClick  = { onEdit(entry) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector        = Icons.Default.ChevronRight,
                                contentDescription = AppStrings.get("action.edit", lang),
                                modifier           = Modifier.size(16.dp),
                                tint               = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                            )
                        }
                    }

                    val isTaken = entry.id in takenEntryIds
                    Row(
                        modifier              = Modifier
                            .fillMaxWidth()
                            .padding(start = 42.dp, bottom = 8.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isTaken) {
                            Text(
                                text  = AppStrings.get("med.taken", lang),
                                style = MaterialTheme.typography.labelSmall,
                                color = color.copy(alpha = 0.70f)
                            )
                            TextButton(
                                onClick        = { onUnmarkTaken(entry.id) },
                                contentPadding = PaddingValues(
                                    horizontal = 6.dp, vertical = 0.dp
                                )
                            ) {
                                Text(
                                    text  = AppStrings.get("med.undo_taken", lang),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                                )
                            }
                        } else {
                            Button(
                                onClick        = { onMarkTaken(entry.id) },
                                modifier       = Modifier.height(28.dp),
                                contentPadding = PaddingValues(
                                    horizontal = 10.dp, vertical = 2.dp
                                ),
                                colors         = ButtonDefaults.buttonColors(
                                    containerColor = color.copy(alpha = 0.15f),
                                    contentColor   = color
                                )
                            ) {
                                Text(
                                    text  = AppStrings.get("med.mark_taken", lang),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedicationTakenLogManagementOverlay(
    entries:                        List<MedicationEntry>,
    medications:                    List<MedicationRecord>,
    calendarState:                  CalendarUiState,
    localEntryIds:                  Set<Long>,
    viewModel:                      CalendarViewModel,
    syncViewModel:                  SyncViewModel?,
    activeTargetUid:                String?,
    selectedChildUid:               String?,
    childMedicationTakenLogs:       List<MedicationTakenLog>,
    remoteOwnMedicationTakenLogs:   List<MedicationTakenLog>,
    onEntryDelete:                  (MedicationEntry) -> Unit,
    onDismiss:                      () -> Unit
) {
    val lang = LocalAppLanguage.current
    val medMap = medications.associateBy { it.id }

    val manageableEntries = entries

    var selectedEntryId by rememberSaveable {
        mutableStateOf(manageableEntries.firstOrNull()?.id)
    }

    val initYear  = if (calendarState is CalendarUiState.Ready) calendarState.year
                    else java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
    val initMonth = if (calendarState is CalendarUiState.Ready) calendarState.month
                    else java.util.Calendar.getInstance().get(java.util.Calendar.MONTH) + 1
    var overlayYear  by rememberSaveable { mutableStateOf(initYear) }
    var overlayMonth by rememberSaveable { mutableStateOf(initMonth) }

    val overlayMonthStr = overlayMonth.toString().padStart(2, '0')
    val lastDayOfMonth  = java.util.Calendar.getInstance()
        .apply { set(overlayYear, overlayMonth - 1, 1) }
        .getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
    val monthStart = "$overlayYear-$overlayMonthStr-01"
    val monthEnd   = "$overlayYear-$overlayMonthStr-${lastDayOfMonth.toString().padStart(2, '0')}"

    val monthLabel = DateUtils.formatMonthLabel(overlayYear, overlayMonth, lang)

    val todayStr = java.util.Calendar.getInstance().let { c ->
        "${c.get(java.util.Calendar.YEAR)}-" +
        "${(c.get(java.util.Calendar.MONTH) + 1).toString().padStart(2, '0')}-" +
        "${c.get(java.util.Calendar.DAY_OF_MONTH).toString().padStart(2, '0')}"
    }
    val overlayDays = remember(overlayYear, overlayMonth) {
        val cal = java.util.Calendar.getInstance().apply { set(overlayYear, overlayMonth - 1, 1) }
        val firstDow    = cal.get(java.util.Calendar.DAY_OF_WEEK)
        val startOffset = (firstDow + 5) % 7
        val daysInMonth = cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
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
        childMedicationTakenLogs, remoteOwnMedicationTakenLogs, manageableEntries
    ) {
        val entryId = selectedEntryId
        if (entryId != null) {
            val entry = manageableEntries.find { it.id == entryId }
            val rId   = entry?.remoteId
            
            takenLogs = if (entryId in localEntryIds) {
                val localLogs = viewModel.loadTakenLogsForEntryInRange(entryId, monthStart, monthEnd)
                val remoteLogs = (childMedicationTakenLogs + remoteOwnMedicationTakenLogs)
                    .filter { (it.medicationEntryId == entryId || (rId != null && it.medicationEntryId == rId)) && it.date >= monthStart && it.date <= monthEnd }
                (localLogs + remoteLogs).distinctBy { it.date }
            } else {
                (childMedicationTakenLogs + remoteOwnMedicationTakenLogs)
                    .filter { (it.medicationEntryId == entryId || (rId != null && it.medicationEntryId == rId)) && it.date >= monthStart && it.date <= monthEnd }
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
                        val entry = entries.find { it.id == entryId }
                        val rId = entry?.remoteId
                        val target = selectedChildUid ?: activeTargetUid

                        if (entryId in localEntryIds) {
                            viewModel.deleteAllTakenLogsInRange(entryId, monthStart, monthEnd)
                        }
                        
                        if (syncViewModel != null) {
                            (childMedicationTakenLogs + remoteOwnMedicationTakenLogs)
                                .filter { (it.medicationEntryId == entryId || (rId != null && it.medicationEntryId == rId)) && it.date >= monthStart && it.date <= monthEnd }
                                .forEach { log -> syncViewModel.deleteMedicationTakenLogRemote(log.id, target) }
                        }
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
                            if (entryId in localEntryIds) {
                                overlayDays.filter { !it.isPadding }.forEach { day ->
                                    if (day.dateStr !in takenDates) {
                                        viewModel.markMedicationTaken(entryId, day.dateStr)
                                    }
                                }
                            } else if (syncViewModel != null) {
                                val target = selectedChildUid ?: syncViewModel.currentUid.value
                                val entry = entries.find { it.id == entryId }
                                val rId = entry?.remoteId
                                overlayDays.filter { !it.isPadding }.forEachIndexed { index, day ->
                                    if (day.dateStr !in takenDates) {
                                        val log = MedicationTakenLog(
                                            id                = System.currentTimeMillis() + index,
                                            medicationEntryId = rId ?: entryId,
                                            date              = day.dateStr,
                                            takenByUid        = syncViewModel.currentUid.value
                                        )
                                        syncViewModel.uploadMedicationTakenLog(log, target)
                                    }
                                }
                            }
                            reloadTrigger++
                        }
                    ) { Text(AppStrings.get("analysis.select_all", lang), style = MaterialTheme.typography.labelMedium) }
                    TextButton(
                        onClick = {
                            val entryId = selectedEntryId ?: return@TextButton
                            val entry = entries.find { it.id == entryId }
                            val rId = entry?.remoteId
                            val target = selectedChildUid ?: syncViewModel?.currentUid?.value

                            if (entryId in localEntryIds) {
                                overlayDays.filter { !it.isPadding && it.dateStr in takenDates }.forEach { day ->
                                    viewModel.unmarkMedicationTaken(entryId, day.dateStr)
                                }
                            }
                            
                            if (syncViewModel != null) {
                                overlayDays.filter { !it.isPadding && it.dateStr in takenDates }.forEach { day ->
                                    (childMedicationTakenLogs + remoteOwnMedicationTakenLogs)
                                        .filter { (it.medicationEntryId == entryId || (rId != null && it.medicationEntryId == rId)) && it.date == day.dateStr }
                                        .forEach { log -> syncViewModel.deleteMedicationTakenLogRemote(log.id, target) }
                                }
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
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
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
                                                val entry   = entries.find { it.id == entryId }
                                                val rId     = entry?.remoteId
                                                val target = selectedChildUid ?: syncViewModel?.currentUid?.value

                                                if (isTaken) {
                                                    if (entryId in localEntryIds) {
                                                        viewModel.unmarkMedicationTaken(entryId, day.dateStr)
                                                    }
                                                    (childMedicationTakenLogs + remoteOwnMedicationTakenLogs)
                                                        .filter { (it.medicationEntryId == entryId || (rId != null && it.medicationEntryId == rId)) && it.date == day.dateStr }
                                                        .forEach { log ->
                                                            if (selectedChildUid != null || syncViewModel?.currentUid?.value != null) {
                                                                syncViewModel?.deleteMedicationTakenLogRemote(log.id, target)
                                                            } else {
                                                                viewModel.unmarkRemoteEntryTakenToday(log.medicationEntryId, log.id)
                                                            }
                                                        }
                                                } else {
                                                    if (entryId in localEntryIds) {
                                                        viewModel.markMedicationTaken(entryId, day.dateStr)
                                                    } else if (syncViewModel != null) {
                                                        val log = MedicationTakenLog(
                                                            id                = System.currentTimeMillis(),
                                                            medicationEntryId = rId ?: entryId,
                                                            date              = day.dateStr,
                                                            takenByUid        = syncViewModel.currentUid.value
                                                        )
                                                        syncViewModel.uploadMedicationTakenLog(log, target)
                                                    }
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
