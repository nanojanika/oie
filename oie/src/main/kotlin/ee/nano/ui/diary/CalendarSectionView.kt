package ee.nano.ui.diary

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Pending
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.SymptomMark
import ee.nano.sync.SyncViewModel
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.CompactSharedContextSummary
import ee.nano.ui.common.SharedContextExpandedControls
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.ui.common.rememberOpeningCounter
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarSectionView(
    state: CalendarSectionState,
    actions: CalendarSectionActions
) {
    val isLandscape = rememberIsLandscape()
    val lang = LocalAppLanguage.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Column(modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection)) {

        AdaptiveTopBar(
            title = AppStrings.get("calendar.title", lang),
            isLandscape = isLandscape,
            centerContent = {
                CompactSharedContextSummary(
                    selectedContext = state.selectedContext,
                    profile = state.activeProfile,
                    linkedChildren = state.linkedChildren,
                    dependents = state.dependents,
                    showPlace = true,
                    showPeriod = false,
                    onExpandControls = { actions.onUpdateHeader(true) }
                )
            },
            actions = {
                IconButton(onClick = { actions.onUpdateHeader(!state.headerExpanded) }) {
                    Icon(
                        imageVector = if (state.headerExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (state.headerExpanded) AppStrings.get("calendar.collapse_header", lang)
                        else AppStrings.get("calendar.expand_header", lang)
                    )
                }
            },
            scrollBehavior = scrollBehavior,
            onLanguageChanged = actions.onLanguageChanged
        )

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                TabRow(
                    selectedTabIndex = DiarySubTab.entries.indexOf(state.activeSubTab),
                    containerColor   = MaterialTheme.colorScheme.surface
                ) {
                    DiarySubTab.entries.forEach { tab ->
                        Tab(
                            selected = tab == state.activeSubTab,
                            onClick  = { actions.onSubTabChanged(tab) },
                            modifier = if (isLandscape) Modifier.height(32.dp) else Modifier,
                            text     = {
                                Text(
                                    text     = tab.label(lang),
                                    style    = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }

                if (state.isInactive) {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Pending, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Text(
                                text = diaryReadOnlyMessage(state.readOnlyReason, lang),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                if (state.writeRejected) {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Text(
                                text = AppStrings.get("sync.write_rejected", lang),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = actions.onDismissWriteRejected) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = AppStrings.get("action.close", lang),
                                    tint = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = state.headerExpanded,
                    enter   = expandVertically() + fadeIn(),
                    exit    = shrinkVertically() + fadeOut()
                ) {
                    SharedContextExpandedControls(
                        selectedContext = state.selectedContext,
                        profile = state.activeProfile,
                        linkedChildren = state.linkedChildren,
                        dependents = state.dependents,
                        onPersonTargetChanged = actions.onPersonTargetChanged,
                        onDateRangePresetChanged = actions.onDateRangePresetChanged,
                        onSharedDateRangeChanged = actions.onSharedDateRangeChanged,
                        onSelectedStationChanged = actions.onSelectedStationChanged,
                        isLandscape = isLandscape,
                        showPlace = true,
                        showDateRange = false
                    )
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (state.activeSubTab) {
                        DiarySubTab.SYMPTOM -> {
                            SymptomMarkCalendar(
                                state = state,
                                actions = actions
                            )
                        }

                        DiarySubTab.ALLERGY -> {
                            when (val calendarState = state.calendarState) {
                                is CalendarUiState.Loading -> Box(
                                    modifier         = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                }

                                is CalendarUiState.Ready -> Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(if (isLandscape) 8.dp else 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CalendarGrid(
                                        state            = calendarState,
                                        showOwnData      = state.showOwnData,
                                        extraDiaryDates  = state.activeRemoteDiaryDates,
                                        extraSymptomIcons = state.activeRemoteSymptomIconsByDate,
                                        extraQuickMarks  = state.activeRemoteQuickMarksByDate,
                                        onPrev           = { actions.onNavigateMonth(-1) },
                                        onNext           = { actions.onNavigateMonth(1) },
                                        onDayTap         = { actions.onDayTap(it) },
                                        onMonthSelected  = { y, m -> actions.onNavigateToMonth(y, m) }
                                    )

                                    Spacer(Modifier.height(8.dp))
                                    CalendarLegend()
                                    SymptomCatalogSection(
                                        symptoms = state.allSymptoms,
                                        onAdd = actions.onAddCustomSymptom,
                                        onUpdate = actions.onUpdateSymptomRecord,
                                        onDelete = actions.onDeleteSymptomRecord,
                                        readOnly = state.isInactive
                                    )
                                }
                            }
                        }

                        DiarySubTab.MEDICATION -> {
                            Box(modifier = Modifier.fillMaxSize()) {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    when (val calendarState = state.calendarState) {
                                        is CalendarUiState.Loading -> Box(
                                            modifier         = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                        }

                                        is CalendarUiState.Ready -> Column(
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .verticalScroll(rememberScrollState())
                                                    .padding(if (isLandscape) 8.dp else 16.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                MedicationCalendarGrid(
                                                    state                = calendarState,
                                                    extraMedicationEntries = state.mergedEntries.filter { it.id !in state.localEntryIds },
                                                    extraMedicationRecords = state.mergedRemoteRecordMap,
                                                    onPrev          = { actions.onNavigateMonth(-1) },
                                                    onNext          = { actions.onNavigateMonth(1) },
                                                    onDayTap        = { actions.onDayMedicationsTap(it) },
                                                    onMonthSelected = { y, m -> actions.onNavigateToMonth(y, m) }
                                                )
                                                Spacer(Modifier.height(8.dp))
                                                MedicationCalendarLegend()
                                                Spacer(Modifier.height(8.dp))
                                                MedicationListSection(
                                                    entries        = state.mergedEntries,
                                                    medications    = state.mergedMedications,
                                                    onEdit         = { actions.onEditMedicationEntry(it.id, it.targetUid) },
                                                    onDelete       = { actions.onDeleteMedicationEntry(it) },
                                                    onAdd          = { actions.onAddMedicationEntry() },
                                                    takenToday     = state.mergedTakenIds,
                                                    onMarkTaken    = { actions.onMarkMedicationTaken(it) },
                                                    onUnmarkTaken  = { actions.onUnmarkMedicationTaken(it) },
                                                    onManageTakenLogs = if (state.isInactive) null
                                                                        else actions.onManageTakenLogsTap,
                                                    readOnly       = state.isInactive
                                                )
                                                MedicationCatalogSection(
                                                    medications = state.mergedMedications,
                                                    onAdd = actions.onAddCustomMedication,
                                                    onUpdate = actions.onUpdateMedicationRecord,
                                                    onDelete = actions.onDeleteMedicationRecord,
                                                    readOnly = state.isInactive
                                                )
                                                Spacer(Modifier.height(8.dp))
                                            }
                                        }
                                    }
                                }

                                if (state.showManageTakenLogs && !state.isInactive) {
                                    MedicationTakenLogManagementOverlay(
                                        entries                      = state.mergedEntries,
                                        medications                  = state.mergedMedications,
                                        calendarState                = state.calendarState,
                                        localEntryIds                = state.localEntryIds,
                                        activeTargetUid              = state.activeTargetUid,
                                        selectedChildUid             = state.selectedChildUid,
                                        activeRemoteMedicationTakenLogs = state.activeRemoteMedicationTakenLogs,
                                        onMarkTaken                  = actions.onMarkMedicationTakenOnDate,
                                        onUnmarkTaken                = actions.onUnmarkMedicationTakenOnDate,
                                        onEntryDelete                = { actions.onDeleteMedicationEntry(it) },
                                        onDismiss                    = { actions.onDismissManageTakenLogs() },
                                        onDeleteAllLogsInRange       = actions.onDeleteAllTakenLogsInRange,
                                        onLoadTakenLogsForEntryInRange = actions.onLoadTakenLogsForEntryInRange
                                    )
                                }

                                if (state.showMedicationPicker && !state.isInactive) {
                                    Dialog(
                                        onDismissRequest = { actions.onDismissMedicationPicker() },
                                        properties = DialogProperties(usePlatformDefaultWidth = false)
                                    ) {
                                        MedicationPickerSheet(
                                            medications    = state.mergedMedications,
                                            initialEntry   = state.editingEntryId?.let { id -> state.mergedEntries.find { it.id == id } },
                                            initialDate    = state.selectedDateForEntry,
                                            targetPersonName = state.activeTargetName ?: "",
                                            onSave         = { actions.onSaveMedicationEntry(it) },
                                            onDelete       = { actions.onDeleteMedicationEntry(it) },
                                            onAddCustomMedication = { actions.onAddCustomMedication(it) },
                                            onDismiss      = { actions.onDismissMedicationPicker() }
                                        )
                                    }
                                }

                                if (state.showDayMedicationsDialog && state.selectedDateStr != null) {
                                        MedicationDayBottomSheet(
                                            allDates = state.allMedicationDates,
                                            initialDate = state.selectedDateStr,
                                            mergedEntries = state.mergedEntries,
                                            medications = state.mergedRemoteRecordMap,
                                            localEntryIds = state.localEntryIds,
                                            medicationTakenLogs = state.medicationTakenLogs,
                                            activeRemoteMedicationTakenLogs = state.activeRemoteMedicationTakenLogs,
                                            selectedChildUid = state.selectedChildUid,
                                            onMarkTaken = actions.onMarkMedicationTakenOnDate,
                                            onUnmarkTaken = actions.onUnmarkMedicationTakenOnDate,
                                            onEdit = actions.onEditMedicationEntry,
                                            onDelete = { actions.onDeleteMedicationEntry(it) },
                                            onLanguageChanged = actions.onLanguageChanged,
                                            onDismiss = { actions.onDismissDayMedications() },
                                            readOnly = state.isInactive
                                        )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val sheetOpening = rememberOpeningCounter().sessionFor(isOpen = state.selectedDay != null)
    state.selectedDay?.let { data -> key(sheetOpening, state.activeTargetUid) {
        DiaryEntrySheet(
            initialData = data,
            allSymptoms = state.allSymptoms + data.syncedSymptomRecords,
            customIcons = state.customIcons,
            onSave = actions.onSaveDiaryEntry,
            onDelete = actions.onDeleteDiaryEntry,
            onQuickMarkInserted = actions.onQuickMarkInserted,
            onQuickMarkDeleted = actions.onQuickMarkDeleted,
            onQuickMarkUpdated = actions.onQuickMarkUpdated,
            onAddCustomSymptom = actions.onAddCustomSymptom,
            onAddCustomIcon = actions.onAddCustomIcon,
            onUpdateSymptomRecord = actions.onUpdateSymptomRecord,
            onDeleteSymptomRecord = actions.onDeleteSymptomRecord,
            onDismiss   = { actions.onDismissDiarySheet() },
            readOnlyMessage = if (state.isInactive) diaryReadOnlyMessage(state.readOnlyReason, lang) else null
        )
    } }
}

internal fun diaryReadOnlyMessage(reason: DiaryReadOnlyReason, lang: AppLanguage): String = when (reason) {
    is DiaryReadOnlyReason.ChildInactive -> AppStrings.get("calendar.child_inactive_msg", lang)
        .replace("{name}", reason.childName.ifBlank { AppStrings.get("setup.role.child", lang) })
    DiaryReadOnlyReason.ChildLoading -> AppStrings.get("calendar.child_loading_msg", lang)
    DiaryReadOnlyReason.ChildNotLinked -> AppStrings.get("calendar.child_not_linked_msg", lang)
    DiaryReadOnlyReason.OwnAccountInactive, DiaryReadOnlyReason.None ->
        AppStrings.get("settings.account.inactive_msg", lang)
}
