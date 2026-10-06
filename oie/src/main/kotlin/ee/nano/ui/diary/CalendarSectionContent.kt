package ee.nano.ui.diary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.mergeMedicationLayers
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.UserProfile
import ee.nano.sync.SyncViewModel
import ee.nano.util.AppLanguage
import ee.nano.util.DateUtils

@Composable
fun CalendarSectionContent(
    viewModel:     CalendarViewModel,
    syncViewModel: SyncViewModel? = null,
    initialSubTab: DiarySubTab    = DiarySubTab.SYMPTOM,
    onLanguageChanged: (AppLanguage) -> Unit
) {
    var activeSubTab   by rememberSaveable { mutableStateOf(initialSubTab) }
    var showMedicationPicker    by rememberSaveable { mutableStateOf(false) }
    var editingEntryId          by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedDateForEntry    by rememberSaveable { mutableStateOf<String?>(null) }
    var localHeaderExpanded     by rememberSaveable { mutableStateOf(false) }
    var showDayMedicationsDialog by rememberSaveable { mutableStateOf(false) }
    var selectedDateStr         by rememberSaveable { mutableStateOf<String?>(null) }
    var showManageTakenLogs     by rememberSaveable { mutableStateOf(false) }

    val state = rememberCalendarSectionState(
        viewModel = viewModel,
        syncViewModel = syncViewModel,
        activeSubTab = activeSubTab,
        showMedicationPicker = showMedicationPicker,
        editingEntryId = editingEntryId,
        selectedDateForEntry = selectedDateForEntry,
        localHeaderExpanded = localHeaderExpanded,
        showDayMedicationsDialog = showDayMedicationsDialog,
        selectedDateStr = selectedDateStr,
        showManageTakenLogs = showManageTakenLogs
    )

    val actions = rememberCalendarSectionActions(
        viewModel = viewModel,
        syncViewModel = syncViewModel,
        state = state,
        onLanguageChanged = onLanguageChanged,
        onSubTabChanged = { activeSubTab = it },
        onUpdateHeader = {
            if (syncViewModel != null) syncViewModel.setDiaryHeaderExpanded(it)
            else localHeaderExpanded = it
        },
        setShowMedicationPicker = { showMedicationPicker = it },
        setEditingEntryId = { editingEntryId = it },
        setSelectedDateForEntry = { selectedDateForEntry = it },
        setShowDayMedicationsDialog = { showDayMedicationsDialog = it },
        setSelectedDateStr = { selectedDateStr = it },
        setShowManageTakenLogs = { showManageTakenLogs = it }
    )

    val lastSheetContext = remember { mutableStateOf(state.activeTargetUid to state.readOnlyReason) }
    LaunchedEffect(state.activeTargetUid, state.readOnlyReason) {
        val (previousTarget, previousReason) = lastSheetContext.value
        lastSheetContext.value = state.activeTargetUid to state.readOnlyReason
        if (shouldCloseDiarySheets(previousTarget, previousReason, state.activeTargetUid, state.readOnlyReason)) {
            showMedicationPicker = false
            editingEntryId = null
            selectedDateForEntry = null
            showDayMedicationsDialog = false
            showManageTakenLogs = false
            viewModel.dismissDay()
        }
    }

    CalendarStateMaintenance(viewModel, state)

    CalendarSyncOrchestration(viewModel, syncViewModel, state)

    CalendarSectionView(
        state = state,
        actions = actions
    )
}

