package ee.nano.ui.analysis

import ee.nano.domain.model.statusOn
import ee.nano.domain.model.MAX_ANALYSIS_RANGE_DAYS
import ee.nano.domain.model.SyncedSymptomCatalogue
import ee.nano.domain.model.isAnalysisRangeTooLong
import ee.nano.domain.repository.IAnalysisRunner
import ee.nano.util.DateUtils
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.analysis.CorrelationAnalyzer
import ee.nano.domain.analysis.DatedStation
import ee.nano.domain.analysis.CorrelationResult
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.mergeMedicationLayers
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.ISymptomCatalogRepository

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.domain.usecase.GetMergedOieDataUseCase
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.LinkedParentsData
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.ui.common.targetUid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingCommand
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import ee.nano.util.AppLog

private const val TAG = "CorrelationViewModel"

sealed class CorrelationUiState {
    data class Empty(val hasAnyDataOverall: Boolean) : CorrelationUiState()
    object Loading : CorrelationUiState()

    data class Ready(
        val result: CorrelationResult,
        val unavailableStations: Set<OieStation> = emptySet(),
        val excludedRecordCount: Int = 0
    ) : CorrelationUiState()

    object Error : CorrelationUiState()

    object RangeTooLong : CorrelationUiState()
}

class CorrelationViewModel(
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val getMergedOieData: GetMergedOieDataUseCase,
    contextRepo: ISelectedContextRepository,
    ownRemoteData: OwnRemoteData,
    linkedChildrenData: LinkedChildrenData,
    dependentsData: DependentsData,
    linkedParentsData: LinkedParentsData,
    private val analysisRunner: IAnalysisRunner,
) : ViewModel() {

    private val _uiState = MutableStateFlow<CorrelationUiState>(CorrelationUiState.Loading)
    val uiState: StateFlow<CorrelationUiState> = _uiState.asStateFlow()

    private val _symptomMarkedDates = MutableStateFlow<Set<String>>(emptySet())
    val symptomMarkedDates: StateFlow<Set<String>> = _symptomMarkedDates.asStateFlow()

    private var extraChildSymptomMarks: List<SymptomMark> = emptyList()
    private var extraChildDiaryDetails: Map<String, List<DiaryEntryWithDetails>> = emptyMap()

    private var ownRemoteSymptomMarks:      List<SymptomMark>            = emptyList()
    private var ownRemoteMedicationEntries: List<MedicationEntry>        = emptyList()
    private var ownRemoteMedicationRecords: List<MedicationRecord>       = emptyList()
    private var ownRemoteDiaryDetails:      List<DiaryEntryWithDetails>  = emptyList()

    private var externalMedicationEntries: List<MedicationEntry>  = emptyList()
    private var externalMedicationRecords: List<MedicationRecord> = emptyList()

    private var showOwnData: Boolean = true

    fun setShowOwnData(show: Boolean) {
        if (show == showOwnData) return
        showOwnData = show
        loadCorrelation()
    }

    private var activeTargetUid: String? = null

    fun setActiveTargetUid(uid: String?) {
        if (activeTargetUid == uid) return
        activeTargetUid = uid
        loadCorrelation()
    }

    private var startDate: String = DateUtils.daysAgo(29)
    private var endDate:   String = DateUtils.today()

    fun setDateRange(start: String, end: String) {
        if (startDate == start && endDate == end) return
        startDate = start
        endDate   = end
        loadCorrelation()
    }

    private var loadJob: Job? = null

    fun setExternalSymptomData(
        marks:                List<SymptomMark>,
        diaryDetailsByPerson: Map<String, List<DiaryEntryWithDetails>>
    ) {
        if (marks == extraChildSymptomMarks && diaryDetailsByPerson == extraChildDiaryDetails) return
        extraChildSymptomMarks = marks
        extraChildDiaryDetails = diaryDetailsByPerson
        loadCorrelation()
    }

    fun setOwnRemoteData(
        marks:             List<SymptomMark>,
        medicationEntries: List<MedicationEntry>,
        medicationRecords: List<MedicationRecord>,
        diaryDetails:      List<DiaryEntryWithDetails>
    ) {
        if (marks == ownRemoteSymptomMarks &&
            medicationEntries == ownRemoteMedicationEntries &&
            medicationRecords == ownRemoteMedicationRecords &&
            diaryDetails == ownRemoteDiaryDetails) return
        ownRemoteSymptomMarks      = marks
        ownRemoteMedicationEntries = medicationEntries
        ownRemoteMedicationRecords = medicationRecords
        ownRemoteDiaryDetails      = diaryDetails
        loadCorrelation()
    }

    fun clearOwnRemoteData() = setOwnRemoteData(emptyList(), emptyList(), emptyList(), emptyList())

    fun setExternalMedicationData(
        entries: List<MedicationEntry>,
        records: List<MedicationRecord>
    ) {
        if (entries == externalMedicationEntries && records == externalMedicationRecords) return
        externalMedicationEntries = entries
        externalMedicationRecords = records
        loadCorrelation()
    }

    private val feed = AnalysisSyncedFeed(contextRepo, ownRemoteData, linkedChildrenData, dependentsData, linkedParentsData)

    private fun applyFeed(snapshot: AnalysisSyncedSnapshot, forceLoad: Boolean = false) {
        val range = snapshot.context.dateRange
        val own = snapshot.hasLinkedParents
        val changed = listOf(
            setIfChanged(activeTargetUid, snapshot.context.activePerson.targetUid()) { activeTargetUid = it },
            setIfChanged(showOwnData, snapshot.showOwnData) { showOwnData = it },
            range.isComplete && setIfChanged(startDate to endDate, range.startIso.orEmpty() to range.endIso.orEmpty()) {
                startDate = it.first
                endDate = it.second
            },
            setIfChanged(extraChildSymptomMarks, snapshot.externalMarks) { extraChildSymptomMarks = it },
            setIfChanged(extraChildDiaryDetails, snapshot.selectedChildUids.associateWith { uid -> snapshot.childrenDiaryDetails[uid].orEmpty() }) {
                extraChildDiaryDetails = it
            },
            setIfChanged(ownRemoteSymptomMarks, if (own) snapshot.remoteOwnSymptomMarks else emptyList()) { ownRemoteSymptomMarks = it },
            setIfChanged(ownRemoteMedicationEntries, if (own) snapshot.remoteOwnMedicationEntries else emptyList()) { ownRemoteMedicationEntries = it },
            setIfChanged(ownRemoteMedicationRecords, if (own) snapshot.remoteOwnMedicationRecords else emptyList()) { ownRemoteMedicationRecords = it },
            setIfChanged(ownRemoteDiaryDetails, snapshot.ownRemoteDiaryDetails) { ownRemoteDiaryDetails = it },
            setIfChanged(externalMedicationEntries, snapshot.externalMedicationEntries) { externalMedicationEntries = it },
            setIfChanged(externalMedicationRecords, snapshot.externalMedicationRecords) { externalMedicationRecords = it }
        )
        if (forceLoad || changed.any { it }) loadCorrelation()
    }

    fun refreshFeed() {
        applyFeed(feed.snapshot())
    }

    init {
        applyFeed(feed.snapshot(), forceLoad = true)
        viewModelScope.launch {
            SharingStarted.WhileSubscribed(5_000).command(_uiState.subscriptionCount)
                .distinctUntilChanged()
                .collectLatest { command ->
                    if (command != SharingCommand.START) return@collectLatest
                    combine(feed.sources) { feed.snapshot() }.distinctUntilChanged().collect { applyFeed(it) }
                }
        }
    }

    fun loadCorrelation() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (isAnalysisRangeTooLong(startDate, endDate)) {
                _uiState.value = CorrelationUiState.RangeTooLong
                return@launch
            }
            _uiState.value = CorrelationUiState.Loading
            try {
                val startIso = startDate
                val endIso   = endDate
                val targetUid = activeTargetUid

                val loadLocal = showOwnData || targetUid != null
                val includeOwnRemote = showOwnData && targetUid == null

                val localEntries = if (loadLocal) diaryEntries.getEntriesInRange(startIso, endIso, targetUid) else emptyList()
                val localDiarySymptoms = if (loadLocal) {
                    diaryEntries.getDiarySymptomsInRange(startIso, endIso, targetUid)
                } else emptyList()
                val localAllergens = if (loadLocal) {
                    diaryEntries.getAllergensInRange(startIso, endIso, targetUid)
                } else emptyList()

                val syncedGroups = buildList {
                    extraChildDiaryDetails.forEach { (uid, details) ->
                        add(SyncedDiaryGroup(details, sharesLocalRows = loadLocal && uid == targetUid))
                    }
                    if (includeOwnRemote) add(SyncedDiaryGroup(ownRemoteDiaryDetails, sharesLocalRows = true))
                }.map { group -> group.copy(details = group.details.filter { it.entry.date in startIso..endIso }) }
                val merged = mergeSyncedDiary(
                    localEntries, localDiarySymptoms, localAllergens, symptomCatalog.getAllSymptomsOnce(), syncedGroups
                )
                val entries = merged.entries

                val ownSymptomMarks: List<SymptomMark> = if (loadLocal) {
                    dayMarks.getSymptomMarksInRange(startIso, endIso, targetUid)
                } else emptyList()
                val childSymptomMarks = extraChildSymptomMarks.filter { it.date in startIso..endIso }
                val ownRemoteMarks = if (includeOwnRemote) {
                    ownRemoteSymptomMarks.filter { it.date in startIso..endIso }
                } else emptyList()
                val allSymptomMarks = ownSymptomMarks + childSymptomMarks + ownRemoteMarks
                ensureActive()
                _symptomMarkedDates.value = allSymptomMarks.map { it.date }.toSet()

                if (entries.isEmpty() && allSymptomMarks.isEmpty()) {
                    val hasAny = diaryEntries.hasAnyDiaryData(targetUid)
                    ensureActive()
                    _uiState.value = CorrelationUiState.Empty(hasAny)
                    return@launch
                }

                val locatedSymptomMarks = allSymptomMarks
                    .map { DatedStation(it.date, OieStation.fromIdOrDefault(it.stationId)) }
                    .distinct()

                val stationsToFetch =
                    entries.map { OieStation.fromIdOrDefault(it.stationId) }.toSet() +
                    locatedSymptomMarks.map { it.station }

                val multiStationOie = getMergedOieData.forStations(
                    indicatorIds = OieIndicator.entries.map { it.id }.toSet(),
                    startIso     = startIso,
                    endIso       = endIso,
                    stations     = stationsToFetch
                )

                val unavailableStations = multiStationOie.failedStations

                if (unavailableStations.isNotEmpty() && multiStationOie.perStation.isEmpty()) {
                    AppLog.w(TAG, "pollen retrieval failed for every location") { "$unavailableStations" }
                    ensureActive()
                    _uiState.value = CorrelationUiState.Error
                    return@launch
                }

                val scoredEntries = entries.filter {
                    OieStation.fromIdOrDefault(it.stationId) !in unavailableStations
                }
                val scoredSymptomMarks = locatedSymptomMarks.filter { it.station !in unavailableStations }
                val excludedRecordCount =
                    (entries.size - scoredEntries.size) + (locatedSymptomMarks.size - scoredSymptomMarks.size)
                val scoredEntryIds = scoredEntries.map { it.id }.toSet()
                val diarySymptoms = merged.symptoms.filter { it.diaryEntryId in scoredEntryIds }
                val allergens     = merged.allergens.filter { it.diaryEntryId in scoredEntryIds }

                val oieByStation = multiStationOie.perStation

                val localMedicationEntries = if (loadLocal) try {
                    medications.getMedicationEntriesInRange(startIso, endIso, targetUid)
                } catch (e: CancellationException) { throw e } catch (e: Exception) {
                    AppLog.w(TAG, "Local medication courses failed to load; the analysis runs without them", e); emptyList()
                } else emptyList()
                val localMedicationRecords = if (loadLocal) try {
                    medications.getAllMedicationsOnce(targetUid).associateBy { it.id }
                } catch (e: CancellationException) { throw e } catch (e: Exception) {
                    AppLog.w(TAG, "Local medication records failed to load; the analysis runs without them", e); emptyMap()
                } else emptyMap()
                fun inRange(entries: List<MedicationEntry>) = entries.filter {
                    it.startDate <= endIso && (it.endDate == null || it.endDate >= startIso)
                }
                val mergedMedication = mergeMedicationLayers(
                    MedicationLayer(localMedicationEntries, localMedicationRecords.values.toList()),
                    MedicationLayer(
                        if (includeOwnRemote) inRange(ownRemoteMedicationEntries) else emptyList(),
                        if (includeOwnRemote) ownRemoteMedicationRecords else emptyList()
                    ),
                    MedicationLayer(inRange(externalMedicationEntries), externalMedicationRecords)
                )
                val medicationEntries = mergedMedication.entries
                val medicationRecords = mergedMedication.records.associateBy { it.id }
                val today = DateUtils.today()
                val medicationPeriods = medicationEntries.mapNotNull { entry ->
                    val record = medicationRecords[entry.medicationId] ?: return@mapNotNull null
                    MedicationPeriodDisplay(
                        medicationName = record.name,
                        isCustom       = record.isCustom,
                        category       = record.category,
                        startDate      = entry.startDate,
                        endDate        = entry.endDate,
                        status         = entry.statusOn(today),
                        reminderType   = entry.reminderType,
                        reminderIntervalDays = entry.reminderIntervalDays,
                        reminderWeekdays = entry.reminderWeekdays
                    )
                }

                val result = analysisRunner.compute {
                    CorrelationAnalyzer.analyze(
                        entries            = scoredEntries,
                        symptomMarks       = scoredSymptomMarks,
                        allDiarySymptoms   = diarySymptoms,
                        symptoms           = merged.symptomCatalogue,
                        allergens          = allergens,
                        oieByStation    = oieByStation,
                        medicationPeriods  = medicationPeriods,
                        startIso           = startIso,
                        endIso             = endIso
                    )
                }
                ensureActive()
                _uiState.value = CorrelationUiState.Ready(
                    result = result,
                    unavailableStations = unavailableStations,
                    excludedRecordCount = excludedRecordCount
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "correlation load failed", e)
                ensureActive()
                _uiState.value = CorrelationUiState.Error
            }
        }
    }
}

