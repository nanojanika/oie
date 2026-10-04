package ee.nano.sync

import ee.nano.domain.model.*
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPendingCleanupRepository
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
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.RelationCommands
import ee.nano.domain.sync.RelationsState
import ee.nano.domain.sync.SyncAuthState
import ee.nano.util.DateUtils
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.ui.analysis.SyncedSymptomCatalogue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ee.nano.util.AppLog

class SyncViewModel(
    private val profileStore: IUserProfileRepository,
    private val personCache:  IPersonCacheRepository,
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val pendingCleanups: IPendingCleanupRepository,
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
    private val medicationWrites: MedicationRemoteWrites,
    private val accountCommands: AccountCommands
) : ViewModel() {

    val profile: StateFlow<UserProfile> = profileStore.profileFlow
    
    private val _selectedContext = MutableStateFlow(contextRepo.selectedContext.value)
    val selectedContext: StateFlow<SelectedAppContext> = _selectedContext.asStateFlow()

    suspend fun getLocalMedicationEntry(id: Long): MedicationEntry? = medications.getMedicationEntry(id)
    suspend fun getLocalMedicationEntryByRemoteId(remoteId: Long): MedicationEntry? = medications.getMedicationEntryByRemoteId(remoteId)
    suspend fun getLocalMedicationRecord(id: Long): MedicationRecord? = medications.getMedicationRecord(id)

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

    private val _selectedChildUids = MutableStateFlow<Set<String>>(emptySet())
    val selectedChildUids: StateFlow<Set<String>> = _selectedChildUids

    private val _selectedDependentIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedDependentIds: StateFlow<Set<String>> = _selectedDependentIds

    private val _showOwnData = MutableStateFlow(true)
    val showOwnData: StateFlow<Boolean> = _showOwnData

    private val _sharedStartDate = MutableStateFlow<String?>(DateUtils.daysAgo(29))
    val sharedStartDate: StateFlow<String?> = _sharedStartDate

    private val _sharedEndDate = MutableStateFlow<String?>(DateUtils.today())
    val sharedEndDate: StateFlow<String?> = _sharedEndDate

    fun setSharedDateRange(start: String, end: String, useCustom: Boolean = true) {
        val range = DateRange.of(start, end)
        val normalizedStart = range.startIso ?: start
        val normalizedEnd = range.endIso ?: end
        _sharedStartDate.value = normalizedStart
        _sharedEndDate.value   = normalizedEnd
        contextRepo.updateContext(_selectedContext.value.copy(
            dateRange = range,
            useCustomRange = useCustom
        ))
    }

    fun setDateRangePreset(preset: DateRangePreset) {
        val newRange = DateRange.of(DateUtils.daysAgo(preset.days - 1), DateUtils.today())
        _sharedStartDate.value = newRange.startIso
        _sharedEndDate.value   = newRange.endIso
        contextRepo.updateContext(_selectedContext.value.copy(
            dateRangePreset = preset,
            useCustomRange = false,
            dateRange = newRange
        ))
    }

    fun setForecastDateRange(start: String, end: String) {
        val minDate = _selectedContext.value.lastMeasuredDate?.let { DateUtils.nextDay(it) } ?: DateUtils.today()
        val safeStart = if (start < minDate) minDate else start
        val maxEnd = DateUtils.addDays(safeStart, FORECAST_HORIZON_DAYS - 1)
        val safeEnd = when {
            end < safeStart -> safeStart
            end > maxEnd -> maxEnd
            else -> end
        }
        contextRepo.updateContext(_selectedContext.value.copy(
            forecastDateRange = DateRange.of(safeStart, safeEnd)
        ))
    }

    val allSymptoms: StateFlow<List<SymptomRecord>> = symptomCatalog.getAllSymptoms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val showSymptomsFlow: StateFlow<Boolean> = profileStore.showSymptomsFlow

    fun toggleShowSymptoms() {
        profileStore.setShowSymptoms(!profileStore.getShowSymptoms())
    }

    private val _monitoredSymptomIds = MutableStateFlow<Set<Long>>(profileStore.getMonitoredSymptomIds())
    val monitoredSymptomIds: StateFlow<Set<Long>> = _monitoredSymptomIds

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
        contextRepo.updateContext(_selectedContext.value.copy(monitoredSymptomIds = next))
        forecastMarkOverlayRange?.let { (start, end) -> loadForecastMarkOverlays(start, end) }
    }

    fun clearMonitoredSymptoms() {
        _monitoredSymptomIds.value = emptySet()
        profileStore.setMonitoredSymptomIds(emptySet())
        contextRepo.updateContext(_selectedContext.value.copy(monitoredSymptomIds = emptySet()))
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
                val activePerson = _selectedContext.value.activePerson
                val symptomCatalogue = SyncedSymptomCatalogue(allSymptoms.value, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
                fun List<DiaryEntryWithDetails>.resolved() = map { it.copy(symptoms = symptomCatalogue.symptomsOf(it)) }
                val childDetails = (activePerson as? PersonTarget.LinkedChild)
                    ?.let { childrenDiaryDetails.value[it.uid]?.resolved() }
                val ownRemoteDetails = remoteOwnDiaryDetails.value.resolved()
                val symptomRecords = symptomCatalogue.all
                
                val trendDates: Set<String>
                val mergedIcons: Map<String, List<String>>
                val symptomsMap: Map<String, List<String>>
                val medPeriods: List<MedicationPeriodDisplay>

                when (activePerson) {
                    is PersonTarget.LinkedChild -> {
                        val uid = activePerson.uid
                        trendDates = when {
                            symptomIds.isEmpty() -> {
                                val smDates = childrenSymptomMarks.value[uid]
                                    ?.filter { it.date in start..end }?.map { it.date }?.toSet() ?: emptySet()
                                val deDates = childrenDiaryEntries.value[uid]
                                    ?.filter { it.date in start..end }?.map { it.date }?.toSet() ?: emptySet()
                                smDates + deDates
                            }
                            else -> {
                                val smDates = if (-1L in symptomIds) {
                                    childrenSymptomMarks.value[uid]
                                        ?.filter { it.date in start..end }?.map { it.date }?.toSet() ?: emptySet()
                                } else emptySet()
                                
                                val specificIds = symptomIds.filter { it > 0 }
                                val deDates = if (specificIds.isNotEmpty()) {
                                    childDetails
                                        ?.filter { detail ->
                                            detail.entry.date in start..end && detail.symptoms.any { s -> s.symptomId in specificIds }
                                        }
                                        ?.map { it.entry.date }?.toSet() ?: emptySet()
                                } else emptySet()
                                smDates + deDates
                            }
                        }
                        
                        val qmIcons = if (symptomIds.isEmpty() || -1L in symptomIds) {
                            childrenQuickMarks.value[uid]
                                ?.filter { it.date in start..end }
                                ?.groupBy({ it.date }, { it.icon }) ?: emptyMap()
                        } else emptyMap()

                        val deIcons = childDetails
                            ?.filter { detail ->
                                detail.entry.date in start..end && (symptomIds.isEmpty() || detail.symptoms.any { it.symptomId in symptomIds })
                            }
                            ?.flatMap { detail -> 
                                val icons = detail.symptoms
                                    .filter { symptomIds.isEmpty() || it.symptomId in symptomIds }
                                    .mapNotNull { s -> symptomRecords.find { it.id == s.symptomId }?.icon }
                                icons.map { detail.entry.date to it }
                            }
                            ?.groupBy({ it.first }, { it.second }) ?: emptyMap()
                        mergedIcons = mergeIconMaps(deIcons, qmIcons)

                        symptomsMap = childDetails
                            ?.filter { detail ->
                                detail.entry.date in start..end && (symptomIds.isEmpty() || detail.symptoms.any { it.symptomId in symptomIds })
                            }
                            ?.flatMap { detail ->
                                val symStrings = detail.symptoms
                                    .filter { symptomIds.isEmpty() || it.symptomId in symptomIds }
                                    .mapNotNull { s ->
                                        symptomRecords.find { it.id == s.symptomId }?.let { record ->
                                            "${record.icon} ${record.nameEt}"
                                        }
                                    }
                                symStrings.map { detail.entry.date to it }
                            }
                            ?.groupBy({ it.first }, { it.second })
                            ?.mapValues { it.value.distinct() } ?: emptyMap()

                        val extEntries = childrenMedicationEntries.value[uid]?.filter { entry ->
                            entry.startDate <= end && (entry.endDate == null || entry.endDate >= start)
                        } ?: emptyList()
                        val extRecords = childrenMedicationRecords.value[uid]?.associateBy { it.id } ?: emptyMap()
                        medPeriods = extEntries.mapNotNull { entry ->
                            val record = extRecords[entry.medicationId] ?: return@mapNotNull null
                            MedicationPeriodDisplay(
                                medicationName       = record.name,
                                isCustom             = record.isCustom,
                                category             = record.category,
                                startDate            = entry.startDate,
                                endDate              = entry.endDate,
                                status               = entry.status,
                                reminderType         = entry.reminderType,
                                reminderIntervalDays = entry.reminderIntervalDays,
                                reminderWeekdays     = entry.reminderWeekdays
                            )
                        }
                    }
                    is PersonTarget.ManagedDependent -> {
                        val depId = activePerson.id
                        trendDates = if (symptomIds.isEmpty() || -1L in symptomIds) {
                            dependentSymptomMarks.value[depId]
                                ?.filter { it.date in start..end }?.map { it.date }?.toSet() ?: emptySet()
                        } else emptySet()
                        mergedIcons = emptyMap()
                        symptomsMap = emptyMap()

                        val extEntries = dependentMedicationEntries.value[depId]?.filter { entry ->
                            entry.startDate <= end && (entry.endDate == null || entry.endDate >= start)
                        } ?: emptyList()
                        val extRecords = dependentMedicationRecords.value[depId]?.associateBy { it.id } ?: emptyMap()
                        medPeriods = extEntries.mapNotNull { entry ->
                            val record = extRecords[entry.medicationId] ?: return@mapNotNull null
                            MedicationPeriodDisplay(
                                medicationName       = record.name,
                                isCustom             = record.isCustom,
                                category             = record.category,
                                startDate            = entry.startDate,
                                endDate              = entry.endDate,
                                status               = entry.status,
                                reminderType         = entry.reminderType,
                                reminderIntervalDays = entry.reminderIntervalDays,
                                reminderWeekdays     = entry.reminderWeekdays
                            )
                        }
                    }
                    PersonTarget.Self -> {
                        val hasParents = hasLinkedParents.value
                        
                        if (hasParents) {
                            trendDates = when {
                                symptomIds.isEmpty() -> {
                                    val smDates = remoteOwnSymptomMarks.value.filter { it.date in start..end }.map { it.date }.toSet()
                                    val deDates = remoteOwnDiaryEntries.value.filter { it.date in start..end }.map { it.date }.toSet()
                                    smDates + deDates
                                }
                                else -> {
                                    val smDates = if (-1L in symptomIds) {
                                        remoteOwnSymptomMarks.value.filter { it.date in start..end }.map { it.date }.toSet()
                                    } else emptySet()
                                    
                                    val specificIds = symptomIds.filter { it > 0 }
                                    val deDates = if (specificIds.isNotEmpty()) {
                                        ownRemoteDetails
                                            .filter { detail ->
                                                detail.entry.date in start..end && detail.symptoms.any { s -> s.symptomId in specificIds }
                                            }
                                            .map { it.entry.date }.toSet()
                                    } else emptySet()
                                    smDates + deDates
                                }
                            }
                            
                            val qmIcons = if (symptomIds.isEmpty() || -1L in symptomIds) {
                                remoteOwnQuickMarks.value
                                    .filter { it.date in start..end }
                                    .groupBy({ it.date }, { it.icon })
                            } else emptyMap()

                            val deIcons = ownRemoteDetails
                                .filter { detail ->
                                    detail.entry.date in start..end && (symptomIds.isEmpty() || detail.symptoms.any { it.symptomId in symptomIds })
                                }
                                .flatMap { detail ->
                                    val icons = detail.symptoms
                                        .filter { symptomIds.isEmpty() || it.symptomId in symptomIds }
                                        .mapNotNull { s -> symptomRecords.find { it.id == s.symptomId }?.icon }
                                    icons.map { detail.entry.date to it }
                                }
                                .groupBy({ it.first }, { it.second })
                            mergedIcons = mergeIconMaps(deIcons, qmIcons)

                            symptomsMap = ownRemoteDetails
                                .filter { detail ->
                                    detail.entry.date in start..end && (symptomIds.isEmpty() || detail.symptoms.any { it.symptomId in symptomIds })
                                }
                                .flatMap { detail ->
                                    val symStrings = detail.symptoms
                                        .filter { symptomIds.isEmpty() || it.symptomId in symptomIds }
                                        .mapNotNull { s ->
                                            symptomRecords.find { it.id == s.symptomId }?.let { record ->
                                                "${record.icon} ${record.nameEt}"
                                            }
                                        }
                                    symStrings.map { detail.entry.date to it }
                                }
                                .groupBy({ it.first }, { it.second })
                                .mapValues { it.value.distinct() }

                            val extEntries = remoteOwnMedicationEntries.value.filter { entry ->
                                entry.startDate <= end && (entry.endDate == null || entry.endDate >= start)
                            }
                            val extRecords = remoteOwnMedicationRecords.value.associateBy { it.id }
                            medPeriods = extEntries.mapNotNull { entry ->
                                val record = extRecords[entry.medicationId] ?: return@mapNotNull null
                                MedicationPeriodDisplay(
                                    medicationName       = record.name,
                                    isCustom             = record.isCustom,
                                    category             = record.category,
                                    startDate            = entry.startDate,
                                    endDate              = entry.endDate,
                                    status               = entry.status,
                                    reminderType         = entry.reminderType,
                                    reminderIntervalDays = entry.reminderIntervalDays,
                                    reminderWeekdays     = entry.reminderWeekdays
                                )
                            }
                        } else {
                            trendDates = when {
                                symptomIds.isEmpty() -> {
                                    dayMarks.getMarkedDatesInRange(start, end, null).toSet()
                                }
                                else -> {
                                    val smDates = if (-1L in symptomIds) {
                                        dayMarks.getMarkedDatesInRange(start, end, null).toSet()
                                    } else emptySet()
                                    
                                    val specificIds = symptomIds.filter { it > 0 }
                                    val deDates = if (specificIds.isNotEmpty()) {
                                        diaryEntries.getDatesWithSymptomsInRange(specificIds, start, end, null).toSet()
                                    } else emptySet()
                                    
                                    smDates + deDates
                                }
                            }

                            val entriesById = diaryEntries.getEntriesInRange(start, end, null).associateBy { it.id }
                            val symptomsById = symptomCatalog.getAllSymptomsOnce().associateBy { it.id }

                            val symptomIconsByDate = if (symptomIds.isEmpty() || symptomIds.any { it > 0 }) {
                                diaryEntries.getDiarySymptomsInRange(start, end, null)
                                    .filter { symptomIds.isEmpty() || it.symptomId in symptomIds }
                                    .mapNotNull { symptom ->
                                        val date = entriesById[symptom.diaryEntryId]?.date ?: return@mapNotNull null
                                        val icon = symptomsById[symptom.symptomId]?.icon ?: return@mapNotNull null
                                        date to icon
                                    }
                                    .groupBy({ it.first }, { it.second })
                                    .mapValues { (_, icons) -> icons.distinct() }
                            } else emptyMap()

                            val quickMarkIconsByDate = if (symptomIds.isEmpty() || -1L in symptomIds) {
                                dayMarks.getQuickMarksInRange(start, end, null)
                                    .groupBy { it.date }
                                    .mapValues { (_, marks) -> marks.map { it.icon }.distinct() }
                            } else emptyMap()
                            mergedIcons = mergeIconMaps(symptomIconsByDate, quickMarkIconsByDate)

                            val diarySymptoms = diaryEntries.getDiarySymptomsInRange(start, end, null)
                            val specificIds = symptomIds.filter { it > 0 }
                            val filteredDiarySymptoms = when {
                                symptomIds.isEmpty() -> diarySymptoms
                                specificIds.isNotEmpty() -> diarySymptoms.filter { it.symptomId in specificIds }
                                else -> emptyList()
                            }
                            symptomsMap = filteredDiarySymptoms
                                .mapNotNull { ds ->
                                    val date = entriesById[ds.diaryEntryId]?.date ?: return@mapNotNull null
                                    val record = symptomsById[ds.symptomId] ?: return@mapNotNull null
                                    date to "${record.icon} ${record.nameEt}"
                                }
                                .groupBy({ it.first }, { it.second })
                                .mapValues { it.value.distinct() }

                            val localEntries = medications.getMedicationEntriesInRange(start, end, null)
                            val localRecords = medications.getAllMedicationsOnce(null).associateBy { it.id }
                            medPeriods = localEntries.mapNotNull { entry ->
                                val record = localRecords[entry.medicationId] ?: return@mapNotNull null
                                MedicationPeriodDisplay(
                                    medicationName       = record.name,
                                    isCustom             = record.isCustom,
                                    category             = record.category,
                                    startDate            = entry.startDate,
                                    endDate              = entry.endDate,
                                    status               = entry.status,
                                    reminderType         = entry.reminderType,
                                    reminderIntervalDays = entry.reminderIntervalDays,
                                    reminderWeekdays     = entry.reminderWeekdays
                                )
                            }
                        }
                    }
                }

                _forecastTrendMarkedDates.value = trendDates
                _forecastMarkIconsByDate.value = mergedIcons
                _forecastSymptomsByDate.value = symptomsMap
                _forecastMedicationPeriods.value = medPeriods
            } catch (_: Exception) {
                _forecastTrendMarkedDates.value = emptySet()
                _forecastMarkIconsByDate.value = emptyMap()
                _forecastSymptomsByDate.value = emptyMap()
                _forecastMedicationPeriods.value = emptyList()
            }
        }
    }

    private val _oieHeaderExpanded = MutableStateFlow(false)
    val oieHeaderExpanded: StateFlow<Boolean> = _oieHeaderExpanded

    private val _diaryHeaderExpanded = MutableStateFlow(false)
    val diaryHeaderExpanded: StateFlow<Boolean> = _diaryHeaderExpanded

    private val _analysisHeaderExpanded = MutableStateFlow(false)
    val analysisHeaderExpanded: StateFlow<Boolean> = _analysisHeaderExpanded

    private val _forecastHeaderExpanded = MutableStateFlow(false)
    val forecastHeaderExpanded: StateFlow<Boolean> = _forecastHeaderExpanded

    fun setOieHeaderExpanded(expanded: Boolean) { _oieHeaderExpanded.value = expanded }
    fun setDiaryHeaderExpanded(expanded: Boolean) { _diaryHeaderExpanded.value = expanded }
    fun setAnalysisHeaderExpanded(expanded: Boolean) { _analysisHeaderExpanded.value = expanded }
    fun setForecastHeaderExpanded(expanded: Boolean) { _forecastHeaderExpanded.value = expanded }

    fun setLastMeasuredDate(
        date: String?,
        station: OieStation = _selectedContext.value.station
    ): Boolean {
        if (_selectedContext.value.station != station) return false
        if (_selectedContext.value.lastMeasuredDate == date) return true
        contextRepo.updateContext(_selectedContext.value.copy(lastMeasuredDate = date))
        
        if (date != null) {
            val nextDay = DateUtils.nextDay(date)
            val currentRange = _selectedContext.value.forecastDateRange
            
            val start = currentRange.startIso
            if (start != nextDay) {
                val end = currentRange.endIso ?: DateUtils.daysAhead(FORECAST_HORIZON_DAYS - 1)
                setForecastDateRange(nextDay, end)
            }
        }
        return true
    }

    fun setSelectedStation(station: OieStation) {
        if (_selectedContext.value.station == station) return
        profileStore.setSelectedStation(station.id)
        contextRepo.updateContext(_selectedContext.value.copy(
            station = station,
            lastMeasuredDate = null
        ))
    }

    fun toggleOwnData() {
        if (_selectedContext.value.activePerson == PersonTarget.Self) {
            _showOwnData.value = true
        } else {
            setActivePerson(PersonTarget.Self)
        }
    }

    fun toggleChildSelection(uid: String) {
        if (_selectedContext.value.activePerson == PersonTarget.LinkedChild(uid)) {
            setActivePerson(PersonTarget.Self)
        } else {
            setActivePerson(PersonTarget.LinkedChild(uid))
        }
    }

    fun selectAllChildren() {
        _selectedChildUids.value = linkedChildren.value.map { it.uid }.toSet()
    }

    fun deselectAllChildren() {
        _selectedChildUids.value = emptySet()
    }

    fun toggleDependentSelection(id: String) {
        if (_selectedContext.value.activePerson == PersonTarget.ManagedDependent(id)) {
            setActivePerson(PersonTarget.Self)
        } else {
            setActivePerson(PersonTarget.ManagedDependent(id))
        }
    }

    fun setActivePerson(target: PersonTarget) {
        when (target) {
            PersonTarget.Self -> {
                _selectedChildUids.value = emptySet()
                _selectedDependentIds.value = emptySet()
                _showOwnData.value = true
            }
            is PersonTarget.LinkedChild -> {
                _selectedChildUids.value = setOf(target.uid)
                _selectedDependentIds.value = emptySet()
                _showOwnData.value = false
            }
            is PersonTarget.ManagedDependent -> {
                _selectedDependentIds.value = setOf(target.id)
                _selectedChildUids.value = emptySet()
                _showOwnData.value = false
            }
        }
        contextRepo.updateContext(_selectedContext.value.copy(activePerson = target))
        forecastMarkOverlayRange?.let { (start, end) -> loadForecastMarkOverlays(start, end) }
    }

    fun selectExclusivePerson(uid: String?) {
        val currentUidVal = syncAuth.currentUid.value
        AppLog.d("SyncViewModel") { "selectExclusivePerson: targetUid=$uid, currentUid=$currentUidVal" }
        
        if (uid.isNullOrBlank() || (currentUidVal != null && uid == currentUidVal)) {
            AppLog.d("SyncViewModel") { "Selecting Self" }
            setActivePerson(PersonTarget.Self)
            return
        }

        if (linkedChildren.value.any { it.uid == uid }) {
            setActivePerson(PersonTarget.LinkedChild(uid))
            return
        }
        if (dependents.value.any { it.id == uid }) {
            setActivePerson(PersonTarget.ManagedDependent(uid))
            return
        }

        val cachedType = personCache.getPersonType(uid)
        if (cachedType == TYPE_CHILD) {
            setActivePerson(PersonTarget.LinkedChild(uid))
            return
        }
        if (cachedType == TYPE_DEPENDENT) {
            setActivePerson(PersonTarget.ManagedDependent(uid))
            return
        }

        setActivePerson(PersonTarget.LinkedChild(uid))
    }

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
                _selectedDependentIds.value = _selectedDependentIds.value - id
                if (_selectedContext.value.activePerson == PersonTarget.ManagedDependent(id)) {
                    setActivePerson(PersonTarget.Self)
                }
            } finally {
                _deletingDependentIds.value = _deletingDependentIds.value - id
            }
        }
    }

    fun toggleDependentSymptomMark(dependentId: String, dateStr: String) {
        if (!canWriteFor(dependentId)) return
        val parentUid = syncAuth.currentUid.value ?: return
        toggleRemoteDateItem(
            items = dependentSymptomMarks.value[dependentId].orEmpty(),
            dateStr = dateStr,
            itemDate = SymptomMark::date,
            itemId = SymptomMark::id,
            create = { newRemoteSymptomMark(dateStr) },
            delete = { markId -> diaryWrites.deleteDependentSymptomMark(parentUid, dependentId, markId) },
            insert = { mark -> diaryWrites.uploadDependentSymptomMark(parentUid, dependentId, mark) }
        )
    }

    fun uploadDependentSymptomMark(dependentId: String, mark: SymptomMark) {
        if (!canWriteFor(dependentId)) return
        val parentUid = syncAuth.currentUid.value ?: return
        diaryWrites.uploadDependentSymptomMark(parentUid, dependentId, mark)
    }

    fun deleteDependentSymptomMark(dependentId: String, markId: Long) {
        if (!canWriteFor(dependentId)) return
        val parentUid = syncAuth.currentUid.value ?: return
        diaryWrites.deleteDependentSymptomMark(parentUid, dependentId, markId)
    }

    enum class PairingStatus { IDLE, GENERATED, SUCCESS, FAILED, EXPIRED }

    private val _pairingStatus = MutableStateFlow(PairingStatus.IDLE)
    val pairingStatus: StateFlow<PairingStatus> = _pairingStatus.asStateFlow()

    private var pairingTimeoutJob: Job? = null

    private val _pairingCode = MutableStateFlow<String?>(null)
    val pairingCode: StateFlow<String?> = _pairingCode

    fun generatePairingCode() {
        viewModelScope.launch {
            val code = relationCommands.generatePairingCode()
            _pairingCode.value = code
            if (code != null) {
                _pairingStatus.value = PairingStatus.GENERATED
                relationCommands.listenToPairingCodeDeletion(code) {
                    if (_pairingStatus.value == PairingStatus.GENERATED) {
                        _pairingStatus.value = PairingStatus.FAILED
                    }
                }
                startPairingTimeout()
            }
        }
    }

    private fun startPairingTimeout() {
        pairingTimeoutJob?.cancel()
        pairingTimeoutJob = viewModelScope.launch {
            delay(10 * 60 * 1000)
            if (_pairingStatus.value == PairingStatus.GENERATED) {
                _pairingStatus.value = PairingStatus.EXPIRED
            }
        }
    }

    suspend fun previewChildLinkByCode(code: String): ChildLinkPreview? =
        relationCommands.previewChildByCode(code.uppercase())

    suspend fun linkChildByCodeAndWait(code: String, allowExistingUpdate: Boolean = false): LinkedChild? =
        relationCommands.linkChildByCode(code.uppercase(), allowExistingUpdate)

    fun linkChildByCode(code: String, allowExistingUpdate: Boolean = false) {
        viewModelScope.launch {
            relationCommands.linkChildByCode(code.uppercase(), allowExistingUpdate)
        }
    }

    fun unlinkChild(uid: String) {
        relationCommands.unlinkChild(uid)
        if (_selectedContext.value.activePerson == PersonTarget.LinkedChild(uid)) {
            setActivePerson(PersonTarget.Self)
        }
    }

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

    private val _accountDeletionInProgress = MutableStateFlow(false)
    val accountDeletionInProgress: StateFlow<Boolean> = _accountDeletionInProgress.asStateFlow()

    suspend fun deleteAccount(): Boolean {
        val currentProfile = profile.value
        val hasData = hasOwnRemoteData.value

        if (currentProfile.isChild && hasLinkedParents.value && !currentProfile.isInactive && hasData) {
            return false
        }
        if (_accountDeletionInProgress.value) return false
        _accountDeletionInProgress.value = true

        val snapshot = UiResetSnapshot(
            monitoredSymptomIds = _monitoredSymptomIds.value,
            selectedChildUids = _selectedChildUids.value,
            selectedDependentIds = _selectedDependentIds.value,
            showOwnData = _showOwnData.value,
            sharedStartDate = _sharedStartDate.value,
            sharedEndDate = _sharedEndDate.value,
            forecastTrendMarkedDates = _forecastTrendMarkedDates.value,
            forecastMarkIconsByDate = _forecastMarkIconsByDate.value,
            context = contextRepo.selectedContext.value
        )
        val emptyProfile = UserProfile()
        _monitoredSymptomIds.value = emptySet()
        _selectedChildUids.value = emptySet()
        _selectedDependentIds.value = emptySet()
        _showOwnData.value = true
        _sharedStartDate.value = null
        _sharedEndDate.value = null
        _forecastTrendMarkedDates.value = emptySet()
        _forecastMarkIconsByDate.value = emptyMap()

        contextRepo.updateContext(SelectedAppContext(
            activePerson = PersonTarget.Self,
            station = OieStation.fromIdOrDefault(emptyProfile.selectedStation),
            dateRange = DateRange(),
            dateRangePreset = DateRangePreset.DAYS_30,
            useCustomRange = false,
            monitoredSymptomIds = emptySet(),
            forecastDateRange = DateRange.of(DateUtils.today(), DateUtils.daysAhead(FORECAST_HORIZON_DAYS - 1))
        ))

        return viewModelScope.async {
            var deleted = false
            try {
                deleted = accountCommands.deleteAccount()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w("SyncViewModel", "deleteAccount failed", e)
            } finally {
                try {
                    if (!deleted) snapshot.restore()
                } catch (e: Exception) {
                    AppLog.w("SyncViewModel", "Restoring after a failed account deletion failed", e)
                } finally {
                    _accountDeletionInProgress.value = false
                }
            }
            deleted
        }.await()
    }

    private inner class UiResetSnapshot(
        val monitoredSymptomIds: Set<Long>,
        val selectedChildUids: Set<String>,
        val selectedDependentIds: Set<String>,
        val showOwnData: Boolean,
        val sharedStartDate: String?,
        val sharedEndDate: String?,
        val forecastTrendMarkedDates: Set<String>,
        val forecastMarkIconsByDate: Map<String, List<String>>,
        val context: SelectedAppContext
    ) {
        fun restore() {
            _monitoredSymptomIds.value = monitoredSymptomIds
            _selectedChildUids.value = selectedChildUids
            _selectedDependentIds.value = selectedDependentIds
            _showOwnData.value = showOwnData
            _sharedStartDate.value = sharedStartDate
            _sharedEndDate.value = sharedEndDate
            _forecastTrendMarkedDates.value = forecastTrendMarkedDates
            _forecastMarkIconsByDate.value = forecastMarkIconsByDate
            contextRepo.updateContext(context)
        }
    }

    fun clearLastError() = syncAuth.clearLastError()
    fun dismissWriteRejected() = diaryWrites.dismissWriteRejected()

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

    fun onSymptomMarkToggled(uid: String, insertedMark: SymptomMark?, deletedMarkId: Long?) {
        if (!canWriteFor(uid.ifBlank { null })) return
        val currentUid = syncAuth.currentUid.value ?: return
        val targetUid  = uid.ifBlank { currentUid }
        if (insertedMark != null) {
            diaryWrites.uploadSymptomMark(targetUid, insertedMark)
        } else if (deletedMarkId != null) {
            diaryWrites.deleteSymptomMarkRemote(targetUid, deletedMarkId)
        }
    }

    fun uploadQuickMark(mark: QuickMark, targetUid: String? = null) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        diaryWrites.uploadQuickMark(uid, mark)
    }

    fun uploadQuickMarkCorrection(mark: QuickMark, targetUid: String? = null) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        diaryWrites.uploadQuickMark(uid, mark, isCorrection = true)
    }

    fun deleteQuickMarkRemote(markId: Long, targetUid: String? = null) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        diaryWrites.deleteQuickMarkRemote(uid, markId)
    }

    fun uploadDiaryEntryFull(
        entry: DiaryEntry,
        symptoms: List<DiarySymptom>,
        allergens: List<AllergenEntry>,
        symptomRecords: List<SymptomRecord>,
        targetUid: String? = null
    ) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        diaryWrites.uploadDiaryEntryFull(uid, entry, symptoms, allergens, symptomRecords)
    }

    fun deleteDiaryEntryRemote(entryId: Long, targetUid: String? = null) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        diaryWrites.deleteDiaryEntryRemote(uid, entryId)
    }

    fun uploadMedicationEntry(entry: MedicationEntry, targetUid: String? = null, record: MedicationRecord? = null) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        medicationWrites.uploadMedicationEntry(uid, entry, record)
    }

    fun deleteMedicationEntryRemote(entryId: Long, targetUid: String? = null) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        medicationWrites.deleteMedicationEntryRemote(uid, entryId)
    }

    fun uploadMedicationRecord(record: MedicationRecord, targetUid: String? = null) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        medicationWrites.uploadMedicationRecord(uid, record)
    }

    fun deleteMedicationRecordRemote(recordId: Long, targetUid: String? = null) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        medicationWrites.deleteMedicationRecordRemote(uid, recordId)
    }

    fun uploadMedicationTakenLog(log: MedicationTakenLog, targetUid: String? = null) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        medicationWrites.uploadMedicationTakenLog(uid, log)
    }

    fun deleteMedicationTakenLogRemote(logId: Long, targetUid: String? = null) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        medicationWrites.deleteMedicationTakenLogRemote(uid, logId)
    }

    fun deleteOwnRemoteSymptomMarkByDate(dateStr: String) {
        if (!canWriteFor(null)) return
        val mark = remoteOwnSymptomMarks.value.find { it.date == dateStr } ?: return
        val uid  = syncAuth.currentUid.value ?: return
        diaryWrites.deleteSymptomMarkRemote(uid, mark.id)
    }

    fun deleteSymptomMarkRemoteUngated(uid: String, markId: Long) = diaryWrites.deleteSymptomMarkRemote(uid, markId)

    fun updateChildSymptomMark(childUid: String, mark: SymptomMark) {
        if (!canWriteFor(childUid)) return
        diaryWrites.uploadSymptomMark(childUid, mark)
    }

    fun toggleChildSymptomMark(childUid: String, dateStr: String) {
        if (!canWriteFor(childUid)) return
        toggleRemoteDateItem(
            items = childrenSymptomMarks.value[childUid].orEmpty(),
            dateStr = dateStr,
            itemDate = SymptomMark::date,
            itemId = SymptomMark::id,
            create = { newRemoteSymptomMark(dateStr) },
            delete = { markId -> diaryWrites.deleteSymptomMarkRemote(childUid, markId) },
            insert = { mark -> diaryWrites.uploadSymptomMark(childUid, mark) }
        )
    }

    private fun newRemoteSymptomMark(dateStr: String) = SymptomMark(
        id = System.currentTimeMillis(),
        date = dateStr,
        createdAt = System.currentTimeMillis(),
        stationId = _selectedContext.value.station.id
    )

    private inline fun <Item> toggleRemoteDateItem(
        items: List<Item>,
        dateStr: String,
        itemDate: (Item) -> String,
        itemId: (Item) -> Long,
        create: () -> Item,
        delete: (Long) -> Unit,
        insert: (Item) -> Unit
    ) {
        val existingItem = items.find { itemDate(it) == dateStr }
        if (existingItem != null) {
            delete(itemId(existingItem))
        } else {
            insert(create())
        }
    }

    private fun canWriteFor(targetUid: String?): Boolean {
        if (profile.value.isInactive) return false
        if (targetUid == null || dependents.value.any { it.id == targetUid }) return true
        val child = linkedChildren.value.find { it.uid == targetUid }
        val blocked = when {
            child != null -> child.isInactive
            personCache.getPersonType(targetUid) != TYPE_CHILD -> false
            else -> true
        }
        if (blocked) diaryWrites.reportWriteRejected()
        return !blocked
    }

    private val remoteCleanupLock = Mutex()

    fun flushPendingRemoteCleanups(): Job = viewModelScope.launch {
        if (!remoteCleanupLock.tryLock()) return@launch
        try {
            runPendingRemoteCleanups()
        } finally {
            remoteCleanupLock.unlock()
        }
    }

    private suspend fun runPendingRemoteCleanups() {
        val ownUid = syncAuth.currentUid.value ?: return
        if (profile.value.isInactive) return
        val pending = try { pendingCleanups.getPendingRemoteCleanups() } catch (e: CancellationException) { throw e } catch (e: Exception) {
            logCleanupFailure("pending remote cleanups unreadable", e)
            return
        }
        for (cleanup in pending) {
            val uid = cleanupUid(cleanup.targetUid, ownUid) ?: continue
            try {
                if (runRemoteCleanup(cleanup, uid)) pendingCleanups.deletePendingRemoteCleanup(cleanup.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logCleanupFailure("remote cleanup ${cleanup.kind} failed", e) { "loser ${cleanup.loserId}" }
            }
        }
    }

    private fun logCleanupFailure(what: String, e: Exception, detail: (() -> String)? = null) {
        AppLog.w(TAG, what, e, detail)
    }

    private fun cleanupUid(targetUid: String?, ownUid: String): String? = when {
        targetUid == null -> ownUid
        dependents.value.any { it.id == targetUid } -> targetUid
        linkedChildren.value.any { it.uid == targetUid && !it.isInactive } -> targetUid
        else -> null
    }

    private suspend fun runRemoteCleanup(cleanup: PendingRemoteCleanup, uid: String): Boolean {
        when (cleanup.kind) {
            PendingRemoteCleanup.KIND_DIARY_ENTRY -> {
                diaryEntries.getEntryById(cleanup.survivorId)?.let { survivor ->
                    val symptoms = diaryEntries.getDiarySymptomsForEntry(survivor.id)
                    val symptomIds = symptoms.map { it.symptomId }.toSet()
                    diaryWrites.uploadDiaryEntryFullAwait(
                        uid, survivor, symptoms, diaryEntries.getAllergensForEntryOnce(survivor.id),
                        symptomCatalog.getAllSymptomsOnce().filter { it.id in symptomIds }
                    )
                }
                if (cleanup.loserId != cleanup.survivorId) diaryWrites.deleteDiaryEntryRemoteAwait(uid, cleanup.loserId)
            }
            PendingRemoteCleanup.KIND_RECONCILE_SELF_MARKS -> {
                if (cleanup.targetUid != null) return true
                val plan = planSelfMarkReconcile(dayMarks.getAllSelfSymptomMarks(), diaryWrites.fetchSymptomMarks(uid))
                plan.survivors.forEach { planned ->
                    val fresh = dayMarks.getSymptomMarkById(planned.id) ?: return@forEach
                    val merged = fresh.copy(notes = DayRecordMerge.notes(listOf(fresh.notes, planned.notes)))
                    if (merged != fresh) dayMarks.updateSymptomMark(merged)
                    diaryWrites.uploadSymptomMarkAwait(uid, merged)
                }
                plan.loserIds.forEach { diaryWrites.deleteSymptomMarkRemoteAwait(uid, it) }
            }
            else -> return false
        }
        return true
    }

    private fun mergeIconMaps(
        first: Map<String, List<String>>,
        second: Map<String, List<String>>
    ): Map<String, List<String>> =
        (first.keys + second.keys).associateWith { date ->
            (first[date].orEmpty() + second[date].orEmpty()).distinct()
        }

    init {
        viewModelScope.launch {
            contextRepo.selectedContext.collect { 
                if (_selectedContext.value != it) {
                    _selectedContext.value = it
                }
            }
        }

        viewModelScope.launch {
            linkedParentsList.collect { parents ->
                if (_pairingStatus.value == PairingStatus.GENERATED && parents.isNotEmpty()) {
                    _pairingStatus.value = PairingStatus.SUCCESS
                    pairingTimeoutJob?.cancel()
                }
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
            combine(currentUid, dependents, linkedChildren) { uid, deps, children ->
                Triple(uid, deps.map { it.id }.toSet(), children.filterNot { it.isInactive }.map { it.uid }.toSet())
            }.distinctUntilChanged().collect { (uid, _, _) ->
                if (uid != null) flushPendingRemoteCleanups()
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

    private companion object {
        const val FORECAST_HORIZON_DAYS = 4
        const val TAG = "SyncViewModel"
    }
}
