package ee.nano.sync

import ee.nano.domain.model.*
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_CHILD
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_DEPENDENT
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.DiaryRemoteWrites
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.LinkedParentsData
import ee.nano.domain.sync.ListenerSettlement
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.RelationCommands
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.domain.sync.RelationsState
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.usecase.LoadForecastMarkOverlaysUseCase
import ee.nano.domain.usecase.UpdateMeasuredDateUseCase
import ee.nano.util.DateUtils
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal const val SYNC_VIEW_MODEL_LOG_TAG = "SyncViewModel"

class SyncViewModel(
    private val profileStore: IUserProfileRepository,
    private val personCache:  IPersonCacheRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val contextRepo:  ISelectedContextRepository,
    private val syncAuth: SyncAuthState,
    private val ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    private val linkedParentsData: LinkedParentsData,
    private val listenerSettlement: ListenerSettlement,
    private val relationsState: RelationsState,
    private val relationCommands: RelationCommands,
    private val diaryWrites: DiaryRemoteWrites,
    private val writes: RemoteWriteRouter,
    private val updateMeasuredDate: UpdateMeasuredDateUseCase,
    private val accountCommands: AccountCommands,
    private val loadForecastMarkOverlaysUseCase: LoadForecastMarkOverlaysUseCase,
    private val savedState: SavedStateHandle
) : ViewModel() {

    private val restoredPerson: PersonTarget? = personTargetFromSavedKey(savedState[KEY_ACTIVE_PERSON])

    private val restoredPeriod: SavedPeriod? = SavedPeriod.read(savedState)

    val profile: StateFlow<UserProfile> = profileStore.profileFlow
    
    private val selection = PersonSelectionState(contextRepo, personCache, syncAuth, linkedChildrenData, dependentsData) {
        reloadForecastMarkOverlays()
    }

    val selectedContext: StateFlow<SelectedAppContext> = selection.selectedContext

    fun getPersonName(uid: String?): String? = personCache.getPersonName(uid)

    val isFirebaseAvailable:  StateFlow<Boolean>                        = syncAuth.isAvailable
    val currentUid:           StateFlow<String?>                        = syncAuth.currentUid
    val linkedChildren:       StateFlow<List<LinkedChild>>              = linkedChildrenData.linkedChildren
    val linkedChildrenLoaded: StateFlow<Boolean>                        = linkedChildrenData.linkedChildrenLoaded
    val childrenQuickMarks:   StateFlow<Map<String, List<QuickMark>>>   = linkedChildrenData.childrenQuickMarks
    val childrenDiaryEntries: StateFlow<Map<String, List<DiaryEntry>>>  = linkedChildrenData.childrenDiaryEntries
    val childrenDiaryDetails: StateFlow<Map<String, List<DiaryEntryWithDetails>>> = linkedChildrenData.childrenDiaryDetails
    val childrenSymptomMarks: StateFlow<Map<String, List<SymptomMark>>> = linkedChildrenData.childrenSymptomMarks
    val dependents:           StateFlow<List<DependentPerson>>          = dependentsData.dependents
    val linkedParentsSettled: StateFlow<Boolean> get() = linkedParentsData.linkedParentsSettled
    val dependentsSettled:    StateFlow<Boolean> get() = dependentsData.dependentsSettled
    val settledListenerKeys:  StateFlow<Set<String>> get() = listenerSettlement.settledListenerKeys
    val dependentSymptomMarks: StateFlow<Map<String, List<SymptomMark>>> = dependentsData.dependentSymptomMarks
    val dependentQuickMarks:   StateFlow<Map<String, List<QuickMark>>>   = dependentsData.dependentQuickMarks
    val dependentDiaryDetails: StateFlow<Map<String, List<DiaryEntryWithDetails>>> = dependentsData.dependentDiaryDetails
    val lastError:            StateFlow<String?>                        = syncAuth.lastError
    val writeRejected:        StateFlow<Boolean>                        = diaryWrites.writeRejected

    val hasLinkedParents: StateFlow<Boolean> = linkedParentsData.hasLinkedParents

    val linkedParentsLoaded: StateFlow<Boolean> get() = linkedParentsData.linkedParentsLoaded

    val linkedParentsList: StateFlow<List<LinkedParent>> = linkedParentsData.linkedParentsList

    val remoteOwnSymptomMarks: StateFlow<List<SymptomMark>> = ownRemoteData.remoteOwnSymptomMarks

    val remoteOwnMedicationEntries: StateFlow<List<MedicationEntry>> = ownRemoteData.remoteOwnMedicationEntries

    val remoteOwnMedicationRecords: StateFlow<List<MedicationRecord>> = ownRemoteData.remoteOwnMedicationRecords

    val remoteOwnMedicationTakenLogs: StateFlow<List<MedicationTakenLog>> = ownRemoteData.remoteOwnMedicationTakenLogs

    val remoteOwnQuickMarks: StateFlow<List<QuickMark>> = ownRemoteData.remoteOwnQuickMarks

    val remoteOwnDiaryEntries: StateFlow<List<DiaryEntry>> = ownRemoteData.remoteOwnDiaryEntries

    val remoteOwnDiaryDetails: StateFlow<List<DiaryEntryWithDetails>> = ownRemoteData.remoteOwnDiaryDetails

    val hasOwnRemoteData: StateFlow<Boolean> = combine(
        remoteOwnSymptomMarks,
        remoteOwnQuickMarks,
        remoteOwnDiaryEntries,
        remoteOwnMedicationEntries,
        remoteOwnMedicationRecords,
        remoteOwnMedicationTakenLogs
    ) { flows ->
        flows.any { (it as? List<*>)?.isNotEmpty() == true }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val ownDataState: StateFlow<OwnDataState> = combine(
        currentUid, linkedParentsSettled, linkedParentsLoaded, hasLinkedParents,
        combine(settledListenerKeys, listenerSettlement.failedListenerKeys) { settled, failed -> settled to failed }
    ) { uid, settled, loaded, hasParents, (settledKeys, failedKeys) ->
        AccountDeletionReadiness(uid != null, settled, loaded, hasParents, settledKeys, failedKeys).state
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), OwnDataState.LOADING)

    private fun ownDataStateNow(): OwnDataState = AccountDeletionReadiness(
        currentUid.value != null, linkedParentsSettled.value, linkedParentsLoaded.value, hasLinkedParents.value,
        settledListenerKeys.value, listenerSettlement.failedListenerKeys.value
    ).state

    private fun hasOwnRemoteDataNow(): Boolean = listOf(
        remoteOwnSymptomMarks.value, remoteOwnQuickMarks.value, remoteOwnDiaryEntries.value,
        remoteOwnMedicationEntries.value, remoteOwnMedicationRecords.value, remoteOwnMedicationTakenLogs.value
    ).any { it.isNotEmpty() }

    fun reloadOwnData() = accountCommands.reloadOwnData()

    val childrenMedicationEntries: StateFlow<Map<String, List<MedicationEntry>>> = linkedChildrenData.childrenMedicationEntries

    val childrenMedicationRecords: StateFlow<Map<String, List<MedicationRecord>>> = linkedChildrenData.childrenMedicationRecords

    val childrenMedicationTakenLogs: StateFlow<Map<String, List<MedicationTakenLog>>> = linkedChildrenData.childrenMedicationTakenLogs

    val roleChangeRequests: StateFlow<List<RoleChangeRequest>> = relationsState.roleChangeRequests

    val accountDeletionRequests: StateFlow<List<AccountDeletionRequest>> = relationsState.accountDeletionRequests

    val systemMessages: StateFlow<List<SystemMessage>> = relationsState.systemMessages

    val roleChangePending: StateFlow<Boolean> = relationsState.roleChangePending

    val dependentMedicationEntries: StateFlow<Map<String, List<MedicationEntry>>> = dependentsData.dependentMedicationEntries

    val dependentMedicationRecords: StateFlow<Map<String, List<MedicationRecord>>> = dependentsData.dependentMedicationRecords

    val dependentMedicationTakenLogs: StateFlow<Map<String, List<MedicationTakenLog>>> = dependentsData.dependentMedicationTakenLogs

    val selectedChildUids: StateFlow<Set<String>> = selection.selectedChildUids

    val selectedDependentIds: StateFlow<Set<String>> = selection.selectedDependentIds

    val showOwnData: StateFlow<Boolean> = selection.showOwnData

    private val _sharedStartDate = MutableStateFlow<String?>(contextRepo.selectedContext.value.dateRange.startIso ?: DateUtils.daysAgo(29))
    val sharedStartDate: StateFlow<String?> = _sharedStartDate.asStateFlow()

    private val _sharedEndDate = MutableStateFlow<String?>(contextRepo.selectedContext.value.dateRange.endIso ?: DateUtils.today())
    val sharedEndDate: StateFlow<String?> = _sharedEndDate.asStateFlow()

    fun setSharedDateRange(start: String, end: String, useCustom: Boolean = true) {
        val range = DateRange.of(start, end)
        val normalizedStart = range.startIso ?: start
        val normalizedEnd = range.endIso ?: end
        _sharedStartDate.value = normalizedStart
        _sharedEndDate.value   = normalizedEnd
        contextRepo.updateContext(contextRepo.selectedContext.value.copy(
            dateRange = range,
            useCustomRange = useCustom
        ))
    }

    fun setDateRangePreset(preset: DateRangePreset) {
        val newRange = DateRange.of(DateUtils.daysAgo(preset.days - 1), DateUtils.today())
        _sharedStartDate.value = newRange.startIso
        _sharedEndDate.value   = newRange.endIso
        contextRepo.updateContext(contextRepo.selectedContext.value.copy(
            dateRangePreset = preset,
            useCustomRange = false,
            dateRange = newRange
        ))
    }

    private fun restorePeriod(period: SavedPeriod) {
        val custom = period.custom
        val range = if (custom != null) DateRange(custom.startIso, custom.endIso)
            else DateRange.of(DateUtils.daysAgo(period.preset.days - 1), DateUtils.today())
        _sharedStartDate.value = range.startIso
        _sharedEndDate.value = range.endIso
        contextRepo.updateContext(contextRepo.selectedContext.value.copy(
            dateRangePreset = period.preset,
            useCustomRange = custom != null,
            dateRange = range
        ))
    }

    fun setForecastDateRange(start: String, end: String): Unit = updateMeasuredDate.setForecastDateRange(start, end)

    val allSymptoms: StateFlow<List<SymptomRecord>> = symptomCatalog.getAllSymptoms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val showSymptomsFlow: StateFlow<Boolean> = profileStore.showSymptomsFlow

    fun toggleShowSymptoms() {
        profileStore.setShowSymptoms(!profileStore.getShowSymptoms())
    }

    private val _monitoredSymptomIds = MutableStateFlow<Set<Long>>(profileStore.getMonitoredSymptomIds())
    val monitoredSymptomIds: StateFlow<Set<Long>> = _monitoredSymptomIds.asStateFlow()

    private val _forecastTrendMarkedDates = MutableStateFlow<Set<String>>(emptySet())
    val forecastTrendMarkedDates: StateFlow<Set<String>> = _forecastTrendMarkedDates.asStateFlow()

    private val _forecastMarkIconsByDate = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val forecastMarkIconsByDate: StateFlow<Map<String, List<String>>> = _forecastMarkIconsByDate.asStateFlow()

    private val _forecastSymptomsByDate = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val forecastSymptomsByDate: StateFlow<Map<String, List<String>>> = _forecastSymptomsByDate.asStateFlow()

    private val _forecastMedicationPeriods = MutableStateFlow<List<MedicationPeriodDisplay>>(emptyList())
    val forecastMedicationPeriods: StateFlow<List<MedicationPeriodDisplay>> = _forecastMedicationPeriods.asStateFlow()

    private var forecastMarkOverlayRange: Pair<String, String>? = null

    fun toggleMonitoredSymptom(id: Long) {
        val current = _monitoredSymptomIds.value
        val next = if (id in current) current - id else current + id
        _monitoredSymptomIds.value = next
        profileStore.setMonitoredSymptomIds(next)
        contextRepo.updateContext(contextRepo.selectedContext.value.copy(monitoredSymptomIds = next))
        reloadForecastMarkOverlays()
    }

    fun clearMonitoredSymptoms() {
        _monitoredSymptomIds.value = emptySet()
        profileStore.setMonitoredSymptomIds(emptySet())
        contextRepo.updateContext(contextRepo.selectedContext.value.copy(monitoredSymptomIds = emptySet()))
        reloadForecastMarkOverlays()
    }

    private fun reloadForecastMarkOverlays() {
        forecastMarkOverlayRange?.let { (start, end) -> loadForecastMarkOverlays(start, end) }
    }

    fun loadForecastMarkOverlays(startDate: String?, endDate: String?) {
        if (startDate.isNullOrBlank() || endDate.isNullOrBlank()) {
            forecastMarkOverlayRange = null
            _forecastTrendMarkedDates.value = emptySet()
            _forecastMarkIconsByDate.value = emptyMap()
            _forecastSymptomsByDate.value = emptyMap()
            _forecastMedicationPeriods.value = emptyList()
            return
        }

        val normalized = DateRange.of(startDate, endDate)
        val start = normalized.startIso ?: startDate
        val end = normalized.endIso ?: endDate
        forecastMarkOverlayRange = start to end

        viewModelScope.launch {
            try {
                val symptomIds = _monitoredSymptomIds.value
                val activePerson = selectedContext.value.activePerson
                val symptomCatalogue = SyncedSymptomCatalogue(allSymptoms.value, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
                val overlays = loadForecastMarkOverlaysUseCase(
                    start, end, symptomIds, activePerson, symptomCatalogue::symptomsOf, symptomRecords = { symptomCatalogue.all }
                )

                _forecastTrendMarkedDates.value = overlays.trendMarkedDates
                _forecastMarkIconsByDate.value = overlays.markIconsByDate
                _forecastSymptomsByDate.value = overlays.symptomsByDate
                _forecastMedicationPeriods.value = overlays.medicationPeriods
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _forecastTrendMarkedDates.value = emptySet()
                _forecastMarkIconsByDate.value = emptyMap()
                _forecastSymptomsByDate.value = emptyMap()
                _forecastMedicationPeriods.value = emptyList()
            }
        }
    }

    val oieHeaderExpanded: StateFlow<Boolean> = savedState.getStateFlow(KEY_OIE_HEADER, false)
    val diaryHeaderExpanded: StateFlow<Boolean> = savedState.getStateFlow(KEY_DIARY_HEADER, false)
    val analysisHeaderExpanded: StateFlow<Boolean> = savedState.getStateFlow(KEY_ANALYSIS_HEADER, false)
    val forecastHeaderExpanded: StateFlow<Boolean> = savedState.getStateFlow(KEY_FORECAST_HEADER, false)

    fun setOieHeaderExpanded(expanded: Boolean) { savedState[KEY_OIE_HEADER] = expanded }
    fun setDiaryHeaderExpanded(expanded: Boolean) { savedState[KEY_DIARY_HEADER] = expanded }
    fun setAnalysisHeaderExpanded(expanded: Boolean) { savedState[KEY_ANALYSIS_HEADER] = expanded }
    fun setForecastHeaderExpanded(expanded: Boolean) { savedState[KEY_FORECAST_HEADER] = expanded }

    fun setLastMeasuredDate(
        date: String?,
        station: OieStation = contextRepo.selectedContext.value.station
    ): Boolean = updateMeasuredDate.setLastMeasuredDate(date, station)

    fun setSelectedStation(station: OieStation) {
        if (contextRepo.selectedContext.value.station == station) return
        profileStore.setSelectedStation(station.id)
        contextRepo.updateContext(contextRepo.selectedContext.value.copy(
            station = station,
            lastMeasuredDate = null
        ))
    }

    fun toggleOwnData(): Unit = selection.toggleOwnData()

    fun toggleChildSelection(uid: String): Unit = selection.toggleChildSelection(uid)

    fun selectAllChildren(): Unit = selection.selectAllChildren()

    fun deselectAllChildren(): Unit = selection.deselectAllChildren()

    fun toggleDependentSelection(id: String): Unit = selection.toggleDependentSelection(id)

    fun setActivePerson(target: PersonTarget): Unit = selection.setActivePerson(target)

    fun selectExclusivePerson(uid: String?): Unit = selection.selectExclusivePerson(uid)

    fun createDependent(nickname: String, avatar: String) {
        val parentUid = syncAuth.currentUid.value ?: return
        accountCommands.createDependent(parentUid, nickname, avatar)
    }

    fun updateDependent(id: String, nickname: String, avatar: String) {
        val parentUid = syncAuth.currentUid.value ?: return
        accountCommands.updateDependent(parentUid, id, nickname, avatar)
    }

    private val _deletingDependentIds = MutableStateFlow<Set<String>>(emptySet())
    val deletingDependentIds: StateFlow<Set<String>> = _deletingDependentIds.asStateFlow()

    fun deleteDependent(id: String) {
        val parentUid = syncAuth.currentUid.value ?: return
        if (id in _deletingDependentIds.value) return
        _deletingDependentIds.value = _deletingDependentIds.value + id
        viewModelScope.launch {
            try {
                if (!accountCommands.deleteDependent(parentUid, id)) return@launch
                selection.deselectDependent(id)
                selection.leaveIfActive(PersonTarget.ManagedDependent(id))
            } finally {
                _deletingDependentIds.value = _deletingDependentIds.value - id
            }
        }
    }

    fun toggleDependentSymptomMark(dependentId: String, dateStr: String): Unit = writes.toggleDependentSymptomMark(dependentId, dateStr)

    fun uploadDependentSymptomMark(dependentId: String, mark: SymptomMark): Unit = writes.uploadDependentSymptomMark(dependentId, mark)

    fun deleteDependentSymptomMark(dependentId: String, markId: Long): Unit = writes.deleteDependentSymptomMark(dependentId, markId)

    enum class PairingStatus { IDLE, GENERATED, SUCCESS, FAILED, EXPIRED }

    private val pairing = PairingController(viewModelScope, relationCommands) { uid ->
        selection.leaveIfActive(PersonTarget.LinkedChild(uid))
    }

    val pairingStatus: StateFlow<PairingStatus> = pairing.pairingStatus

    val pairingCode: StateFlow<String?> = pairing.pairingCode

    fun generatePairingCode(): Unit = pairing.generatePairingCode()

    suspend fun previewChildLinkByCode(code: String): ChildLinkPreview? = pairing.previewChildLinkByCode(code)

    suspend fun linkChildByCodeAndWait(code: String, allowExistingUpdate: Boolean = false): LinkedChild? =
        pairing.linkChildByCodeAndWait(code, allowExistingUpdate)

    fun linkChildByCode(code: String, allowExistingUpdate: Boolean = false): Unit = pairing.linkChildByCode(code, allowExistingUpdate)

    fun unlinkChild(uid: String): Unit = pairing.unlinkChild(uid)

    fun requestRoleChange() {
        relationCommands.requestRoleChange()
    }

    fun approveRoleChange(childUid: String) {
        relationCommands.approveRoleChange(childUid)
    }

    fun denyRoleChange(childUid: String) {
        relationCommands.denyRoleChange(childUid)
    }

    fun requestAccountDeletion() {
        relationCommands.requestAccountDeletion()
    }

    fun approveAccountDeletion(childUid: String) {
        relationCommands.approveAccountDeletion(childUid)
    }

    fun denyAccountDeletion(childUid: String) {
        relationCommands.denyAccountDeletion(childUid)
    }

    fun deleteMessage(messageId: String) {
        relationCommands.deleteMessage(messageId)
    }

    private val accountDeletion = AccountDeletionController(
        viewModelScope, accountCommands, profileStore, linkedParentsData, ::hasOwnRemoteDataNow, ::ownDataStateNow,
        contextRepo, selection,
        monitoredSymptoms = ResettableState(
            snapshot = { _monitoredSymptomIds.value.let { ids -> { _monitoredSymptomIds.value = ids } } },
            reset = { _monitoredSymptomIds.value = emptySet() }
        ),
        rangeAndOverlays = ResettableState(
            snapshot = {
                val sharedStartDate = _sharedStartDate.value
                val sharedEndDate = _sharedEndDate.value
                val forecastTrendMarkedDates = _forecastTrendMarkedDates.value
                val forecastMarkIconsByDate = _forecastMarkIconsByDate.value
                val restore: () -> Unit = {
                    _sharedStartDate.value = sharedStartDate
                    _sharedEndDate.value = sharedEndDate
                    _forecastTrendMarkedDates.value = forecastTrendMarkedDates
                    _forecastMarkIconsByDate.value = forecastMarkIconsByDate
                }
                restore
            },
            reset = {
                _sharedStartDate.value = null
                _sharedEndDate.value = null
                _forecastTrendMarkedDates.value = emptySet()
                _forecastMarkIconsByDate.value = emptyMap()
            }
        ),
        forecastHorizonDays = FORECAST_HORIZON_DAYS
    )

    val accountDeletionInProgress: StateFlow<Boolean> = accountDeletion.accountDeletionInProgress

    suspend fun deleteAccount(): Boolean = accountDeletion.deleteAccount()

    fun clearLastError(): Unit = syncAuth.clearLastError()
    fun dismissWriteRejected(): Unit = diaryWrites.dismissWriteRejected()

    fun saveProfile(profile: UserProfile) {
        val stored = profileStore.get()
        val role = if (profileStore.isSetupComplete()) stored.role else profile.role
        profileStore.save(profile.copy(role = role, isInactive = stored.isInactive, pendingDeletion = stored.pendingDeletion))
        accountCommands.uploadCurrentProfile()
    }

    fun selectedChildEntries(): List<DiaryEntry> =
        selectedChildUids.value.flatMap { uid ->
            childrenDiaryEntries.value[uid] ?: emptyList()
        }

    fun hasChildData(childUid: String): Boolean {
        val hasDiary = childrenDiaryEntries.value[childUid]?.isNotEmpty() == true
        val hasMarks = childrenSymptomMarks.value[childUid]?.isNotEmpty() == true
        val hasQuick = childrenQuickMarks.value[childUid]?.isNotEmpty() == true
        val hasMeds  = childrenMedicationEntries.value[childUid]?.isNotEmpty() == true
        return hasDiary || hasMarks || hasQuick || hasMeds
    }

    fun onSymptomMarkToggled(uid: String, insertedMark: SymptomMark?, deletedMarkId: Long?): Boolean =
        writes.onSymptomMarkToggled(uid, insertedMark, deletedMarkId)

    fun uploadQuickMark(mark: QuickMark, targetUid: String? = null): Unit = writes.uploadQuickMark(mark, targetUid)

    fun uploadQuickMarkCorrection(mark: QuickMark, targetUid: String? = null): Unit = writes.uploadQuickMarkCorrection(mark, targetUid)

    fun deleteQuickMarkRemote(markId: Long, targetUid: String? = null): Unit = writes.deleteQuickMarkRemote(markId, targetUid)

    fun uploadDiaryEntryFull(
        entry: DiaryEntry,
        symptoms: List<DiarySymptom>,
        allergens: List<AllergenEntry>,
        symptomRecords: List<SymptomRecord>,
        targetUid: String? = null
    ): Unit = writes.uploadDiaryEntryFull(entry, symptoms, allergens, symptomRecords, targetUid)

    fun deleteDiaryEntryRemote(entryId: Long, targetUid: String? = null): Unit = writes.deleteDiaryEntryRemote(entryId, targetUid)

    fun uploadMedicationEntry(entry: MedicationEntry, targetUid: String? = null, record: MedicationRecord? = null): Unit =
        writes.uploadMedicationEntry(entry, targetUid, record)

    fun deleteMedicationEntryRemote(entryId: Long, targetUid: String? = null): Unit = writes.deleteMedicationEntryRemote(entryId, targetUid)

    fun uploadMedicationRecord(record: MedicationRecord, targetUid: String? = null): Unit = writes.uploadMedicationRecord(record, targetUid)

    fun deleteMedicationRecordRemote(recordId: Long, targetUid: String? = null): Unit = writes.deleteMedicationRecordRemote(recordId, targetUid)

    fun uploadMedicationTakenLog(log: MedicationTakenLog, targetUid: String? = null): Unit = writes.uploadMedicationTakenLog(log, targetUid)

    fun deleteMedicationTakenLogRemote(logId: Long, targetUid: String? = null): Unit = writes.deleteMedicationTakenLogRemote(logId, targetUid)

    fun deleteOwnRemoteSymptomMarkByDate(dateStr: String): Unit = writes.deleteOwnRemoteSymptomMarkByDate(dateStr)

    fun updateChildSymptomMark(childUid: String, mark: SymptomMark): Unit = writes.updateChildSymptomMark(childUid, mark)

    fun toggleChildSymptomMark(childUid: String, dateStr: String): Unit = writes.toggleChildSymptomMark(childUid, dateStr)

    init {
        viewModelScope.launch {
            contextRepo.selectedContext.collect {
                selection.mirror(it)
                savedState[KEY_ACTIVE_PERSON] = it.activePerson.toSavedKey()
                SavedPeriod.of(it).write(savedState)
            }
        }

        viewModelScope.launch {
            linkedParentsList.collect { parents -> pairing.onLinkedParents(parents) }
        }

        viewModelScope.launch {
            linkedChildren.collect { children ->
                children.forEach { 
                    personCache.savePersonName(it.uid, it.nickname)
                    personCache.savePersonType(it.uid, TYPE_CHILD)
                    personCache.savePersonInactive(it.uid, it.isInactive)
                }
            }
        }
        viewModelScope.launch {
            dependents.collect { deps ->
                deps.forEach { 
                    personCache.savePersonName(it.id, it.nickname)
                    personCache.savePersonType(it.id, TYPE_DEPENDENT)
                }
            }
        }
    }

    init {
        restoredPeriod?.takeIf { !it.matches(contextRepo.selectedContext.value) }?.let(::restorePeriod)
        restoredPerson?.takeIf { it != contextRepo.selectedContext.value.activePerson }?.let { restored ->
            selection.setActivePerson(restored)
            viewModelScope.launch { if (!stillExists(restored)) selection.leaveIfActive(restored) }
        }
    }

    private suspend fun stillExists(target: PersonTarget): Boolean = when (target) {
        PersonTarget.Self -> true
        is PersonTarget.LinkedChild -> {
            linkedChildrenLoaded.first { it }
            linkedChildren.value.any { it.uid == target.uid }
        }
        is PersonTarget.ManagedDependent -> {
            dependentsSettled.first { it }
            dependents.value.any { it.id == target.id }
        }
    }

    internal companion object {
        private const val FORECAST_HORIZON_DAYS = UpdateMeasuredDateUseCase.FORECAST_HORIZON_DAYS

        const val KEY_ACTIVE_PERSON = "sync.activePerson"

        const val KEY_OIE_HEADER = "sync.oieHeaderExpanded"
        const val KEY_DIARY_HEADER = "sync.diaryHeaderExpanded"
        const val KEY_ANALYSIS_HEADER = "sync.analysisHeaderExpanded"
        const val KEY_FORECAST_HEADER = "sync.forecastHeaderExpanded"
    }
}