private inline fun <T> setIfChanged(current: T, next: T, set: (T) -> Unit): Boolean {
    if (current == next) return false
    set(next)
    return true
}

internal data class SyncedDiaryGroup(
    val details: List<DiaryEntryWithDetails>,
    val sharesLocalRows: Boolean
)

internal data class MergedDiary(
    val entries: List<DiaryEntry>,
    val symptoms: List<DiarySymptom>,
    val allergens: List<AllergenEntry>,
    val symptomCatalogue: List<SymptomRecord>
)

internal fun mergeSyncedDiary(
    localEntries: List<DiaryEntry>,
    localSymptoms: List<DiarySymptom>,
    localAllergens: List<AllergenEntry>,
    localCatalogue: List<SymptomRecord>,
    synced: List<SyncedDiaryGroup>
): MergedDiary {
    val entries   = localEntries.toMutableList()
    val symptoms  = localSymptoms.toMutableList()
    val allergens = localAllergens.toMutableList()
    val catalogue = SyncedSymptomCatalogue(localCatalogue, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
    val localById = localEntries.associateBy { it.id }
    val takenIds  = localEntries.mapTo(mutableSetOf()) { it.id }
    var nextSyntheticId = SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID

    for (group in synced) {
        for (detail in group.details) {
            val entry = detail.entry
            if (group.sharesLocalRows && localById[entry.id]?.let { isSameRecord(it, entry) } == true) continue
            val id = if (entry.id in takenIds) {
                while (nextSyntheticId in takenIds) nextSyntheticId--
                nextSyntheticId
            } else entry.id
            takenIds += id
            entries   += entry.copy(id = id)
            symptoms  += catalogue.symptomsOf(detail).map { it.copy(diaryEntryId = id) }
            allergens += detail.allergens.map { it.copy(diaryEntryId = id) }
        }
    }
    return MergedDiary(entries, symptoms, allergens, catalogue.all)
}

private fun isSameRecord(local: DiaryEntry, synced: DiaryEntry): Boolean =
    local.id == synced.id && local.createdAt == synced.createdAt
