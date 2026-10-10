package ee.nano.ui.diary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.sync.SyncViewModel
import ee.nano.util.AppLanguage

@Composable
fun CalendarRoute(
    viewModel:     CalendarViewModel,
    syncViewModel: SyncViewModel,
    activeSubTab:  DiarySubTab,
    onSubTabChanged: (DiarySubTab) -> Unit,
    onLanguageChanged: (AppLanguage) -> Unit
) {
    var showMedicationPicker    by rememberSaveable { mutableStateOf(false) }
    var editingEntryId          by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedDateForEntry    by rememberSaveable { mutableStateOf<String?>(null) }
    var showDayMedicationsDialog by rememberSaveable { mutableStateOf(false) }
    var selectedDateStr         by rememberSaveable { mutableStateOf<String?>(null) }
    var showManageTakenLogs     by rememberSaveable { mutableStateOf(false) }

    val uiState by remember(viewModel) { viewModel.refreshUiState() }.collectAsStateWithLifecycle()
    val state = uiState.copy(
        activeSubTab = activeSubTab,
        showMedicationPicker = showMedicationPicker,
        editingEntryId = editingEntryId,
        selectedDateForEntry = selectedDateForEntry,
        showDayMedicationsDialog = showDayMedicationsDialog,
        selectedDateStr = selectedDateStr,
        showManageTakenLogs = showManageTakenLogs
    )

    LaunchedEffect(showDayMedicationsDialog, showManageTakenLogs) {
        viewModel.setTakenLogsShown(showDayMedicationsDialog || showManageTakenLogs)
    }

    val actions = rememberCalendarSectionActions(
        viewModel = viewModel,
        syncViewModel = syncViewModel,
        state = state,
        onLanguageChanged = onLanguageChanged,
        onSubTabChanged = onSubTabChanged,
        onUpdateHeader = viewModel::setHeaderExpanded,
        setShowMedicationPicker = { showMedicationPicker = it },
        setEditingEntryId = { editingEntryId = it },
        setSelectedDateForEntry = { selectedDateForEntry = it },
        setShowDayMedicationsDialog = { showDayMedicationsDialog = it },
        setSelectedDateStr = { selectedDateStr = it },
        setShowManageTakenLogs = { showManageTakenLogs = it }
    )

    val sheetsStale = closeStaleDiarySheets(state) {
        showMedicationPicker = false
        editingEntryId = null
        selectedDateForEntry = null
        showDayMedicationsDialog = false
        showManageTakenLogs = false
        viewModel.dismissDay()
    }

    CalendarSectionView(
        state = if (sheetsStale) state.withoutSheets() else state,
        actions = actions
    )
}

@Composable
fun rememberCalendarSectionActions(
    viewModel: CalendarViewModel,
    syncViewModel: SyncViewModel?,
    state: CalendarSectionState,
    onLanguageChanged: (AppLanguage) -> Unit,
    onSubTabChanged: (DiarySubTab) -> Unit,
    onUpdateHeader: (Boolean) -> Unit,
    setShowMedicationPicker: (Boolean) -> Unit,
    setEditingEntryId: (Long?) -> Unit,
    setSelectedDateForEntry: (String?) -> Unit,
    setShowDayMedicationsDialog: (Boolean) -> Unit,
    setSelectedDateStr: (String?) -> Unit,
    setShowManageTakenLogs: (Boolean) -> Unit
): CalendarSectionActions = buildCalendarSectionActions(
    viewModel = viewModel,
    syncViewModel = syncViewModel,
    state = state,
    onLanguageChanged = onLanguageChanged,
    onSubTabChanged = onSubTabChanged,
    onUpdateHeader = onUpdateHeader,
    setShowMedicationPicker = setShowMedicationPicker,
    setEditingEntryId = setEditingEntryId,
    setSelectedDateForEntry = setSelectedDateForEntry,
    setShowDayMedicationsDialog = setShowDayMedicationsDialog,
    setSelectedDateStr = setSelectedDateStr,
    setShowManageTakenLogs = setShowManageTakenLogs
)