@Composable
fun rememberCalendarSectionState(
    viewModel: CalendarViewModel,
    syncViewModel: SyncViewModel?,
    activeSubTab: DiarySubTab,
    showMedicationPicker: Boolean,
    editingEntryId: Long?,
    selectedDateForEntry: String?,
    localHeaderExpanded: Boolean,
    showDayMedicationsDialog: Boolean,
    selectedDateStr: String?,
    showManageTakenLogs: Boolean
): CalendarSectionState {
    val calendarState by viewModel.calendarState.collectAsStateWithLifecycle()
    val selectedDay   by viewModel.selectedDay.collectAsStateWithLifecycle()
    val allSymptoms   by viewModel.allSymptoms.collectAsStateWithLifecycle()

    val allMedications          by viewModel.allMedications.collectAsStateWithLifecycle()
    val allMedicationEntries    by viewModel.allMedicationEntries.collectAsStateWithLifecycle()
    val activeMedicationEntries by viewModel.activeMedicationEntries.collectAsStateWithLifecycle()
    val takenEntryIdsToday      by viewModel.takenEntryIdsToday.collectAsStateWithLifecycle()
    val currentDay              by viewModel.currentDay.collectAsStateWithLifecycle()

    val headerExpanded = syncViewModel?.diaryHeaderExpanded?.collectAsStateWithLifecycle()?.value ?: localHeaderExpanded

    val activeProfile by syncViewModel?.profile?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(UserProfile()) }

    val selectedChildUid = syncViewModel?.let { svm ->
        val selectedUids by svm.selectedChildUids.collectAsStateWithLifecycle()
        selectedUids.firstOrNull()
    }

    val selectedDependentId = syncViewModel?.let { svm ->
        val selectedIds by svm.selectedDependentIds.collectAsStateWithLifecycle()
        selectedIds.firstOrNull()
    }

    val showOwnData = syncViewModel?.let { svm ->
        val show by svm.showOwnData.collectAsStateWithLifecycle()
        show
    } ?: true

    val activeTargetUid   = selectedChildUid ?: selectedDependentId

    val hasLinkedParents: Boolean = syncViewModel?.let { svm ->
        val v by svm.hasLinkedParents.collectAsStateWithLifecycle()
        v
    } ?: false

    val useRemoteOwnData = hasLinkedParents && activeTargetUid == null

    val rawRemoteOwnSymptomMarks: List<SymptomMark> = syncViewModel?.let { svm ->
        val marks by svm.remoteOwnSymptomMarks.collectAsStateWithLifecycle()
        marks
    } ?: emptyList()
    val remoteOwnSymptomDates: Set<String> = if (useRemoteOwnData)
        rawRemoteOwnSymptomMarks.map { it.date }.toSet() else emptySet()

    val rawRemoteOwnDiaryDetails by syncViewModel?.remoteOwnDiaryDetails?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptyList()) }
    val rawRemoteOwnQuickMarks by syncViewModel?.remoteOwnQuickMarks?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptyList()) }
    val rawRemoteOwnMedicationEntries by syncViewModel?.remoteOwnMedicationEntries?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptyList()) }
    val rawRemoteOwnMedicationRecords by syncViewModel?.remoteOwnMedicationRecords?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptyList()) }
    val rawRemoteOwnMedicationTakenLogs by syncViewModel?.remoteOwnMedicationTakenLogs?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptyList()) }

    val childMedicationTakenLogs = syncViewModel?.let { svm ->
        if (selectedChildUid != null) {
            val logsMap by svm.childrenMedicationTakenLogs.collectAsStateWithLifecycle()
            logsMap[selectedChildUid] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val dependentMedicationTakenLogs = syncViewModel?.let { svm ->
        if (selectedDependentId != null) {
            val logsMap by svm.dependentMedicationTakenLogs.collectAsStateWithLifecycle()
            logsMap[selectedDependentId] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val childMedicationRecords = syncViewModel?.let { svm ->
        if (selectedChildUid != null) {
            val recordsMap by svm.childrenMedicationRecords.collectAsStateWithLifecycle()
            recordsMap[selectedChildUid] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val dependentMedicationRecords = syncViewModel?.let { svm ->
        if (selectedDependentId != null) {
            val recordsMap by svm.dependentMedicationRecords.collectAsStateWithLifecycle()
            recordsMap[selectedDependentId] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val childMedicationEntries = syncViewModel?.let { svm ->
        if (selectedChildUid != null) {
            val entriesMap by svm.childrenMedicationEntries.collectAsStateWithLifecycle()
            entriesMap[selectedChildUid] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val dependentMedicationEntries = syncViewModel?.let { svm ->
        if (selectedDependentId != null) {
            val entriesMap by svm.dependentMedicationEntries.collectAsStateWithLifecycle()
            entriesMap[selectedDependentId] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val childrenSymptomMarks by syncViewModel?.childrenSymptomMarks?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptyMap()) }
    val dependentSymptomMarks by syncViewModel?.dependentSymptomMarks?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptyMap()) }
    val childrenDiaryDetails by syncViewModel?.childrenDiaryDetails?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptyMap()) }
    val dependentDiaryDetails by syncViewModel?.dependentDiaryDetails?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptyMap()) }
    val childrenQuickMarks by syncViewModel?.childrenQuickMarks?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptyMap()) }
    val dependentQuickMarks by syncViewModel?.dependentQuickMarks?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptyMap()) }
    val localQuickMarkIds by viewModel.localQuickMarkIds.collectAsStateWithLifecycle()
    val activeRemote = resolveActiveRemoteRecords(
        selectedChildUid = selectedChildUid,
        selectedDependentId = selectedDependentId,
        useRemoteOwnData = useRemoteOwnData,
        childrenSymptomMarks = childrenSymptomMarks,
        dependentSymptomMarks = dependentSymptomMarks,
        childrenDiaryDetails = childrenDiaryDetails,
        dependentDiaryDetails = dependentDiaryDetails,
        childrenQuickMarks = childrenQuickMarks,
        dependentQuickMarks = dependentQuickMarks,
        ownDiaryDetails = rawRemoteOwnDiaryDetails,
        ownQuickMarks = rawRemoteOwnQuickMarks,
        allSymptoms = allSymptoms,
        localQuickMarkIds = localQuickMarkIds
    )

    val activeRemoteMedicationEntries = when {
        selectedChildUid != null -> childMedicationEntries
        selectedDependentId != null -> dependentMedicationEntries
        useRemoteOwnData         -> rawRemoteOwnMedicationEntries
        else                     -> emptyList()
    }
    val activeRemoteMedicationRecords = when {
        selectedChildUid != null -> childMedicationRecords
        selectedDependentId != null -> dependentMedicationRecords
        useRemoteOwnData         -> rawRemoteOwnMedicationRecords
        else                     -> emptyList()
    }
    val activeRemoteMedicationTakenLogs = when {
        selectedChildUid     != null -> childMedicationTakenLogs
        selectedDependentId != null -> dependentMedicationTakenLogs
        useRemoteOwnData             -> rawRemoteOwnMedicationTakenLogs
        else                         -> emptyList()
    }

    val mergedMedicationLayer = remember(
        activeTargetUid, selectedChildUid, selectedDependentId, showOwnData, allMedicationEntries, allMedications,
        rawRemoteOwnMedicationEntries, rawRemoteOwnMedicationRecords,
        childMedicationEntries, childMedicationRecords,
        dependentMedicationEntries, dependentMedicationRecords
    ) {
        val local = MedicationLayer(allMedicationEntries, allMedications)
        when {
            activeTargetUid == null && showOwnData ->
                mergeMedicationLayers(local, MedicationLayer(rawRemoteOwnMedicationEntries, rawRemoteOwnMedicationRecords))
            selectedChildUid != null ->
                mergeMedicationLayers(local, MedicationLayer(childMedicationEntries, childMedicationRecords))
            selectedDependentId != null ->
                mergeMedicationLayers(local, MedicationLayer(dependentMedicationEntries, dependentMedicationRecords))
            else -> MedicationLayer()
        }
    }
    val mergedEntries = mergedMedicationLayer.entries
    val mergedMedications = mergedMedicationLayer.records
    val mergedRemoteRecordMap = remember(mergedMedications) {
        mergedMedications.associateBy { it.id }
    }
    val localEntryIds = remember(allMedicationEntries) { allMedicationEntries.map { it.id }.toSet() }

    val mergedTakenIds = resolveTakenEntryIds(
        logs = activeRemoteMedicationTakenLogs,
        entries = mergedEntries,
        date = currentDay
    )

    val allMedicationDates = remember(mergedEntries, currentDay) {
        val futureCap = DateUtils.daysAhead(365)
        val pastCap   = DateUtils.daysAgo(365)
        mergedEntries.flatMap { entry ->
            val end   = entry.endDate ?: futureCap
            val start = if (entry.startDate < pastCap) pastCap else entry.startDate
            DateUtils.generateDateSequence(start, end)
                .filter { entry.isActiveOnDate(it) }
                .toList()
        }.distinct().sorted()
    }

    val medicationTakenLogs by produceState(
        initialValue = emptyList<MedicationTakenLog>(),
        key1 = allMedicationDates,
        key2 = showDayMedicationsDialog,
        key3 = showManageTakenLogs
    ) {
        if (allMedicationDates.isNotEmpty() && (showDayMedicationsDialog || showManageTakenLogs)) {
            val start = allMedicationDates.first()
            val end   = allMedicationDates.last()
            value = viewModel.loadTakenLogsInRange(start, end)
        } else {
            value = emptyList()
        }
    }

    val linkedChildren     by syncViewModel?.linkedChildren?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptyList()) }
    val linkedChildrenLoaded = syncViewModel?.linkedChildrenLoaded?.collectAsStateWithLifecycle()?.value ?: true
    val managedDependents  by syncViewModel?.dependents?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptyList()) }
    val activeTargetName = when {
        selectedChildUid    != null -> linkedChildren.find { it.uid == selectedChildUid }?.nickname ?: "..."
        selectedDependentId != null -> managedDependents.find { it.id == selectedDependentId }?.nickname ?: "..."
        else                        -> activeProfile.nickname
    }

    val selectedContext by syncViewModel?.selectedContext?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(
        SelectedAppContext()
    ) }

    val readOnlyReason = resolveDiaryReadOnlyReason(
        activeProfile.isInactive, selectedChildUid, linkedChildren, linkedChildrenLoaded
    )
    val isInactive = readOnlyReason != DiaryReadOnlyReason.None
    val writeRejected = syncViewModel?.writeRejected?.collectAsStateWithLifecycle()?.value ?: false

    val localMarkedDates by viewModel.symptomMarkedDates.collectAsStateWithLifecycle()
    val localMarks       by viewModel.localSymptomMarks.collectAsStateWithLifecycle()
    val localEntryMarkDates by viewModel.localEntryMarkDates.collectAsStateWithLifecycle()
    val customIcons      by viewModel.allCustomIcons.collectAsStateWithLifecycle()

    return CalendarSectionState(
        calendarState = calendarState,
        selectedDay = selectedDay,
        activeSubTab = activeSubTab,
        isInactive = isInactive,
        isSymptomTabReadOnly = isInactive,
        activeTargetUid = activeTargetUid,
        activeTargetName = activeTargetName,
        showOwnData = showOwnData,
        remoteOwnSymptomDates = remoteOwnSymptomDates,
        rawRemoteOwnSymptomMarks = rawRemoteOwnSymptomMarks,
        activeChildSymptomMarks = activeRemote.symptomMarks,
        activeRemoteDiaryDates = activeRemote.diaryDates,
        activeRemoteSymptomIconsByDate = activeRemote.symptomIconsByDate,
        activeRemoteQuickMarksByDate = activeRemote.quickMarksByDate,
        activeRemoteDiaryDetails = activeRemote.diaryDetails,
        activeRemoteQuickMarks = activeRemote.quickMarks,
        activeRemoteMedicationEntries = activeRemoteMedicationEntries,
        activeRemoteMedicationRecords = activeRemoteMedicationRecords,
        activeRemoteMedicationTakenLogs = activeRemoteMedicationTakenLogs,
        mergedEntries = mergedEntries,
        mergedMedications = mergedMedications,
        mergedRemoteRecordMap = mergedRemoteRecordMap,
        localEntryIds = localEntryIds,
        mergedTakenIds = takenEntryIdsToday + mergedTakenIds,
        currentDay = currentDay,
        headerExpanded = headerExpanded,
        useRemoteOwnData = useRemoteOwnData,
        showMedicationPicker = showMedicationPicker,
        editingEntryId = editingEntryId,
        selectedDateForEntry = selectedDateForEntry,
        showDayMedicationsDialog = showDayMedicationsDialog,
        selectedDateStr = selectedDateStr,
        showManageTakenLogs = showManageTakenLogs,
        selectedChildUid = selectedChildUid,
        selectedDependentId = selectedDependentId,
        localMarkedDates = localMarkedDates,
        localMarks = localMarks,
        allMedicationDates = allMedicationDates,
        medicationTakenLogs = medicationTakenLogs,
        allSymptoms = allSymptoms,
        customIcons = customIcons,
        linkedChildren = linkedChildren,
        dependents = managedDependents,
        activeProfile = activeProfile,
        selectedContext = selectedContext,
        readOnlyReason = readOnlyReason,
        writeRejected = writeRejected,
        localEntryMarkDates = localEntryMarkDates
    )
}

