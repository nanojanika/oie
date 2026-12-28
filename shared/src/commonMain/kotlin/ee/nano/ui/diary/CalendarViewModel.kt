package ee.nano.ui.diary

import ee.nano.domain.model.SyncState
import ee.nano.domain.model.isSameRecord
import ee.nano.domain.model.statusOn
import ee.nano.util.AppLog
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import ee.nano.domain.repository.MedicationChangeSignal
import ee.nano.util.fallbackOnError
import ee.nano.domain.model.DayRecordMerge
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.RemovedMedicationCourse
import ee.nano.domain.model.courseProblems
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.DiaryRemoteWrites
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.LinkedParentsData
import ee.nano.domain.sync.ListenerSettlement
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.usecase.ChangeQuickMarkUseCase
import ee.nano.domain.usecase.DeleteDiaryEntryUseCase
import ee.nano.domain.usecase.DeleteMedicationCourseUseCase
import ee.nano.domain.usecase.RestoreMedicationCourseUseCase
import ee.nano.domain.usecase.DeleteMedicationRecordUseCase
import ee.nano.domain.usecase.DeleteTakenLogsInRangeUseCase
import ee.nano.domain.usecase.EditDayMarkUseCase
import ee.nano.domain.usecase.EditSymptomCatalogUseCase
import ee.nano.domain.usecase.MarkMedicationTakenUseCase
import ee.nano.domain.usecase.SaveDiaryEntryUseCase
import ee.nano.domain.usecase.SaveMedicationCourseUseCase
import ee.nano.domain.usecase.SaveMedicationRecordUseCase
import ee.nano.domain.usecase.ToggleDayMarkUseCase
import ee.nano.domain.usecase.UpdateMedicationEntryUseCase
import ee.nano.domain.model.SyncedSymptomCatalogue
import ee.nano.sync.SyncReadinessSource
import ee.nano.sync.SyncTarget
import ee.nano.ui.common.wallClockNowMillis

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingCommand
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class CalendarViewModel(
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val pollenRepo: IPollenRepository,
    private val reminderScheduler: IMedicationReminderScheduler,
    private val saveDiaryEntry: SaveDiaryEntryUseCase,
    private val toggleDayMark: ToggleDayMarkUseCase,
    private val saveMedicationCourse: SaveMedicationCourseUseCase,
    private val markTaken: MarkMedicationTakenUseCase,
    private val updateMedicationEntry: UpdateMedicationEntryUseCase,
    private val deleteMedicationCourse: DeleteMedicationCourseUseCase,
    private val restoreMedicationCourse: RestoreMedicationCourseUseCase,
    private val saveMedicationRecord: SaveMedicationRecordUseCase,
    private val deleteMedicationRecord: DeleteMedicationRecordUseCase,
    private val deleteTakenLogsInRange: DeleteTakenLogsInRangeUseCase,
    private val editDayMark: EditDayMarkUseCase,
    private val changeQuickMark: ChangeQuickMarkUseCase,
    private val deleteDiaryEntry: DeleteDiaryEntryUseCase,
    private val editSymptomCatalog: EditSymptomCatalogUseCase,
    private val remoteWrites: RemoteWriteRouter,
    private val todayProvider: () -> String,
    private val dayCheckIntervalMillis: Long = DAY_CHECK_INTERVAL_MILLIS,
    private val profileStore: IUserProfileRepository,
    private val contextRepo: ISelectedContextRepository,
    private val syncAuth: SyncAuthState,
    private val ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    private val linkedParentsData: LinkedParentsData,
    private val listenerSettlement: ListenerSettlement,
    private val diaryWrites: DiaryRemoteWrites,
    private val clock: IClock,
    private val savedState: SavedStateHandle,
    private val medicationChanges: MedicationChangeSignal = MedicationChangeSignal()
) : ViewModel() {

    private val readiness = SyncReadinessSource(syncAuth, linkedChildrenData, dependentsData, listenerSettlement)

    private fun currentStationId(): Int = profileStore.getSelectedStation().id

    private var loadJob: Job? = null

    private var dayJob: Job? = null

    private val _calendarState = MutableStateFlow<CalendarUiState>(CalendarUiState.Loading)
    val calendarState: StateFlow<CalendarUiState> = _calendarState.asStateFlow()

    private val _selectedDay = MutableStateFlow<DiaryInitialData?>(null)
    val selectedDay: StateFlow<DiaryInitialData?> = _selectedDay.asStateFlow()

    val allSymptoms: StateFlow<List<SymptomRecord>> = symptomCatalog.getAllSymptoms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allCustomIcons: StateFlow<List<CustomIcon>> = symptomCatalog.getAllCustomIcons()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val session = CalendarSession(
        today = todayProvider,
        station = profileStore.getSelectedStation(),
        reloadCalendar = ::loadCalendar,
        refreshCalendar = { loadCalendar(showLoading = false) }
    )

    private val medicationState = CalendarMedicationState(
        viewModelScope, session, medications, reminderScheduler, saveMedicationCourse, markTaken,
        MedicationWrites(
            updateMedicationEntry, deleteMedicationCourse, restoreMedicationCourse,
            saveMedicationRecord, deleteMedicationRecord, deleteTakenLogsInRange
        ),
        profileStore, todayProvider, remoteWrites,
        onDayChanged = ::onDayChanged,
        onTakenLogsChanged = ::reloadTakenLogs
    )

    val allMedications: StateFlow<List<MedicationRecord>> = medicationState.allMedications

    val activeMedicationEntries: StateFlow<List<MedicationEntry>> = medicationState.activeMedicationEntries

    val allMedicationEntries: StateFlow<List<MedicationEntry>> = medicationState.allMedicationEntries

    val takenEntryIdsToday: StateFlow<Set<Long>> = medicationState.takenEntryIdsToday

    val currentDay: StateFlow<String> = medicationState.currentDay

    fun setActiveTargetUid(uid: String?, name: String? = null): Unit = session.setActiveTarget(uid, name) {
        dayJob?.cancel()
        _selectedDay.value = null
        if (savedState.get<String>(KEY_DAY_PERSON) != uid) forgetSavedDay()
    }

    fun setSelectedStation(station: PollenStation): Unit = session.setStation(station)

    fun setExternalMedicationData(entries: List<MedicationEntry>, records: List<MedicationRecord>): Unit =
        medicationState.setExternalMedicationData(entries, records)

    private val monthGrid = CalendarMonthGrid(
        today = { currentDay.value }, diaryEntries, symptomCatalog, dayMarks, medications, pollenRepo,
        externalMedicationEntries = { medicationState.externalMedicationEntries },
        externalMedicationRecords = { medicationState.externalMedicationRecords }
    )

    private val dayMarkState = CalendarDayMarkState(
        viewModelScope, session, monthGrid, dayMarks, toggleDayMark, editDayMark, changeQuickMark, _selectedDay,
        currentStationId = ::currentStationId
    )

    val localQuickMarkIds: StateFlow<Set<Long>> = dayMarkState.localQuickMarkIds

    val symptomMarkedDates: StateFlow<Set<String>> = dayMarkState.symptomMarkedDates

    val localSymptomMarks: StateFlow<List<SymptomMark>> = dayMarkState.localSymptomMarks

    private val takenLogs = MutableStateFlow<List<MedicationTakenLog>>(emptyList())
    private var takenLogsShown = false
    private var takenLogsFor: List<String>? = null
    private var takenLogsCurrent = false
    private var takenLogsJob: Job? = null

    private val stateCaches = CalendarStateCaches()

    private val stateSources: List<StateFlow<*>> = listOf(
        contextRepo.selectedContext, profileStore.profileFlow, diaryWrites.writeRejected,
        linkedChildrenData.linkedChildren, linkedChildrenData.linkedChildrenLoaded, dependentsData.dependents,
        dependentsData.dependentsSettled, linkedParentsData.linkedParentsList, linkedChildrenData.childrenLinkedParents,
        syncAuth.currentUid, listenerSettlement.settledListenerKeys,
        ownRemoteData.remoteOwnSymptomMarks, ownRemoteData.remoteOwnDiaryDetails, ownRemoteData.remoteOwnQuickMarks,
        ownRemoteData.remoteOwnMedicationEntries, ownRemoteData.remoteOwnMedicationRecords, ownRemoteData.remoteOwnMedicationTakenLogs,
        linkedChildrenData.childrenSymptomMarks, linkedChildrenData.childrenDiaryDetails, linkedChildrenData.childrenQuickMarks,
        linkedChildrenData.childrenMedicationEntries, linkedChildrenData.childrenMedicationRecords, linkedChildrenData.childrenMedicationTakenLogs,
        dependentsData.dependentSymptomMarks, dependentsData.dependentDiaryDetails, dependentsData.dependentQuickMarks,
        dependentsData.dependentMedicationEntries, dependentsData.dependentMedicationRecords, dependentsData.dependentMedicationTakenLogs,
        calendarState, selectedDay, allSymptoms, allCustomIcons, allMedications, allMedicationEntries, takenEntryIdsToday,
        currentDay, localQuickMarkIds, symptomMarkedDates, localSymptomMarks, takenLogs, medicationState.takenTodayBy
    )

    private fun syncedNow() = CalendarSyncedInputs(
        context = contextRepo.selectedContext.value,
        profile = profileStore.profileFlow.value,
        linkedChildren = linkedChildrenData.linkedChildren.value,
        linkedChildrenLoaded = linkedChildrenData.linkedChildrenLoaded.value,
        dependents = dependentsData.dependents.value,
        own = with(ownRemoteData) {
            OwnSyncedRows(
                remoteOwnSymptomMarks.value, remoteOwnDiaryDetails.value, remoteOwnQuickMarks.value,
                remoteOwnMedicationEntries.value, remoteOwnMedicationRecords.value, remoteOwnMedicationTakenLogs.value
            )
        },
        children = with(linkedChildrenData) {
            SyncedPersonMaps(
                childrenSymptomMarks.value, childrenDiaryDetails.value, childrenQuickMarks.value,
                childrenMedicationEntries.value, childrenMedicationRecords.value, childrenMedicationTakenLogs.value
            )
        },
        dependentRows = with(dependentsData) {
            SyncedPersonMaps(
                dependentSymptomMarks.value, dependentDiaryDetails.value, dependentQuickMarks.value,
                dependentMedicationEntries.value, dependentMedicationRecords.value, dependentMedicationTakenLogs.value
            )
        },
        writeRejected = diaryWrites.writeRejected.value,
        linkedParents = linkedParentsData.linkedParentsList.value,
        childrenLinkedParents = linkedChildrenData.childrenLinkedParents.value
    )

    private fun localNow() = CalendarLocalInputs(
        calendarState = calendarState.value,
        selectedDay = selectedDay.value,
        allSymptoms = allSymptoms.value,
        customIcons = allCustomIcons.value,
        allMedications = allMedications.value,
        allMedicationEntries = allMedicationEntries.value,
        takenEntryIdsToday = takenEntryIdsToday.value,
        currentDay = currentDay.value,
        localQuickMarkIds = localQuickMarkIds.value,
        localMarkedDates = symptomMarkedDates.value,
        localMarks = localSymptomMarks.value,
        medicationTakenLogs = takenLogs.value,
        takenTodayBy = medicationState.takenTodayBy.value
    )

    private fun stateNow(): CalendarSectionState = buildCalendarSectionState(syncedNow(), localNow(), stateCaches)

    private val _uiState = MutableStateFlow(stateNow())

    val uiState: StateFlow<CalendarSectionState> = _uiState.asStateFlow()

    fun refreshUiState(): StateFlow<CalendarSectionState> {
        _uiState.value = stateNow()
        return uiState
    }

    fun isInactiveNow(): Boolean = stateNow().isInactive

    fun shownPersonKey(): String? = ShownPerson.of(contextRepo.selectedContext.value.activePerson).targetUid

    private var screenEffectsApplied = false

    init {
        viewModelScope.launch {
            SharingStarted.WhileSubscribed(5_000).command(_uiState.subscriptionCount)
                .distinctUntilChanged()
                .collectLatest { command ->
                    if (command == SharingCommand.START) {
                        combine(stateSources) { stateNow() }.collect { state ->
                            _uiState.value = state
                            applyScreenEffects(state)
                        }
                    }
                }
        }
    }

    private fun applyScreenEffects(state: CalendarSectionState) {
        if (!screenEffectsApplied) {
            screenEffectsApplied = true
            if (restoreArmed && savedState.get<String>(KEY_DAY_PERSON) != state.activeTargetUid) forgetSavedDay()
        }
        setExternalMedicationData(
            entries = state.activeRemoteMedicationEntries.filter { it.id !in state.localEntryIds },
            records = state.activeRemoteMedicationRecords.filter { it.id !in state.localEntryIds }
        )
        setActiveTargetUid(state.activeTargetUid, state.activeTargetName)
        if (personRowsArrived(state) && state.readOnlyReason != DiaryReadOnlyReason.ChildLoading) {
            restoreSelectedDay(state.syncedDayRows(), writable = !state.isInactive)
        }
        setSelectedStation(state.selectedContext.station)
        refreshTakenLogs(state.allMedicationDates)
    }

    private fun personRowsArrived(state: CalendarSectionState): Boolean {
        val target = state.selectedChildUid?.let { SyncTarget.Child(it) }
            ?: state.selectedDependentId?.let { SyncTarget.Dependent(it) }
            ?: SyncTarget.Self
        return readiness.now().isSynced(target.logLabel())
    }

    fun setTakenLogsShown(shown: Boolean) {
        takenLogsShown = shown
        takenLogsCurrent = false
        refreshTakenLogs(_uiState.value.allMedicationDates)
    }

    private fun reloadTakenLogs() {
        takenLogsCurrent = false
        refreshTakenLogs(_uiState.value.allMedicationDates)
    }

    private fun refreshTakenLogs(dates: List<String>) {
        val wanted = dates.takeIf { takenLogsShown && it.isNotEmpty() }
        if (takenLogsCurrent && wanted == takenLogsFor) return
        takenLogsCurrent = true
        takenLogsFor = wanted
        takenLogsJob?.cancel()
        if (wanted == null) {
            takenLogs.value = emptyList()
            return
        }
        takenLogsJob = viewModelScope.launch { takenLogs.value = loadTakenLogsInRange(wanted.first(), wanted.last()) }
    }

    init {
        loadCalendar()
        viewModelScope.launch { medicationState.refreshTakenToday() }
        viewModelScope.launch {
            syncAuth.currentUid.drop(1).distinctUntilChanged().collect {
                loadCalendar()
                medicationState.refreshTakenToday()
            }
        }
        viewModelScope.launch {
            ownRemoteData.savedRowsChanged.collect {
                loadCalendar(showLoading = false)
                medicationState.refreshTakenToday()
                reloadTakenLogs()
            }
        }
        viewModelScope.launch {
            medicationChanges.changes.collect {
                medicationState.reloadAfterExternalTaken()
                setTakenLogsShown(takenLogsShown)
            }
        }

        viewModelScope.launch {
            while (true) {
                delay(dayCheckIntervalMillis)
                updateCurrentDayIfNeeded()
            }
        }
    }

    private fun onDayChanged(previous: String, today: String) {
        session.dayChanged(previous, today)
        viewModelScope.launch { medicationState.refreshTakenToday() }
    }

    fun navigateMonth(delta: Int): Unit = session.navigateMonth(delta)

    fun navigateToMonth(year: Int, month: Int): Unit = session.navigateToMonth(year, month)

    fun selectDay(dateStr: String, synced: SyncedDayRows? = null) {
        restoreArmed = false
        openDay(dateStr, synced, nextOpening())
    }

    private var restoreArmed: Boolean = savedState.contains(KEY_DAY)

    fun restoreSelectedDay(synced: SyncedDayRows? = null, writable: Boolean = true) {
        if (!restoreArmed) return
        val dateStr = savedState.get<String>(KEY_DAY)
        val opening = savedState.get<Int>(KEY_DAY_OPENING)
        if (dateStr == null || opening == null) return forgetSavedDay()
        if (savedState.get<String>(KEY_DAY_PERSON) != session.activeTargetUid) return
        restoreArmed = false
        if (!writable) return forgetSavedDay()
        if (_selectedDay.value != null || dayJob?.isActive == true) return
        openDay(dateStr, synced, opening)
    }

    private fun nextOpening(): Int =
        ((savedState.get<Int>(KEY_LAST_OPENING) ?: 0) + 1).also { savedState[KEY_LAST_OPENING] = it }

    private fun openDay(dateStr: String, synced: SyncedDayRows?, opening: Int) {
        dayJob?.cancel()
        val targetUid = session.activeTargetUid
        val rows = synced?.takeIf { it.ownerUid == targetUid }
        val remoteDiaryDetails = rows?.diaryDetails.orEmpty()
        val remoteQuickMarks = rows?.quickMarks.orEmpty()
        val remoteMedicationEntries = rows?.medicationEntries.orEmpty()
        val remoteMedicationRecords = rows?.medicationRecords.orEmpty()
        dayJob = viewModelScope.launch {
            val localDay = diaryEntries.getEntryWithRowsForDate(dateStr, targetUid)
            val localEntry = localDay?.entry
            val dayDetails = remoteDiaryDetails.filter { it.entry.date == dateStr }
            val remoteDetail = localEntry?.let { local -> dayDetails.firstOrNull { isSameRecord(local, it.entry) } } ?: dayDetails.firstOrNull()
            val existingEntry = localEntry ?: remoteDetail?.entry

            val showsRemote = remoteDetail != null && (localEntry == null || (
                isSameRecord(localEntry, remoteDetail.entry) &&
                    localEntry.syncState != SyncState.PENDING && remoteDetail.entry.updatedAt > localEntry.updatedAt))
            val catalogue = if (showsRemote) SyncedSymptomCatalogue(symptomCatalog.getAllSymptomsOnce(), SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID) else null
            val selectedSymptoms: Map<Long, Int?> = when {
                showsRemote && catalogue != null ->
                    catalogue.symptomsOf(remoteDetail)
                        .groupBy({ it.symptomId }, { it.severity })
                        .mapValues { (_, feelings) -> feelings.reduce(DayRecordMerge::severity) }
                localDay != null ->
                    localDay.symptoms.associate { it.symptomId to it.severity }
                else -> emptyMap()
            }

            val allergens = when {
                showsRemote ->
                    remoteDetail.allergens
                localDay != null ->
                    localDay.allergens
                else -> emptyList()
            }

            val localQuickMarks = dayMarks.getQuickMarksForDate(dateStr, targetUid)
            val quickMarks = (localQuickMarks + remoteQuickMarks.filter { it.date == dateStr })
                .distinctBy { it.id }

            val activeMedications = activeMedicationsOn(dateStr, targetUid, remoteMedicationEntries, remoteMedicationRecords)

            ensureActive()
            _selectedDay.value = DiaryInitialData(
                dateStr                = dateStr,
                displayDate            = DateUtils.isoToDisplay(dateStr),
                existingEntry          = if (showsRemote) existingEntry?.copy(updatedAt = remoteDetail.entry.updatedAt) else existingEntry,
                initialSelectedSymptoms = selectedSymptoms,
                initialAllergens       = allergens,
                pollenSummary          = monthGrid.pollenForDay(dateStr, session.station),
                quickMarks             = quickMarks,
                activeMedications      = activeMedications,
                stationId              = existingEntry?.stationId ?: currentStationId(),
                syncedSymptomRecords   = catalogue?.addedRecords.orEmpty(),
                opening                = opening
            )
            savedState[KEY_DAY] = dateStr
            savedState[KEY_DAY_PERSON] = targetUid
            savedState[KEY_DAY_OPENING] = opening
        }
    }

    private suspend fun activeMedicationsOn(
        dateStr: String,
        targetUid: String?,
        remoteMedicationEntries: List<MedicationEntry>,
        remoteMedicationRecords: List<MedicationRecord>
    ): List<MedicationDayInfo> {
        val localMedicationEntries =
            fallbackOnError(emptyList(), "Medication courses for the date") { medications.getMedicationEntriesForDate(dateStr, targetUid) }
        val medicationEntries = (localMedicationEntries + remoteMedicationEntries)
            .filter { it.isActiveOnDate(dateStr) }
            .distinctBy { it.id }
        val medicationRecords =
            fallbackOnError(emptyMap(), "Medication records for the date") { medications.getAllMedicationsOnce(targetUid).associateBy { it.id } } +
                remoteMedicationRecords.associateBy { it.id }
        val today = currentDay.value
        return medicationEntries.mapNotNull { entry ->
            val record = medicationRecords[entry.medicationId] ?: return@mapNotNull null
            MedicationDayInfo(
                entryId  = entry.id,
                category = record.category,
                status   = entry.statusOn(today),
                name     = record.name,
                isCustom = record.isCustom
            )
        }
    }

    private fun forgetSavedDay() {
        restoreArmed = false
        savedState.remove<String>(KEY_DAY)
        savedState.remove<String>(KEY_DAY_PERSON)
        savedState.remove<Int>(KEY_DAY_OPENING)
    }

    fun dismissDay() {
        dayJob?.cancel()
        _selectedDay.value = null
        forgetSavedDay()
    }

    fun addCustomSymptom(nameEt: String, icon: String) {
        viewModelScope.launch { editSymptomCatalog.addCustomSymptom(nameEt, icon) }
    }

    fun addCustomIcon(icon: String) {
        viewModelScope.launch { editSymptomCatalog.addCustomIcon(icon) }
    }

    fun insertMedicationEntry(entry: MedicationEntry, record: MedicationRecord? = null, onSaved: (MedicationEntry) -> Unit = {}): Unit =
        medicationState.insertMedicationEntry(entry, record, onSaved)

    fun updateMedicationEntry(edited: MedicationEntry): Unit = medicationState.updateMedicationEntry(edited)

    fun deleteMedicationEntry(entry: MedicationEntry, onRemoved: (RemovedMedicationCourse) -> Unit = {}): Unit =
        medicationState.deleteMedicationEntry(entry, onRemoved)

    fun restoreMedicationCourse(removed: RemovedMedicationCourse, onApplied: (Boolean) -> Unit): Unit =
        medicationState.restoreMedicationCourse(removed, onApplied)

    fun deleteMedicationEntryLocal(id: Long): Unit = medicationState.deleteMedicationEntryLocal(id)

    fun insertMedicationRecord(medication: MedicationRecord): Unit = medicationState.insertMedicationRecord(medication)

    fun updateMedicationRecord(record: MedicationRecord): Unit = medicationState.updateMedicationRecord(record)

    fun deleteMedicationRecord(record: MedicationRecord): Unit = medicationState.deleteMedicationRecord(record)

    fun markMedicationTaken(entryId: Long, date: String = currentDay.value): Unit = medicationState.markMedicationTaken(entryId, date)

    fun unmarkMedicationTaken(entryId: Long, date: String = currentDay.value, syncedDose: Boolean = false): Unit =
        medicationState.unmarkMedicationTaken(entryId, date, syncedDose)

    fun deleteAllTakenLogsInRange(entryId: Long, startDate: String, endDate: String): Unit =
        medicationState.deleteAllTakenLogsInRange(entryId, startDate, endDate)

    suspend fun loadTakenLogsForEntryInRange(entryId: Long, startDate: String, endDate: String): List<MedicationTakenLog> =
        medicationState.loadTakenLogsForEntryInRange(entryId, startDate, endDate)

    suspend fun loadTakenLogsForDate(date: String): List<MedicationTakenLog> = medicationState.loadTakenLogsForDate(date)

    suspend fun loadTakenLogsInRange(startDate: String, endDate: String): List<MedicationTakenLog> =
        medicationState.loadTakenLogsInRange(startDate, endDate)

    fun markRemoteEntryTakenToday(remoteEntryId: Long, takenByUid: String? = null, date: String = currentDay.value): Unit =
        medicationState.markRemoteEntryTakenToday(remoteEntryId, takenByUid, date)

    fun markPersonEntryTaken(canonicalEntryId: Long, targetUid: String, date: String = currentDay.value): Unit =
        medicationState.markPersonEntryTaken(canonicalEntryId, date, currentUid(), targetUid)

    fun unmarkRemoteEntryTakenToday(remoteEntryId: Long, remoteLogId: Long, date: String = currentDay.value): Unit =
        medicationState.unmarkRemoteEntryTakenToday(remoteEntryId, remoteLogId, date)

    fun currentUid(): String? = syncAuth.currentUid.value

    fun toggleChildSymptomMark(childUid: String, dateStr: String): RemovedDayMark? =
        offerOnce(remoteWrites.toggleChildSymptomMark(childUid, dateStr)?.let { RemovedDayMark(it, RemovedDayMark.Home.Child(childUid)) })

    fun toggleDependentSymptomMark(dependentId: String, dateStr: String): RemovedDayMark? =
        offerOnce(remoteWrites.toggleDependentSymptomMark(dependentId, dateStr)?.let { RemovedDayMark(it, RemovedDayMark.Home.Dependent(dependentId)) })

    fun deleteConfirmedRemoteSymptomMark(home: RemovedDayMark.Home, dateStr: String, markId: Long, dayMarkIds: Set<Long>) {
        val (routerHome, targetUid) = when (home) {
            is RemovedDayMark.Home.Dependent -> RemoteWriteRouter.MarkHome.DEPENDENT to home.id
            is RemovedDayMark.Home.Child -> RemoteWriteRouter.MarkHome.CHILD to home.uid
            RemovedDayMark.Home.OwnRemote, is RemovedDayMark.Home.Local -> RemoteWriteRouter.MarkHome.OWN to null
        }
        remoteWrites.deleteConfirmedSymptomMark(routerHome, targetUid, dateStr, markId, dayMarkIds)
            .forEach { noteRemoved(RemovedDayMark(it, home)) }
    }

    fun deleteOwnRemoteSymptomMarkByDate(dateStr: String): RemovedDayMark? {
        val mark = remoteWrites.deleteOwnRemoteSymptomMarkByDate(dateStr) ?: return null
        val others = remoteWrites.deleteOtherOwnRemoteSymptomMarks(dateStr, mark.id).map { RemovedDayMark(it, RemovedDayMark.Home.OwnRemote) }
        return offerOnce(RemovedDayMark(mark, RemovedDayMark.Home.OwnRemote, others))
    }

    private val recentlyRemoved = ArrayDeque<Pair<String?, Long>>()

    private fun offerOnce(removed: RemovedDayMark?): RemovedDayMark? = removed?.takeIf(::noteRemoved)

    private fun noteRemoved(removed: RemovedDayMark): Boolean {
        val key = removed.personKey to removed.mark.id
        if (key in recentlyRemoved) return false
        recentlyRemoved.addLast(key)
        if (recentlyRemoved.size > RECENTLY_REMOVED_LIMIT) recentlyRemoved.removeFirst()
        return true
    }

    fun restoreDayMark(removed: RemovedDayMark, onApplied: (Boolean) -> Unit) {
        val mark = removed.mark
        val batch = (listOf(removed) + removed.alongWith).mapTo(HashSet()) { it.mark.id }
        viewModelScope.launch {
            val applied = try {
                (listOf(removed) + removed.alongWith).map { one -> restoreOne(one, batch) }.all { it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w("CalendarViewModel", "day mark restore failed", e)
                false
            }
            if (applied) recentlyRemoved.remove(removed.personKey to mark.id)
            onApplied(applied)
        }
    }

    private suspend fun restoreOne(removed: RemovedDayMark, batch: Set<Long>): Boolean = when (val home = removed.home) {
        is RemovedDayMark.Home.Local -> dayMarkState.restoreSymptomMark(removed.mark, home.targetUid)
        RemovedDayMark.Home.OwnRemote -> editDayMark.restoreRemoteMark(RemoteWriteRouter.MarkHome.OWN, removed.mark, null, batch - removed.mark.id)
        is RemovedDayMark.Home.Child -> editDayMark.restoreRemoteMark(RemoteWriteRouter.MarkHome.CHILD, removed.mark, home.uid)
        is RemovedDayMark.Home.Dependent -> editDayMark.restoreRemoteMark(RemoteWriteRouter.MarkHome.DEPENDENT, removed.mark, home.id)
    }

    fun saveRemoteSymptomMark(
        childUid: String?,
        dependentId: String?,
        dateStr: String,
        note: String,
        stationId: Int,
        openedMark: SymptomMark?,
        now: Long = wallClockNowMillis()
    ): Boolean = when (resolveSymptomMarkRoute(childUid, dependentId)) {
        SymptomMarkRoute.CHILD -> {
            val uid = requireNotNull(childUid)
            val live = linkedChildrenData.childrenSymptomMarks.value[uid]?.find { it.date == dateStr }
            remoteWrites.updateChildSymptomMark(
                uid, resolveSymptomMarkForSave(openedMark, live, dateStr, note, stationId, now).authoredIfNew(openedMark ?: live)
            )
        }
        SymptomMarkRoute.DEPENDENT -> {
            val id = requireNotNull(dependentId)
            val live = dependentsData.dependentSymptomMarks.value[id]?.find { it.date == dateStr }
            remoteWrites.uploadDependentSymptomMark(
                id, resolveSymptomMarkForSave(openedMark, live, dateStr, note, stationId, now).authoredIfNew(openedMark ?: live)
            )
        }
        SymptomMarkRoute.NONE -> false
    }

    private fun SymptomMark.authoredIfNew(existing: SymptomMark?): SymptomMark =
        if (existing == null) copy(authorUid = remoteWrites.authorUid()) else this

    fun updateOwnRemoteMark(mark: SymptomMark): Boolean =
        currentUid() != null && remoteWrites.onSymptomMarkToggled("", mark, null)

    fun uploadMedicationTakenLog(log: MedicationTakenLog, targetUid: String?): Unit = remoteWrites.uploadMedicationTakenLog(log, targetUid)

    fun deleteMedicationTakenLogRemote(logId: Long, targetUid: String?): Unit = remoteWrites.deleteMedicationTakenLogRemote(logId, targetUid)

    fun uploadMedicationEntry(entry: MedicationEntry, targetUid: String?, record: MedicationRecord?) {
        val problems = entry.courseProblems()
        if (problems.isEmpty()) remoteWrites.uploadMedicationEntry(entry, targetUid, record, remoteOnly = true)
        else AppLog.w("CalendarViewModel", "uploadMedicationEntry refused: $problems")
    }

    fun deleteMedicationEntryRemote(entryId: Long, targetUid: String?): Unit = remoteWrites.deleteMedicationEntryRemote(entryId, targetUid)

    fun dismissWriteRejected(): Unit = diaryWrites.dismissWriteRejected()

    internal fun updateCurrentDayIfNeeded(): Boolean = medicationState.updateCurrentDayIfNeeded()

    fun updateSymptomRecord(record: SymptomRecord) {
        viewModelScope.launch { editSymptomCatalog.update(record) }
    }

    fun deleteSymptomRecord(record: SymptomRecord) {
        viewModelScope.launch { editSymptomCatalog.delete(record) }
    }

    fun insertQuickMark(date: String, timeSlot: TimeSlot, hour: Int?, icon: String, stationId: Int): Unit =
        dayMarkState.insertQuickMark(date, timeSlot, hour, icon, stationId)

    fun updateQuickMark(mark: QuickMark): Unit = dayMarkState.updateQuickMark(mark)

    fun updateQuickMark(mark: QuickMark, person: String?, onApplied: (Boolean) -> Unit): Unit =
        dayMarkState.updateQuickMark(mark, person, onApplied)

    fun quickMarkStartHour(date: String): Int = quickMarkStartHour(date, clock)

    fun deleteQuickMark(mark: QuickMark): Unit = dayMarkState.deleteQuickMark(mark)

    fun toggleSymptomMark(dateStr: String, note: String = "", onRemoved: (RemovedDayMark) -> Unit = {}): Unit =
        dayMarkState.toggleSymptomMark(dateStr, note) { mark, person ->
            val others = if (person == null) {
                remoteWrites.deleteOtherOwnRemoteSymptomMarks(dateStr, mark.id).map { RemovedDayMark(it, RemovedDayMark.Home.OwnRemote) }
            } else emptyList()
            onRemoved(RemovedDayMark(mark, RemovedDayMark.Home.Local(person), others))
        }

    fun markDay(dateStr: String, note: String = "", stationId: Int? = null): Unit = dayMarkState.markDay(dateStr, note, stationId)

    fun removeSymptomMark(dateStr: String, markId: Long): Unit = dayMarkState.removeSymptomMark(dateStr, markId)

    fun updateSymptomMarkNote(
        dateStr: String,
        note: String,
        stationId: Int,
        ref: DayMarkRef? = null,
        onApplied: (Boolean) -> Unit = {}
    ): Unit = dayMarkState.updateSymptomMarkNote(dateStr, note, stationId, ref, onApplied)

    private var savingOpening: Int? = null

    fun saveEntry(
        dateStr:          String,
        existingEntry:    DiaryEntry?,
        timeSlot:         TimeSlot,
        hour:             Int?,
        overallSeverity:  Int,
        notes:            String,
        selectedSymptoms: Map<Long, Int?>,
        allergens:        List<AllergenEntry>,
        stationId:        Int,
        syncedSymptomRecords: List<SymptomRecord> = emptyList()
    ) {
        val opening = _selectedDay.value?.opening
        if (opening != null && opening == savingOpening) return
        savingOpening = opening
        forgetSavedDay()
        viewModelScope.launch {
            val targetUid = session.activeTargetUid
            val form = SaveDiaryEntryUseCase.EntryForm(dateStr, existingEntry, timeSlot, hour, overallSeverity, notes,
                selectedSymptoms, allergens, stationId, targetUid)
            saveDiaryEntry(form, syncedSymptomRecords)
            _selectedDay.value = null
            loadCalendar()
        }
    }

    fun deleteEntry(entry: DiaryEntry) {
        val targetUid = session.activeTargetUid
        forgetSavedDay()
        viewModelScope.launch {
            deleteDiaryEntry(entry, targetUid)
            _selectedDay.value = null
            loadCalendar()
        }
    }

    private fun loadCalendar(showLoading: Boolean = true) {
        if (updateCurrentDayIfNeeded()) return
        loadJob?.cancel()
        val shown = session.shownMonth()
        loadJob = viewModelScope.launch {
            if (showLoading) _calendarState.value = CalendarUiState.Loading

            val pollenForMonth = monthGrid.loadPollenForMonth(shown)
            refreshOpenDayPollen(shown)
            medicationState.syncMedicationStatuses()

            val datesWithEntries = fallbackOnError(emptyList(), "Dates with diary entries for the month") { diaryEntries.getDatesWithEntries(shown.key, shown.targetUid) }.toSet()
            val monthQuickMarks = fallbackOnError(emptyList(), "Quick marks for the month") { dayMarks.getQuickMarksForMonth(shown.key, shown.targetUid) }
            dayMarkState.publishLocalQuickMarks(monthQuickMarks)
            val quickMarksByDate = monthQuickMarks
                .groupBy { it.date }
                .mapValues { (_, marks) -> marks.map { it.icon } }
            val symptomMarks = monthGrid.loadSymptomMarksForMonth(shown)
            val monthDiary = monthGrid.loadMonthDiary(shown)
            val medicationData = monthGrid.loadMedicationDataForMonth(shown)
            medicationState.refreshMedicationLists()

            dayMarkState.publishSymptomMarks(symptomMarks)

            val days = monthGrid.buildCalendarDays(
                shown,
                pollenForMonth,
                datesWithEntries,
                quickMarksByDate,
                monthDiary.iconsByDate,
                medicationData.entries,
                medicationData.records
            )
            _calendarState.value = CalendarUiState.Ready(
                year       = shown.month.year,
                month      = shown.month.month.ordinal + 1,
                monthLabel = DateUtils.formatMonthLabel(shown.month.year, shown.month.month.ordinal + 1),
                days       = days,
                entries    = monthDiary.entries
            )
        }
    }

    private fun refreshOpenDayPollen(shown: ShownMonth) {
        _selectedDay.update { open ->
            if (open == null || open.dateStr.take(7) != shown.key) return@update open
            val summary = monthGrid.pollenForDay(open.dateStr, shown.station)
            if (summary != open.pollenSummary) open.copy(pollenSummary = summary) else open
        }
    }

    companion object {
        const val DAY_CHECK_INTERVAL_MILLIS = 60_000L

        private const val RECENTLY_REMOVED_LIMIT = 16

        internal const val KEY_DAY = "calendar.selectedDay"
        internal const val KEY_DAY_PERSON = "calendar.selectedDayPerson"
        internal const val KEY_DAY_OPENING = "calendar.selectedDayOpening"

        internal const val KEY_LAST_OPENING = "calendar.lastOpening"

        fun resolveTakenEntryIds(
            logs: List<MedicationTakenLog>,
            entries: List<MedicationEntry>,
            date: String
        ): Set<Long> {
            return logs.filter { it.date == date }.map { log ->
                val matchingEntry = entries.find { medicationLogMatchesEntry(log, it) }
                matchingEntry?.id ?: log.medicationEntryId
            }.toSet()
        }

        fun medicationLogMatchesEntry(log: MedicationTakenLog, entry: MedicationEntry): Boolean {
            return log.medicationEntryId == entry.id ||
                    (entry.remoteId != null && log.medicationEntryId == entry.remoteId)
        }
    }
}
