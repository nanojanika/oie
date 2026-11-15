package ee.nano.ui.diary

import ee.nano.domain.model.statusOn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ee.nano.ui.common.ClearWhenTurnedReadOnly
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.ui.common.LanguageSwitcher
import ee.nano.ui.common.MIN_TOUCH_TARGET
import ee.nano.ui.common.describedByParent
import ee.nano.ui.theme.AppIcons
import ee.nano.ui.theme.MedicationGrey
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.sheetContainer
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.labelTiny
import ee.nano.ui.theme.Spacing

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
    selectedChildUid: String?,
    onMarkTaken: (Long, String) -> Unit,
    onUnmarkTaken: (Long, Long, String) -> Unit,
    onEdit:         (Long?, String?) -> Unit,
    onDelete:       (MedicationEntry) -> Unit,
    onLanguageChanged: (AppLanguage) -> Unit,
    onDismiss:      () -> Unit,
    today:          String,
    readOnly:       Boolean = false,
    onAddMedication: ((String) -> Unit)? = null
) {
    val lang = LocalAppLanguage.current
    val sheetState = rememberModalBottomSheetState()

    val dates = remember(allDates, initialDate) {
        (if (initialDate == null || initialDate in allDates) allDates else (allDates + initialDate).sorted()).distinct()
    }
    val initialPage = remember(dates, initialDate) { dates.indexOf(initialDate).coerceAtLeast(0) }
    val pagerState = rememberPagerState(initialPage = initialPage) { dates.size }
    var shownDate by rememberSaveable { mutableStateOf(initialDate) }
    var shownDateFound by remember { mutableStateOf(false) }
    LaunchedEffect(dates) {
        val shown = shownDate
        var page = if (shown == null) -1 else dates.indexOf(shown)
        if (page < 0 && shown != null) {
            if (!shownDateFound) return@LaunchedEffect
            page = dates.indexOfFirst { it > shown }.takeIf { it >= 0 } ?: dates.lastIndex
        }
        shownDateFound = true
        if (page >= 0 && page != pagerState.currentPage) pagerState.scrollToPage(page)
        snapshotFlow { pagerState.currentPage }.collect { current -> dates.getOrNull(current)?.let { shownDate = it } }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.sheetContainer,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg)) {
                LanguageSwitcher(
                    onLanguageChanged = onLanguageChanged,
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                key = { index -> dates.getOrElse(index) { "page-$index" } }
            ) { page ->
                val dateStr = dates[page]
                val entriesOnDay = mergedEntries.filter { it.isActiveOnDate(dateStr) }

                val localTakenLogs = medicationTakenLogs.filter { it.date == dateStr }
                val localTakenIds = localTakenLogs.map { it.medicationEntryId }.toSet()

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
                    onMarkTaken   = { entryId: Long ->
                        onMarkTaken(entryId, dateStr)
                    },
                    onUnmarkTaken = { entryId: Long ->
                        val logId = (localTakenLogs + activeRemoteMedicationTakenLogs).find {
                            it.date == dateStr && it.medicationEntryId == entryId
                        }?.id ?: 0L
                        onUnmarkTaken(entryId, logId, dateStr)
                    },
                    onEdit   = { entry: MedicationEntry -> onEdit(entry.id, entry.targetUid) },
                    onDelete = onDelete,
                    lang     = lang,
                    today    = today,
                    readOnly = readOnly,
                    onAdd    = onAddMedication?.let { add -> { add(dateStr) } }
                )
            }
            Spacer(modifier = Modifier.height(Spacing.xxl))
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
    lang:          AppLanguage,
    today:         String,
    modifier:      Modifier = Modifier,
    readOnly:      Boolean = false,
    onAdd:         (() -> Unit)? = null
) {
    var confirmDeleteEntryId by rememberSaveable { mutableStateOf<Long?>(null) }
    val confirmDeleteEntry = confirmDeleteEntryId?.let { id -> entries.firstOrNull { it.id == id } }
    ClearWhenTurnedReadOnly(readOnly) { confirmDeleteEntryId = null }

    confirmDeleteEntry?.takeIf { !readOnly }?.let { entryToDelete ->
        val record = medications[entryToDelete.medicationId]
        val displayName = record?.let { AppStrings.translateMedicationName(it.name, lang, it.isCustom) }
            ?: AppStrings.get("med.unknown", lang)
        AlertDialog(
            onDismissRequest = { confirmDeleteEntryId = null },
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
                        confirmDeleteEntryId = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(AppStrings.get("action.delete", lang)) }
            },
            dismissButton    = {
                TextButton(onClick = { confirmDeleteEntryId = null }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }

    Column(
        modifier            = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.xl)
            .padding(bottom = Spacing.xxl),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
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
                val status = entry.statusOn(today)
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
                            .padding(horizontal = 10.dp, vertical = Spacing.sm),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        Text(text = record?.icon?.ifEmpty { "💊" } ?: "💊", fontSize = EmojiSize.Row)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text       = displayName,
                                style      = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            val dateRange = buildString {
                                append(DateUtils.isoToDisplay(entry.startDate))
                                if (entry.endDate != null) append(" – ${DateUtils.isoToDisplay(entry.endDate)}")
                                else if (status == MedicationStatus.ACTIVE) append(" –")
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
                                .padding(horizontal = 6.dp, vertical = Spacing.xxs)
                        ) {
                            Text(
                                text  = status.label(lang),
                                style = MaterialTheme.typography.labelTiny,
                                color = color
                            )
                        }
                        if (!readOnly) {
                            val courseLabel = courseA11yName(displayName, entry, status, lang)
                            IconButton(onClick = { confirmDeleteEntryId = entry.id }) {
                                Icon(
                                    imageVector        = Icons.Default.Delete,
                                    contentDescription = "${AppStrings.get("action.delete", lang)}: $courseLabel",
                                    modifier           = Modifier.size(16.dp),
                                    tint               = MaterialTheme.colorScheme.error.copy(alpha = 0.70f)
                                )
                            }
                            IconButton(onClick = { onEdit(entry) }) {
                                Icon(
                                    imageVector        = AppIcons.ChevronRight,
                                    contentDescription = "${AppStrings.get("action.edit", lang)}: $courseLabel",
                                    modifier           = Modifier.size(16.dp),
                                    tint               = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                                )
                            }
                        }
                    }

                    val isTaken = entry.id in takenEntryIds
                    Row(
                        modifier              = Modifier
                            .fillMaxWidth()
                            .padding(start = 42.dp, bottom = Spacing.sm),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        if (isTaken) {
                            Text(
                                text  = AppStrings.get("med.taken", lang),
                                style = MaterialTheme.typography.labelSmall,
                                color = color.copy(alpha = 0.70f)
                            )
                            if (!readOnly) TextButton(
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
                        } else if (!readOnly) {
                            Button(
                                onClick        = { onMarkTaken(entry.id) },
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
                    if (isTaken) {
                        EntryAuthorLine(
                            LocalDoseTakers.current.takerOf(entry.id, dateStr),
                            Modifier.padding(start = 42.dp, bottom = Spacing.sm)
                        )
                    }
                }
            }
        }

        if (!readOnly && onAdd != null) {
            AddMedicationForDayButton(dateStr = dateStr, lang = lang, onClick = onAdd)
        }
    }
}

@Composable
private fun AddMedicationForDayButton(dateStr: String, lang: AppLanguage, onClick: () -> Unit) {
    val spokenLabel = AppStrings.get("med.add_for_day.a11y", lang).replace("{date}", DateUtils.formatFullDate(dateStr, lang))
    TextButton(
        onClick  = onClick,
        modifier = Modifier
            .heightIn(min = MIN_TOUCH_TARGET)
            .semantics { contentDescription = spokenLabel }
    ) {
        Text(
            text     = AppStrings.get("med.add_for_day", lang),
            style    = MaterialTheme.typography.labelMedium,
            modifier = Modifier.describedByParent()
        )
    }
}