internal fun resolveDiaryReadOnlyReason(
    ownInactive: Boolean,
    selectedChildUid: String?,
    linkedChildren: List<LinkedChild>,
    linkedChildrenLoaded: Boolean = true
): DiaryReadOnlyReason {
    if (ownInactive) return DiaryReadOnlyReason.OwnAccountInactive
    if (selectedChildUid == null) return DiaryReadOnlyReason.None
    if (!linkedChildrenLoaded) return DiaryReadOnlyReason.ChildLoading
    val child = linkedChildren.find { it.uid == selectedChildUid } ?: return DiaryReadOnlyReason.ChildNotLinked
    return if (child.isInactive) DiaryReadOnlyReason.ChildInactive(child.nickname)
    else DiaryReadOnlyReason.None
}

internal fun shouldCloseDiarySheets(
    previousTarget: String?,
    previousReason: DiaryReadOnlyReason,
    target: String?,
    reason: DiaryReadOnlyReason
): Boolean =
    previousTarget != target ||
        (reason != DiaryReadOnlyReason.None && reason::class != previousReason::class)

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
                viewModel.selectDay(
                    dateStr = dateStr,
                    synced = SyncedDayRows(
                        ownerUid = state.activeTargetUid,
                        diaryDetails = state.activeRemoteDiaryDetails,
                        quickMarks = state.activeRemoteQuickMarks,
                        medicationEntries = state.activeRemoteMedicationEntries,
                        medicationRecords = state.activeRemoteMedicationRecords
                    )
                )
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
                val preselected = syncViewModel.selectedContext.value.station.id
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
        currentPersonKey = {
            syncViewModel?.let { svm ->
                svm.selectedChildUids.value.firstOrNull() ?: svm.selectedDependentIds.value.firstOrNull()
            }
        },
        onDeleteAllTakenLogsInRange = { entryId, start, end ->
            if (!state.isInactive) viewModel.deleteAllTakenLogsInRange(entryId, start, end)
        },
        onLoadTakenLogsForEntryInRange = { entryId, start, end ->
            viewModel.loadTakenLogsForEntryInRange(entryId, start, end)
        },
        onDismissWriteRejected = { syncViewModel?.dismissWriteRejected() }
    )
}

