package ee.nano.sync

import ee.nano.domain.model.*
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_CHILD
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_DEPENDENT
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.DiaryRemoteWrites
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.LinkedParentsData
import ee.nano.domain.sync.ListenerSettlement
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.usecase.LoadMeasuredPollenUseCase
import ee.nano.domain.usecase.UpdateMeasuredDateUseCase
import ee.nano.util.AppLog
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.updateAndGet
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
    private val diaryWrites: DiaryRemoteWrites,
    private val writes: RemoteWriteRouter,
    private val updateMeasuredDate: UpdateMeasuredDateUseCase,
    private val loadMeasured: LoadMeasuredPollenUseCase,
    private val clock: IClock,
    private val savedState: SavedStateHandle
) : ViewModel() {

    private val restoredPerson: PersonTarget? = personTargetFromSavedKey(savedState[KEY_ACTIVE_PERSON])

    private val restoredPeriod: SavedPeriod? = SavedPeriod.read(savedState)

    val profile: StateFlow<UserProfile> = profileStore.profileFlow

    private val selection = PersonSelectionState(contextRepo, personCache, syncAuth, linkedChildrenData, dependentsData)

    val selectedContext: StateFlow<SelectedAppContext> = selection.selectedContext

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
    val writeRejected:        StateFlow<Boolean>                        = diaryWrites.writeRejected

    val hasLinkedParents: StateFlow<Boolean> = linkedParentsData.hasLinkedParents

    val linkedParentsLoaded: StateFlow<Boolean> get() = linkedParentsData.linkedParentsLoaded

    val remoteOwnSymptomMarks: StateFlow<List<SymptomMark>> = ownRemoteData.remoteOwnSymptomMarks

    val remoteOwnMedicationEntries: StateFlow<List<MedicationEntry>> = ownRemoteData.remoteOwnMedicationEntries

    val remoteOwnMedicationRecords: StateFlow<List<MedicationRecord>> = ownRemoteData.remoteOwnMedicationRecords

    val remoteOwnMedicationTakenLogs: StateFlow<List<MedicationTakenLog>> = ownRemoteData.remoteOwnMedicationTakenLogs

    val remoteOwnQuickMarks: StateFlow<List<QuickMark>> = ownRemoteData.remoteOwnQuickMarks

    val remoteOwnDiaryEntries: StateFlow<List<DiaryEntry>> = ownRemoteData.remoteOwnDiaryEntries

    val remoteOwnDiaryDetails: StateFlow<List<DiaryEntryWithDetails>> = ownRemoteData.remoteOwnDiaryDetails

    val childrenMedicationEntries: StateFlow<Map<String, List<MedicationEntry>>> = linkedChildrenData.childrenMedicationEntries

    val childrenMedicationRecords: StateFlow<Map<String, List<MedicationRecord>>> = linkedChildrenData.childrenMedicationRecords

    val childrenMedicationTakenLogs: StateFlow<Map<String, List<MedicationTakenLog>>> = linkedChildrenData.childrenMedicationTakenLogs

    val dependentMedicationEntries: StateFlow<Map<String, List<MedicationEntry>>> = dependentsData.dependentMedicationEntries

    val dependentMedicationRecords: StateFlow<Map<String, List<MedicationRecord>>> = dependentsData.dependentMedicationRecords

    val dependentMedicationTakenLogs: StateFlow<Map<String, List<MedicationTakenLog>>> = dependentsData.dependentMedicationTakenLogs

    val selectedChildUids: StateFlow<Set<String>> = selection.selectedChildUids

    val selectedDependentIds: StateFlow<Set<String>> = selection.selectedDependentIds

    val showOwnData: StateFlow<Boolean> = selection.showOwnData

    private val _sharedStartDate = MutableStateFlow<String?>(
        contextRepo.selectedContext.value.dateRange.startIso ?: DateUtils.daysAgo(clock, DateRangePreset.DAYS_30.days - 1)
    )
    val sharedStartDate: StateFlow<String?> = _sharedStartDate.asStateFlow()

    private val _sharedEndDate = MutableStateFlow<String?>(contextRepo.selectedContext.value.dateRange.endIso ?: DateUtils.today(clock))
    val sharedEndDate: StateFlow<String?> = _sharedEndDate.asStateFlow()

    fun setSharedDateRange(start: String, end: String, useCustom: Boolean = true) {
        val range = DateRange.of(start, end)
        val normalizedStart = range.startIso ?: start
        val normalizedEnd = range.endIso ?: end
        _sharedStartDate.value = normalizedStart
        _sharedEndDate.value   = normalizedEnd
        contextRepo.transformContext { it.copy(dateRange = range, useCustomRange = useCustom) }
    }

    fun setDateRangePreset(preset: DateRangePreset) {
        val newRange = presetRange(preset, DateUtils.today(clock))
        _sharedStartDate.value = newRange.startIso
        _sharedEndDate.value   = newRange.endIso
        contextRepo.transformContext { it.copy(dateRangePreset = preset, useCustomRange = false, dateRange = newRange) }
    }

    private fun restorePeriod(period: SavedPeriod) {
        val custom = period.custom
        val range = if (custom != null) DateRange(custom.startIso, custom.endIso)
            else presetRange(period.preset, DateUtils.today(clock))
        _sharedStartDate.value = range.startIso
        _sharedEndDate.value = range.endIso
        contextRepo.transformContext { it.copy(dateRangePreset = period.preset, useCustomRange = custom != null, dateRange = range) }
    }

    fun followTodayInPresetPeriod(): Boolean {
        val today = DateUtils.today(clock)
        var moved = false
        contextRepo.transformContext { current ->
            val range = presetRange(current.dateRangePreset, today)
            moved = !current.useCustomRange && current.dateRange.isComplete && current.dateRange != range
            if (moved) current.copy(dateRange = range) else current
        }
        return moved
    }

    suspend fun followToday(intervalMillis: Long = DAY_CHECK_INTERVAL_MILLIS) {
        while (true) {
            followTodayInPresetPeriod()
            delay(intervalMillis)
        }
    }

    private fun presetRange(preset: DateRangePreset, today: String): DateRange {
        require(preset.days >= 1) { "A preset covers at least one day: $preset" }
        return DateRange.of(DateUtils.addDays(today, -(preset.days - 1)), today)
    }

    val allSymptoms: StateFlow<List<SymptomRecord>> = symptomCatalog.getAllSymptoms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val showSymptomsFlow: StateFlow<Boolean> = profileStore.showSymptomsFlow

    fun toggleShowSymptoms() {
        profileStore.setShowSymptoms(!profileStore.getShowSymptoms())
    }

    private val _monitoredSymptomIds = MutableStateFlow<Set<Long>>(profileStore.getMonitoredSymptomIds())
    val monitoredSymptomIds: StateFlow<Set<Long>> = _monitoredSymptomIds.asStateFlow()

    fun toggleMonitoredSymptom(id: Long) {
        val next = _monitoredSymptomIds.updateAndGet { current -> if (id in current) current - id else current + id }
        profileStore.setMonitoredSymptomIds(next)
        contextRepo.transformContext { it.copy(monitoredSymptomIds = next) }
    }

    fun clearMonitoredSymptoms() {
        _monitoredSymptomIds.value = emptySet()
        profileStore.setMonitoredSymptomIds(emptySet())
        contextRepo.transformContext { it.copy(monitoredSymptomIds = emptySet()) }
    }

    fun toggleMedicationCourse(courseId: Long) = changeChosenCourses { it.withCourseToggled(courseId) }

    fun showEveryMedicationCourse() = changeChosenCourses { it.withEveryCourse() }

    private fun changeChosenCourses(change: (SelectedAppContext) -> SelectedAppContext) {
        contextRepo.transformContext(change)
        profileStore.setChosenCourses(contextRepo.selectedContext.value.chosenCourses)
    }

    fun setLastMeasuredDate(
        date: String?,
        station: PollenStation = contextRepo.selectedContext.value.station
    ): Boolean = updateMeasuredDate.setLastMeasuredDate(date, station)

    fun setSelectedStation(station: PollenStation) {
        if (contextRepo.selectedContext.value.station == station) return
        profileStore.setSelectedStation(station.id)
        contextRepo.transformContext { it.copy(station = station, lastMeasuredDate = null) }
    }

    fun toggleOwnData(): Unit = selection.toggleOwnData()

    fun toggleChildSelection(uid: String): Unit = selection.toggleChildSelection(uid)

    fun toggleDependentSelection(id: String): Unit = selection.toggleDependentSelection(id)

    fun setActivePerson(target: PersonTarget): Unit = selection.setActivePerson(target)

    fun selectExclusivePerson(uid: String?): Unit = selection.selectExclusivePerson(uid)

    fun toggleDependentSymptomMark(dependentId: String, dateStr: String) { writes.toggleDependentSymptomMark(dependentId, dateStr) }

    fun uploadDependentSymptomMark(dependentId: String, mark: SymptomMark) { writes.uploadDependentSymptomMark(dependentId, mark) }

    fun deleteDependentSymptomMark(dependentId: String, markId: Long): Unit = writes.deleteDependentSymptomMark(dependentId, markId)

    fun dismissWriteRejected(): Unit = diaryWrites.dismissWriteRejected()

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

    fun deleteOwnRemoteSymptomMarkByDate(dateStr: String) { writes.deleteOwnRemoteSymptomMarkByDate(dateStr) }

    fun updateChildSymptomMark(childUid: String, mark: SymptomMark) { writes.updateChildSymptomMark(childUid, mark) }

    fun toggleChildSymptomMark(childUid: String, dateStr: String) { writes.toggleChildSymptomMark(childUid, dateStr) }

    init {
        viewModelScope.launch {
            contextRepo.selectedContext.collect {
                val previous = selection.selectedContext.value
                selection.mirror(it)
                followContext(previous, it)
                savedState[KEY_ACTIVE_PERSON] = it.activePerson.toSavedKey()
                SavedPeriod.of(it).write(savedState)
            }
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
                    personCache.savePersonAvatar(it.id, it.avatar)
                }
            }
        }
    }

    init {
        restoredPeriod?.takeIf { !it.matches(contextRepo.selectedContext.value) }?.let(::restorePeriod)
        restoredPerson?.takeIf { it != contextRepo.selectedContext.value.activePerson }?.let { restored ->
            selection.setActivePerson(restored)
            viewModelScope.launch { if (!stillExists(restored)) contextRepo.leaveIfActive(restored) }
        }
        publishLastMeasuredDate()
    }

    private fun publishLastMeasuredDate() {
        viewModelScope.launch {
            contextRepo.selectedContext
                .map { it.station to it.dateRangePreset }
                .distinctUntilChanged()
                .collectLatest { (station, preset) ->
                    val retries = MEASURED_DATE_RETRY_DELAYS_MS.iterator()
                    while (true) {
                        try {
                            updateMeasuredDate.setLastMeasuredDate(loadMeasured.latestMeasuredDay(preset, station), station)
                            break
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            AppLog.w(SYNC_VIEW_MODEL_LOG_TAG, "Last measured date load failed", e)
                            if (!retries.hasNext()) break
                            delay(retries.next())
                        }
                    }
                }
        }
    }

    private fun followContext(previous: SelectedAppContext, context: SelectedAppContext) {
        if (previous.dateRange != context.dateRange) {
            _sharedStartDate.value = context.dateRange.startIso
            _sharedEndDate.value = context.dateRange.endIso
        }
        if (previous.monitoredSymptomIds != context.monitoredSymptomIds) _monitoredSymptomIds.value = context.monitoredSymptomIds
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
        val MEASURED_DATE_RETRY_DELAYS_MS = listOf(30_000L, 120_000L, 600_000L)

        const val DAY_CHECK_INTERVAL_MILLIS = 60_000L

        const val KEY_ACTIVE_PERSON = "sync.activePerson"
    }
}
