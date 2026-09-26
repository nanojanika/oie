package ee.nano.ui.diary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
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
    val calendarState by viewModel.calendarState.collectAsState()
    val selectedDay   by viewModel.selectedDay.collectAsState()
    val allSymptoms   by viewModel.allSymptoms.collectAsState()

    val allMedications          by viewModel.allMedications.collectAsState()
    val allMedicationEntries    by viewModel.allMedicationEntries.collectAsState()
    val activeMedicationEntries by viewModel.activeMedicationEntries.collectAsState()
    val takenEntryIdsToday      by viewModel.takenEntryIdsToday.collectAsState()
    val currentDay              by viewModel.currentDay.collectAsState()

    val headerExpanded = syncViewModel?.diaryHeaderExpanded?.collectAsState()?.value ?: localHeaderExpanded

    val activeProfile by syncViewModel?.activeProfile?.collectAsState() ?: remember { mutableStateOf(UserProfile()) }

    val selectedChildUid = syncViewModel?.let { svm ->
        val selectedUids by svm.selectedChildUids.collectAsState()
        selectedUids.firstOrNull()
    }

    val selectedDependentId = syncViewModel?.let { svm ->
        val selectedIds by svm.selectedDependentIds.collectAsState()
        selectedIds.firstOrNull()
    }

    val showOwnData = syncViewModel?.let { svm ->
        val show by svm.showOwnData.collectAsState()
        show
    } ?: true

    val activeTargetUid   = selectedChildUid ?: selectedDependentId

    val childSymptomMarksFull: List<SymptomMark> = syncViewModel?.let { svm ->
        if (selectedChildUid != null) {
            val marks by svm.childrenSymptomMarks.collectAsState()
            marks[selectedChildUid] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val dependentSymptomMarksFull: List<SymptomMark> = syncViewModel?.let { svm ->
        if (selectedDependentId != null) {
            val marks by svm.dependentSymptomMarks.collectAsState()
            marks[selectedDependentId] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val activeChildSymptomMarks: List<SymptomMark> = when {
        selectedChildUid    != null -> childSymptomMarksFull
        selectedDependentId != null -> dependentSymptomMarksFull
        else                        -> emptyList()
    }

    val hasLinkedParents: Boolean = syncViewModel?.let { svm ->
        val v by svm.hasLinkedParents.collectAsState()
        v
    } ?: false

    val isGuestSession: Boolean = syncViewModel?.let { svm ->
        val v by svm.isGuestSession.collectAsState()
        v
    } ?: false

    val useRemoteOwnData = (hasLinkedParents || isGuestSession) && activeTargetUid == null

    val rawRemoteOwnSymptomMarks: List<SymptomMark> = syncViewModel?.let { svm ->
        val marks by svm.remoteOwnSymptomMarks.collectAsState()
        marks
    } ?: emptyList()
    val remoteOwnSymptomDates: Set<String> = if (useRemoteOwnData)
        rawRemoteOwnSymptomMarks.map { it.date }.toSet() else emptySet()

    val rawRemoteOwnDiaryDetails by syncViewModel?.remoteOwnDiaryDetails?.collectAsState() ?: remember { mutableStateOf(emptyList()) }
    val rawRemoteOwnQuickMarks by syncViewModel?.remoteOwnQuickMarks?.collectAsState() ?: remember { mutableStateOf(emptyList()) }
    val rawRemoteOwnMedicationEntries by syncViewModel?.remoteOwnMedicationEntries?.collectAsState() ?: remember { mutableStateOf(emptyList()) }
    val rawRemoteOwnMedicationRecords by syncViewModel?.remoteOwnMedicationRecords?.collectAsState() ?: remember { mutableStateOf(emptyList()) }
    val rawRemoteOwnMedicationTakenLogs by syncViewModel?.remoteOwnMedicationTakenLogs?.collectAsState() ?: remember { mutableStateOf(emptyList()) }

    val childMedicationTakenLogs = syncViewModel?.let { svm ->
        if (selectedChildUid != null) {
            val logsMap by svm.childrenMedicationTakenLogs.collectAsState()
            logsMap[selectedChildUid] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val dependentMedicationTakenLogs = syncViewModel?.let { svm ->
        if (selectedDependentId != null) {
            val logsMap by svm.dependentMedicationTakenLogs.collectAsState()
            logsMap[selectedDependentId] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val childMedicationRecords = syncViewModel?.let { svm ->
        if (selectedChildUid != null) {
            val recordsMap by svm.childrenMedicationRecords.collectAsState()
            recordsMap[selectedChildUid] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val dependentMedicationRecords = syncViewModel?.let { svm ->
        if (selectedDependentId != null) {
            val recordsMap by svm.dependentMedicationRecords.collectAsState()
            recordsMap[selectedDependentId] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val childMedicationEntries = syncViewModel?.let { svm ->
        if (selectedChildUid != null) {
            val entriesMap by svm.childrenMedicationEntries.collectAsState()
            entriesMap[selectedChildUid] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val dependentMedicationEntries = syncViewModel?.let { svm ->
        if (selectedDependentId != null) {
            val entriesMap by svm.dependentMedicationEntries.collectAsState()
            entriesMap[selectedDependentId] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val childDiaryDetails = syncViewModel?.let { svm ->
        if (selectedChildUid != null) {
            val entriesMap by svm.childrenDiaryDetails.collectAsState()
            entriesMap[selectedChildUid] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val dependentDiaryDetails = syncViewModel?.let { svm ->
        if (selectedDependentId != null) {
            val entriesMap by svm.dependentDiaryDetails.collectAsState()
            entriesMap[selectedDependentId] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val childQuickMarks = syncViewModel?.let { svm ->
        if (selectedChildUid != null) {
            val marksMap by svm.childrenQuickMarks.collectAsState()
            marksMap[selectedChildUid] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val dependentQuickMarks = syncViewModel?.let { svm ->
        if (selectedDependentId != null) {
            val marksMap by svm.dependentQuickMarks.collectAsState()
            marksMap[selectedDependentId] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val activeRemoteDiaryDetails = when {
        selectedChildUid != null -> childDiaryDetails
        selectedDependentId != null -> dependentDiaryDetails
        useRemoteOwnData         -> rawRemoteOwnDiaryDetails
        else                     -> emptyList()
    }
    val activeRemoteDiaryDates = activeRemoteDiaryDetails.map { it.entry.date }.toSet()

    val symptomIconsById = allSymptoms.associate { it.id to it.icon }
    val activeRemoteSymptomIconsByDate = activeRemoteDiaryDetails
        .flatMap { detail ->
            detail.symptoms.mapNotNull { symptom ->
                val icon = symptomIconsById[symptom.symptomId] ?: return@mapNotNull null
                detail.entry.date to icon
            }
        }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, icons) -> icons.distinct() }

    val activeRemoteQuickMarks = when {
        selectedChildUid != null -> childQuickMarks
        selectedDependentId != null -> dependentQuickMarks
        useRemoteOwnData         -> rawRemoteOwnQuickMarks
        else                     -> emptyList()
    }
    val localQuickMarkIds by viewModel.localQuickMarkIds.collectAsState()
    val activeRemoteQuickMarksByDate = activeRemoteQuickMarks
        .filter { it.id !in localQuickMarkIds }
        .groupBy { it.date }
        .mapValues { (_, marks) -> marks.map { it.icon } }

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

    val extraRemoteEntries = remember(rawRemoteOwnMedicationEntries, allMedicationEntries, showOwnData, activeTargetUid) {
        val localEntryIds = allMedicationEntries.map { it.id }.toSet()
        val effectiveLocalEntryIds = if (showOwnData || activeTargetUid != null) localEntryIds else emptySet()
        rawRemoteOwnMedicationEntries.filter { it.id !in effectiveLocalEntryIds }
    }
    val extraRemoteRecords = remember(rawRemoteOwnMedicationRecords, allMedications, showOwnData) {
        val localRecordIds = allMedications.map { it.id }.toSet()
        val localRecordNames = allMedications.map { it.name }.toSet()
        val effectiveLocalRecordIds = if (showOwnData) localRecordIds else emptySet()
        val effectiveLocalRecordNames = if (showOwnData) localRecordNames else emptySet()
        rawRemoteOwnMedicationRecords.filter {
            it.id !in effectiveLocalRecordIds && it.name !in effectiveLocalRecordNames
        }
    }
    val extraChildEntries = remember(childMedicationEntries, allMedicationEntries, extraRemoteEntries, showOwnData, activeTargetUid) {
        val localEntryIds = allMedicationEntries.map { it.id }.toSet()
        val effectiveLocalEntryIds = if (showOwnData || activeTargetUid != null) localEntryIds else emptySet()
        val allKnownEntryIds = effectiveLocalEntryIds + extraRemoteEntries.map { it.id }
        childMedicationEntries.filter { it.id !in allKnownEntryIds }
    }
    val extraChildRecords = remember(childMedicationRecords, allMedications, extraRemoteRecords, showOwnData) {
        val localRecordIds = allMedications.map { it.id }.toSet()
        val localRecordNames = allMedications.map { it.name }.toSet()
        val effectiveLocalRecordIds = if (showOwnData) localRecordIds else emptySet()
        val effectiveLocalRecordNames = if (showOwnData) localRecordNames else emptySet()
        val allKnownRecordIds = effectiveLocalRecordIds + extraRemoteRecords.map { it.id }
        val allKnownRecordNames = effectiveLocalRecordNames + extraRemoteRecords.map { it.name }
        childMedicationRecords.filter {
            it.id !in allKnownRecordIds && it.name !in allKnownRecordNames
        }
    }

    val extraDependentEntries = remember(dependentMedicationEntries, allMedicationEntries, extraRemoteEntries, showOwnData, activeTargetUid) {
        val localEntryIds = allMedicationEntries.map { it.id }.toSet()
        val effectiveLocalEntryIds = if (showOwnData || activeTargetUid != null) localEntryIds else emptySet()
        val allKnownEntryIds = effectiveLocalEntryIds + extraRemoteEntries.map { it.id }
        dependentMedicationEntries.filter { it.id !in allKnownEntryIds }
    }
    val extraDependentRecords = remember(dependentMedicationRecords, allMedications, extraRemoteRecords, showOwnData) {
        val localRecordIds = allMedications.map { it.id }.toSet()
        val localRecordNames = allMedications.map { it.name }.toSet()
        val effectiveLocalRecordIds = if (showOwnData) localRecordIds else emptySet()
        val effectiveLocalRecordNames = if (showOwnData) localRecordNames else emptySet()
        val allKnownRecordIds = effectiveLocalRecordIds + extraRemoteRecords.map { it.id }
        val allKnownRecordNames = effectiveLocalRecordNames + extraRemoteRecords.map { it.name }
        dependentMedicationRecords.filter {
            it.id !in allKnownRecordIds && it.name !in allKnownRecordNames
        }
    }

    val mergedEntries = remember(activeTargetUid, showOwnData, allMedicationEntries, extraRemoteEntries, extraChildEntries, extraDependentEntries) {
        val list = mutableListOf<MedicationEntry>()
        if (activeTargetUid == null && showOwnData) {
            list.addAll(allMedicationEntries)
            list.addAll(extraRemoteEntries)
        } else if (selectedChildUid != null) {
            list.addAll(allMedicationEntries)
            list.addAll(extraChildEntries)
        } else if (selectedDependentId != null) {
            list.addAll(allMedicationEntries)
            list.addAll(extraDependentEntries)
        }
        list.toList()
    }
    val mergedMedications = remember(activeTargetUid, showOwnData, allMedications, extraRemoteRecords, extraChildRecords, extraDependentRecords) {
        val list = mutableListOf<MedicationRecord>()
        if (activeTargetUid == null && showOwnData) {
            list.addAll(allMedications)
            list.addAll(extraRemoteRecords)
        } else if (selectedChildUid != null) {
            list.addAll(allMedications)
            list.addAll(extraChildRecords)
        } else if (selectedDependentId != null) {
            list.addAll(allMedications)
            list.addAll(extraDependentRecords)
        }
        list.toList()
    }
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

    val linkedChildren     by syncViewModel?.linkedChildren?.collectAsState() ?: remember { mutableStateOf(emptyList()) }
    val managedDependents  by syncViewModel?.dependents?.collectAsState() ?: remember { mutableStateOf(emptyList()) }
    val activeTargetName = when {
        selectedChildUid    != null -> linkedChildren.find { it.uid == selectedChildUid }?.nickname ?: "..."
        selectedDependentId != null -> managedDependents.find { it.id == selectedDependentId }?.nickname ?: "..."
        else                        -> activeProfile.nickname
    }

    val selectedContext by syncViewModel?.selectedContext?.collectAsState() ?: remember { mutableStateOf(
        SelectedAppContext()
    ) }

    val readOnlyReason = resolveDiaryReadOnlyReason(activeProfile.isInactive, selectedChildUid, linkedChildren)
    val isInactive = readOnlyReason != DiaryReadOnlyReason.None
    val writeRejected = syncViewModel?.writeRejected?.collectAsState()?.value ?: false

    val localMarkedDates by viewModel.symptomMarkedDates.collectAsState()
    val localMarks       by viewModel.localSymptomMarks.collectAsState()
    val customIcons      by viewModel.allCustomIcons.collectAsState()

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
        activeChildSymptomMarks = activeChildSymptomMarks,
        activeRemoteDiaryDates = activeRemoteDiaryDates,
        activeRemoteSymptomIconsByDate = activeRemoteSymptomIconsByDate,
        activeRemoteQuickMarksByDate = activeRemoteQuickMarksByDate,
        activeRemoteDiaryDetails = activeRemoteDiaryDetails,
        activeRemoteQuickMarks = activeRemoteQuickMarks,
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
        isGuestSession = isGuestSession,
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
        writeRejected = writeRejected
    )
}

internal fun resolveDiaryReadOnlyReason(
    ownInactive: Boolean,
    selectedChildUid: String?,
    linkedChildren: List<LinkedChild>
): DiaryReadOnlyReason {
    if (ownInactive) return DiaryReadOnlyReason.OwnAccountInactive
    val child = selectedChildUid?.let { uid -> linkedChildren.find { it.uid == uid } }
    return if (child?.isInactive == true) DiaryReadOnlyReason.ChildInactive(child.nickname)
    else DiaryReadOnlyReason.None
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
): CalendarSectionActions {
    return CalendarSectionActions(
        onNavigateMonth = { viewModel.navigateMonth(it) },
        onNavigateToMonth = { y, m -> viewModel.navigateToMonth(y, m) },
        onDayTap = { dateStr ->
            if (!state.isInactive) {
                viewModel.selectDay(
                    dateStr = dateStr,
                    remoteDiaryDetails = state.activeRemoteDiaryDetails,
                    remoteQuickMarks = state.activeRemoteQuickMarks,
                    remoteMedicationEntries = state.activeRemoteMedicationEntries,
                    remoteMedicationRecords = state.activeRemoteMedicationRecords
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
        onSymptomDayLongPress = { dateStr, note, stationId ->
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
                        val existing = syncViewModel.childrenSymptomMarks.value[uid]?.find { it.date == dateStr }
                        syncViewModel.updateChildSymptomMark(
                            uid,
                            buildSymptomMarkForUpload(existing, dateStr, note, stationId, preselected, now)
                        )
                        true
                    }
                    SymptomMarkRoute.DEPENDENT -> {
                        val id = requireNotNull(depId)
                        val existing = syncViewModel.dependentSymptomMarks.value[id]?.find { it.date == dateStr }
                        syncViewModel.uploadDependentSymptomMark(
                            id,
                            buildSymptomMarkForUpload(existing, dateStr, note, stationId, preselected, now)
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
        onUpdateSymptomMarkNote = { date, note, stationId, onApplied ->
            if (state.isInactive) onApplied(false)
            else viewModel.updateSymptomMarkNote(date, note, stationId, onApplied)
        },
        onUpdateRemoteOwnMark = { mark ->
            if (!state.isInactive) syncViewModel?.currentUid?.value?.let { uid ->
                syncViewModel.onSymptomMarkToggled(uid, mark, null)
            }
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
                syncViewModel?.deleteMedicationEntryRemote(entry.id, entry.targetUid ?: state.activeTargetUid)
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
                viewModel.insertMedicationEntry(taggedEntry)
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
        onManageTakenLogsTap = { setShowManageTakenLogs(true) },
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

        onAddCustomSymptom = { name, icon -> viewModel.addCustomSymptom(name, icon) },
        onAddCustomIcon = { icon -> viewModel.addCustomIcon(icon) },
        onUpdateSymptomRecord = { record -> viewModel.updateSymptomRecord(record) },
        onDeleteSymptomRecord = { record -> viewModel.deleteSymptomRecord(record) },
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
                stationId = entry.stationId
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
            val symptomRecords = viewModel.allSymptoms.value.filter { it.id in symptomIds }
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
        viewModel.onRemoteSymptomMarkDelete = { markId ->
            syncViewModel.currentUid.value?.let { uid ->
                syncViewModel.syncService.deleteSymptomMarkRemote(uid, markId)
            }
        }
        onDispose { viewModel.onRemoteSymptomMarkDelete = null }
    }
}