@Composable
fun CalendarStateMaintenance(
    viewModel: CalendarViewModel,
    state: CalendarSectionState
) {
    LaunchedEffect(state.activeRemoteMedicationEntries, state.activeRemoteMedicationRecords) {
        viewModel.setExternalMedicationData(
            entries = state.activeRemoteMedicationEntries.filter { it.id !in state.localEntryIds },
            records = state.activeRemoteMedicationRecords.filter { it.id !in state.localEntryIds }
        )
    }

    LaunchedEffect(state.activeTargetUid, state.activeTargetName) {
        viewModel.setActiveTargetUid(state.activeTargetUid, state.activeTargetName)
    }
}

@Composable
fun CalendarSyncOrchestration(
    viewModel: CalendarViewModel,
    syncViewModel: SyncViewModel?,
    state: CalendarSectionState
) {
    if (syncViewModel == null) return

    LaunchedEffect(state.selectedContext.station) {
        viewModel.setSelectedStation(state.selectedContext.station)
    }

    val currentTargetUid by rememberUpdatedState(state.activeTargetUid)
    val selectedChildUid by rememberUpdatedState(state.selectedChildUid)
    val selectedDependentId by rememberUpdatedState(state.selectedDependentId)
    val mergedEntries by rememberUpdatedState(state.mergedEntries)

    DisposableEffect(viewModel, syncViewModel) {
        viewModel.onSymptomMarkToggled = { insertedMark, deletedMarkId ->
            syncViewModel.onSymptomMarkToggled(currentTargetUid ?: "", insertedMark, deletedMarkId)
        }
        onDispose { viewModel.onSymptomMarkToggled = null }
    }

    DisposableEffect(viewModel, syncViewModel) {
        viewModel.onMedicationEntryInserted = { entry ->
            val record = viewModel.allMedications.value.find { it.id == entry.medicationId }
            syncViewModel.uploadMedicationEntry(entry, currentTargetUid, record)
        }
        viewModel.onMedicationEntryUpdated = { entry ->
            val record = viewModel.allMedications.value.find { it.id == entry.medicationId }
            syncViewModel.uploadMedicationEntry(entry, currentTargetUid, record)
        }
        viewModel.onMedicationEntryDeleted = { id, targetUid ->
            syncViewModel.deleteMedicationEntryRemote(id, targetUid ?: currentTargetUid)
        }
        viewModel.onMedicationRecordInserted = { record ->
            syncViewModel.uploadMedicationRecord(record, currentTargetUid)
        }
        viewModel.onMedicationRecordUpdated = { record ->
            syncViewModel.uploadMedicationRecord(record, currentTargetUid)
        }
        viewModel.onMedicationRecordDeleted = { id ->
            syncViewModel.deleteMedicationRecordRemote(id, currentTargetUid)
        }
        onDispose {
            viewModel.onMedicationEntryInserted = null
            viewModel.onMedicationEntryUpdated = null
            viewModel.onMedicationEntryDeleted = null
            viewModel.onMedicationRecordInserted = null
            viewModel.onMedicationRecordUpdated = null
            viewModel.onMedicationRecordDeleted = null
        }
    }

    DisposableEffect(viewModel, syncViewModel) {
        viewModel.onDiaryEntrySaved = { entry, symptoms, allergens ->
            val target = if (selectedDependentId == null) selectedChildUid else selectedDependentId
            val symptomIds = symptoms.map { it.symptomId }.toSet()
            val symptomRecords = viewModel.symptomRecordsFor(symptomIds)
            syncViewModel.uploadDiaryEntryFull(entry, symptoms, allergens, symptomRecords, target)
        }
        viewModel.onDiaryEntryDeleted = { entryId ->
            val target = if (selectedDependentId == null) selectedChildUid else selectedDependentId
            syncViewModel.deleteDiaryEntryRemote(entryId, target)
        }
        viewModel.onQuickMarkInserted = { mark ->
            val target = if (selectedDependentId == null) selectedChildUid else selectedDependentId
            syncViewModel.uploadQuickMark(mark, target)
        }
        viewModel.onQuickMarkCorrected = { mark ->
            val target = if (selectedDependentId == null) selectedChildUid else selectedDependentId
            syncViewModel.uploadQuickMarkCorrection(mark, target)
        }
        viewModel.onQuickMarkDeleted = { markId ->
            val target = if (selectedDependentId == null) selectedChildUid else selectedDependentId
            syncViewModel.deleteQuickMarkRemote(markId, target)
        }
        onDispose {
            viewModel.onDiaryEntrySaved = null
            viewModel.onDiaryEntryDeleted = null
            viewModel.onQuickMarkInserted = null
            viewModel.onQuickMarkCorrected = null
            viewModel.onQuickMarkDeleted = null
        }
    }

    DisposableEffect(viewModel, syncViewModel) {
        viewModel.onMedicationTakenToggled = { insertedLog, deletedLogId ->
            if (insertedLog != null) {
                val canonicalEntryId = canonicalMedicationEntryId(
                    insertedLog.medicationEntryId,
                    mergedEntries
                )
                syncViewModel.uploadMedicationTakenLog(
                    insertedLog.copy(
                        medicationEntryId = canonicalEntryId,
                        takenByUid = syncViewModel.currentUid.value
                    ),
                    currentTargetUid
                )
            } else if (deletedLogId != null) {
                syncViewModel.deleteMedicationTakenLogRemote(deletedLogId, currentTargetUid)
            }
        }
        onDispose { viewModel.onMedicationTakenToggled = null }
    }

    DisposableEffect(viewModel, syncViewModel) {
        viewModel.onPendingRemoteCleanup = { syncViewModel.flushPendingRemoteCleanups() }
        onDispose { viewModel.onPendingRemoteCleanup = null }
    }
}