internal fun buildCalendarSectionActions(
    viewModel: CalendarViewModel,
    syncViewModel: SyncViewModel?,
    state: CalendarSectionState,
    onLanguageChanged: (AppLanguage) -> Unit,
    onSubTabChanged: (DiarySubTab) -> Unit,
    onUpdateHeader: (Boolean) -> Unit,
    setShowMedicationPicker: (Boolean) -> Unit,
    setEditingEntryId: (Long?) -> Unit,
    setSelectedDateForEntry: (String?) -> Unit,
    setShowDayMedicationsDialog: (Boolean) -> Unit,
    setSelectedDateStr: (String?) -> Unit,
    setShowManageTakenLogs: (Boolean) -> Unit
): CalendarSectionActions {
    return CalendarSectionActions(
        onNavigateMonth = { viewModel.navigateMonth(it) },
        onNavigateToMonth = { y, m -> viewModel.navigateToMonth(y, m) },
        onDayTap = { dateStr ->
            if (!state.isInactive) {
                viewModel.selectDay(dateStr = dateStr, synced = state.syncedDayRows())
            }
        },
        onSubTabChanged = onSubTabChanged,
        onUpdateHeader = onUpdateHeader,
        onSymptomDayTap = { dateStr ->
            if (syncViewModel != null && !state.isInactive) {
                val childUid = state.selectedChildUid
                val depId = state.selectedDependentId
                when {
                    childUid != null -> syncViewModel.toggleChildSymptomMark(childUid, dateStr)
                    depId != null -> syncViewModel.toggleDependentSymptomMark(depId, dateStr)
                    state.useRemoteOwnData -> syncViewModel.deleteOwnRemoteSymptomMarkByDate(dateStr)
                }
            }
        },
        onSymptomDayLongPress = { dateStr, note, stationId, openedMark ->
            if (syncViewModel == null || state.isInactive) {
                false
            } else {
                val childUid = state.selectedChildUid
                val depId = state.selectedDependentId
                val preselected = state.selectedContext.station.id
                val now = System.currentTimeMillis()
                when (resolveSymptomMarkRoute(childUid, depId)) {
                    SymptomMarkRoute.CHILD -> {
                        val uid = requireNotNull(childUid)
                        val live = syncViewModel.childrenSymptomMarks.value[uid]?.find { it.date == dateStr }
                        syncViewModel.updateChildSymptomMark(
                            uid,
                            resolveSymptomMarkForSave(openedMark, live, dateStr, note, stationId, preselected, now)
                        )
                        true
                    }
                    SymptomMarkRoute.DEPENDENT -> {
                        val id = requireNotNull(depId)
                        val live = syncViewModel.dependentSymptomMarks.value[id]?.find { it.date == dateStr }
                        syncViewModel.uploadDependentSymptomMark(
                            id,
                            resolveSymptomMarkForSave(openedMark, live, dateStr, note, stationId, preselected, now)
                        )
                        true
                    }
                    SymptomMarkRoute.NONE -> false
                }
            }
        },
        onToggleSymptomMark = { date, note ->
            if (!state.isInactive) viewModel.toggleSymptomMark(date, note ?: "")
        },
        onUpdateSymptomMarkNote = { date, note, stationId, ref, onApplied ->
            if (state.isInactive) onApplied(false)
            else viewModel.updateSymptomMarkNote(date, note, stationId, ref, onApplied)
        },
        onMarkDay = { date, note ->
            if (!state.isInactive) viewModel.markDay(date, note)
        },
        onRemoveSymptomMark = { date, markId ->
            if (!state.isInactive) viewModel.removeSymptomMark(date, markId)
        },
        onRemoveEntryDayMark = { date, entryId ->
            if (!state.isInactive) viewModel.removeEntryDayMark(date, entryId)
        },
        onUpdateRemoteOwnMark = { mark ->
            val signedIn = !state.isInactive && syncViewModel?.currentUid?.value != null
            signedIn && syncViewModel != null && syncViewModel.onSymptomMarkToggled("", mark, null)
        },
        onMarkMedicationTaken = { entryId ->
            if (!state.isInactive) {
                if (entryId in state.localEntryIds) {
                    viewModel.markMedicationTaken(entryId)
                } else if (state.selectedChildUid != null) {
                    val entry = state.mergedEntries.find { it.id == entryId }
                    val log = MedicationTakenLog(
                        id = System.currentTimeMillis(),
                        medicationEntryId = entry?.remoteId ?: entryId,
                        date = state.currentDay,
                        takenByUid = syncViewModel?.currentUid?.value
                    )
                    syncViewModel?.uploadMedicationTakenLog(log, state.selectedChildUid)
                } else {
                    viewModel.markRemoteEntryTakenToday(entryId, syncViewModel?.currentUid?.value)
                }
            }
        },
        onUnmarkMedicationTaken = { entryId ->
            if (!state.isInactive) {
                if (entryId in state.localEntryIds) {
                    viewModel.unmarkMedicationTaken(entryId)
                }
                val entry = state.mergedEntries.find { it.id == entryId }
                val rId = entry?.remoteId
                state.activeRemoteMedicationTakenLogs.filter { log ->
                    log.date == state.currentDay && (log.medicationEntryId == entryId || (rId != null && log.medicationEntryId == rId))
                }.forEach { log ->
                    if (state.selectedChildUid != null) {
                        syncViewModel?.deleteMedicationTakenLogRemote(log.id, state.selectedChildUid)
                    } else if (state.selectedDependentId != null) {
                        syncViewModel?.deleteMedicationTakenLogRemote(log.id, state.selectedDependentId)
                    } else {
                        viewModel.unmarkRemoteEntryTakenToday(log.medicationEntryId, log.id)
                    }
                }
            }
        },
        onMarkMedicationTakenOnDate = { entryId, date ->
            if (!state.isInactive) {
                if (entryId in state.localEntryIds) {
                    viewModel.markMedicationTaken(entryId, date)
                } else if (state.activeTargetUid != null) {
                    val entry = state.mergedEntries.find { it.id == entryId }
                    val log = MedicationTakenLog(
                        id = System.currentTimeMillis(),
                        medicationEntryId = entry?.remoteId ?: entryId,
                        date = date,
                        takenByUid = syncViewModel?.currentUid?.value
                    )
                    syncViewModel?.uploadMedicationTakenLog(log, state.activeTargetUid)
                } else {
                    viewModel.markRemoteEntryTakenToday(entryId, syncViewModel?.currentUid?.value, date)
                }
            }
        },
        onUnmarkMedicationTakenOnDate = { entryId, logId, date ->
            if (!state.isInactive) {
                if (entryId in state.localEntryIds) {
                    viewModel.unmarkMedicationTaken(entryId, date)
                } else if (state.activeTargetUid != null) {
                    syncViewModel?.deleteMedicationTakenLogRemote(logId, state.activeTargetUid)
                } else {
                    viewModel.unmarkRemoteEntryTakenToday(entryId, logId, date)
                }
            }
        },
        onEditMedicationEntry = { id, target ->
            if (state.isInactive) return@CalendarSectionActions
            setEditingEntryId(id)
            setSelectedDateForEntry(null)
            setShowMedicationPicker(true)
        },
        onDeleteMedicationEntry = { entry ->
            if (state.isInactive) return@CalendarSectionActions
            if (entry.id in state.localEntryIds) {
                viewModel.deleteMedicationEntry(entry)
            } else {
                syncViewModel?.deleteMedicationEntryRemote(entry.remoteId ?: entry.id, entry.targetUid ?: state.activeTargetUid)
                viewModel.deleteMedicationEntryLocal(entry.id)
            }
        },
        onAddMedicationEntry = {
            if (state.isInactive) return@CalendarSectionActions
            setEditingEntryId(null)
            setSelectedDateForEntry(null)
            setShowMedicationPicker(true)
        },
        onSaveMedicationEntry = save@{ entry ->
            if (state.isInactive) {
                setShowMedicationPicker(false)
                setEditingEntryId(null)
                setSelectedDateForEntry(null)
                return@save
            }
            val taggedEntry = entry.copy(targetUid = state.activeTargetUid)
            if (state.editingEntryId != null) {
                if (state.editingEntryId in state.localEntryIds) {
                    viewModel.updateMedicationEntry(taggedEntry)
                } else {
                    val record = state.mergedMedications.find { it.id == entry.medicationId }
                    if (record != null) {
                        syncViewModel?.uploadMedicationEntry(entry.copy(id = state.editingEntryId, targetUid = entry.targetUid), state.activeTargetUid, record)
                    }
                }
            } else {
                viewModel.insertMedicationEntry(taggedEntry, state.mergedMedications.find { it.id == entry.medicationId })
            }
            setShowMedicationPicker(false)
        },
        onAddCustomMedication = { if (!state.isInactive) viewModel.insertMedicationRecord(it) },
        onDismissMedicationPicker = {
            setShowMedicationPicker(false)
            setEditingEntryId(null)
            setSelectedDateForEntry(null)
        },
        onDayMedicationsTap = { dateStr ->
            setSelectedDateStr(dateStr)
            setShowDayMedicationsDialog(true)
        },
        onDismissDayMedications = { setShowDayMedicationsDialog(false) },
        onManageTakenLogsTap = { if (!state.isInactive) setShowManageTakenLogs(true) },
        onDismissManageTakenLogs = { setShowManageTakenLogs(false) },
        onDismissDiarySheet = { viewModel.dismissDay() },
        onLanguageChanged = onLanguageChanged,

        onPersonTargetChanged = { targetId ->
            syncViewModel?.selectExclusivePerson(targetId)
        },
        onDateRangePresetChanged = { preset ->
            syncViewModel?.setDateRangePreset(preset)
        },
        onSharedDateRangeChanged = { start, end, useCustom ->
            syncViewModel?.setSharedDateRange(start, end, useCustom)
        },
        onSelectedStationChanged = { station ->
            syncViewModel?.setSelectedStation(station)
        },

        onAddCustomSymptom = { name, icon -> if (!state.isInactive) viewModel.addCustomSymptom(name, icon) },
        onAddCustomIcon = { icon -> if (!state.isInactive) viewModel.addCustomIcon(icon) },
        onUpdateSymptomRecord = { record -> if (!state.isInactive) viewModel.updateSymptomRecord(record) },
        onDeleteSymptomRecord = { record -> if (!state.isInactive) viewModel.deleteSymptomRecord(record) },
        onUpdateMedicationRecord = { record -> if (!state.isInactive) viewModel.updateMedicationRecord(record) },
        onDeleteMedicationRecord = { record -> if (!state.isInactive) viewModel.deleteMedicationRecord(record) },
        onSaveDiaryEntry = save@{ entry, symptoms, allergens ->
            if (state.isInactive) return@save
            viewModel.saveEntry(
                dateStr = entry.date,
                existingEntry = entry.asExistingEntryOrNull(),
                timeSlot = entry.timeSlot,
                hour = entry.hour,
                overallSeverity = entry.overallSeverity,
                notes = entry.notes,
                selectedSymptoms = symptoms.associate { it.symptomId to it.severity },
                allergens = allergens,
                stationId = entry.stationId,
                syncedSymptomRecords = state.selectedDay?.syncedSymptomRecords.orEmpty()
            )
        },
        onDeleteDiaryEntry = { _ ->
            if (!state.isInactive) state.selectedDay?.existingEntry?.let { viewModel.deleteEntry(it) }
        },
        onQuickMarkInserted = { mark ->
            if (!state.isInactive) viewModel.insertQuickMark(mark.date, mark.timeSlot, mark.hour, mark.icon, mark.stationId)
        },
        onQuickMarkDeleted = { markId ->
            if (!state.isInactive) state.selectedDay?.quickMarks?.find { it.id == markId }?.let { viewModel.deleteQuickMark(it) }
        },
        onQuickMarkUpdated = { mark -> if (!state.isInactive) viewModel.updateQuickMark(mark) },
        currentPersonKey = viewModel::shownPersonKey,
        onDeleteAllTakenLogsInRange = { entryId, start, end ->
            if (!state.isInactive) viewModel.deleteAllTakenLogsInRange(entryId, start, end)
        },
        onLoadTakenLogsForEntryInRange = { entryId, start, end ->
            viewModel.loadTakenLogsForEntryInRange(entryId, start, end)
        },
        onDismissWriteRejected = { syncViewModel?.dismissWriteRejected() }
    )
}
