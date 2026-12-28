package ee.nano.ui.analysis

import ee.nano.domain.model.medicationPeriodsOf
import ee.nano.domain.model.isSourceServerFailure
import ee.nano.domain.model.savedCopyUpTo
import ee.nano.util.IClock
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.model.SyncedSymptomCatalogue
import ee.nano.domain.model.isAnalysisRangeTooLong
import ee.nano.domain.repository.IAnalysisRunner
import ee.nano.util.DateUtils
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.analysis.CorrelationAnalyzer
import ee.nano.domain.analysis.DatedStation
import ee.nano.domain.analysis.CorrelationResult
import ee.nano.domain.analysis.OverlapFilter
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.isSameRecord
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.mergeMedicationLayers
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.ISymptomCatalogRepository

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.domain.usecase.GetMergedPollenDataUseCase
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.ui.common.showsOwnRecords
import ee.nano.ui.common.targetUid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingCommand
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import ee.nano.util.AppLog
import kotlin.time.Duration.Companion.seconds

private const val TAG = "CorrelationViewModel"

sealed class CorrelationUiState {
    data class Empty(val hasAnyDataOverall: Boolean) : CorrelationUiState()
    object Loading : CorrelationUiState()

    data class Ready(
        val result: CorrelationResult,
        val unavailableStations: Set<PollenStation> = emptySet(),
        val excludedRecordCount: Int = 0
    ) : CorrelationUiState()

    data class Error(val sourceServerFailure: Boolean = false) : CorrelationUiState()

    object RangeTooLong : CorrelationUiState()
}

private class LoadedOverlaps(
    val analyse: (OverlapFilter) -> CorrelationResult,
    val unavailableStations: Set<PollenStation>,
    val excludedRecordCount: Int
)

private class OverlapRecalculation(
    private val scope: CoroutineScope,
    private val analysisRunner: IAnalysisRunner,
    private val show: (CorrelationUiState) -> Unit
) {
    private var job: Job? = null
    private var loaded: LoadedOverlaps? = null

    var filter: OverlapFilter = OverlapFilter()
        set(value) {
            if (field == value) return
            field = value
            recalculate()
        }

    fun use(data: LoadedOverlaps?) {
        loaded = data
        recalculate()
    }

    private fun recalculate() {
        job?.cancel()
        val data = loaded ?: return
        val chosen = filter
        job = scope.launch {
            show(
                try {
                    CorrelationUiState.Ready(analysisRunner.compute { data.analyse(chosen) }, data.unavailableStations, data.excludedRecordCount)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "overlap analysis failed", e)
                    CorrelationUiState.Error()
                }
            )
        }
    }
}

class CorrelationViewModel(
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val getMergedPollenData: GetMergedPollenDataUseCase,
    contextRepo: ISelectedContextRepository,
    ownRemoteData: OwnRemoteData,
    linkedChildrenData: LinkedChildrenData,
    dependentsData: DependentsData,
    analysisRunner: IAnalysisRunner,
    private val clock: IClock,
) : ViewModel() {

    private val _uiState = MutableStateFlow<CorrelationUiState>(CorrelationUiState.Loading)
    val uiState: StateFlow<CorrelationUiState> = _uiState.asStateFlow()

    private var extraChildSymptomMarks: List<SymptomMark> = emptyList()
    private var extraChildDiaryDetails: Map<String, List<DiaryEntryWithDetails>> = emptyMap()

    private var ownRemoteSymptomMarks: List<SymptomMark> = emptyList()
    private var ownRemoteMedicationEntries: List<MedicationEntry> = emptyList()
    private var ownRemoteMedicationRecords: List<MedicationRecord> = emptyList()
    private var ownRemoteDiaryDetails: List<DiaryEntryWithDetails> = emptyList()

    private var externalMedicationEntries: List<MedicationEntry> = emptyList()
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

    private var startDate: String = DateUtils.daysAgo(clock, DateRangePreset.DAYS_30.days - 1)
    private var endDate: String = DateUtils.today(clock)

    fun setDateRange(start: String, end: String) {
        if (startDate == start && endDate == end) return
        startDate = start
        endDate = end
        loadCorrelation()
    }

    private var loadJob: Job? = null
    private val recalculation = OverlapRecalculation(viewModelScope, analysisRunner) { _uiState.value = it }

    var filter: OverlapFilter by recalculation::filter

    fun setExternalSymptomData(
        marks: List<SymptomMark>,
        diaryDetailsByPerson: Map<String, List<DiaryEntryWithDetails>>
    ) {
        if (marks == extraChildSymptomMarks && diaryDetailsByPerson == extraChildDiaryDetails) return
        extraChildSymptomMarks = marks
        extraChildDiaryDetails = diaryDetailsByPerson
        loadCorrelation()
    }

    fun setOwnRemoteData(
        marks: List<SymptomMark>,
        medicationEntries: List<MedicationEntry>,
        medicationRecords: List<MedicationRecord>,
        diaryDetails: List<DiaryEntryWithDetails>
    ) {
        if (marks == ownRemoteSymptomMarks &&
            medicationEntries == ownRemoteMedicationEntries &&
            medicationRecords == ownRemoteMedicationRecords &&
            diaryDetails == ownRemoteDiaryDetails
        ) {
            return
        }
        ownRemoteSymptomMarks = marks
        ownRemoteMedicationEntries = medicationEntries
        ownRemoteMedicationRecords = medicationRecords
        ownRemoteDiaryDetails = diaryDetails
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

    private val feed = AnalysisSyncedFeed(contextRepo, ownRemoteData, linkedChildrenData, dependentsData)

    private fun applyFeed(snapshot: AnalysisSyncedSnapshot, forceLoad: Boolean = false) {
        val range = snapshot.context.dateRange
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
            setIfChanged(ownRemoteSymptomMarks, snapshot.remoteOwnSymptomMarks) { ownRemoteSymptomMarks = it },
            setIfChanged(ownRemoteMedicationEntries, snapshot.remoteOwnMedicationEntries) { ownRemoteMedicationEntries = it },
            setIfChanged(ownRemoteMedicationRecords, snapshot.remoteOwnMedicationRecords) { ownRemoteMedicationRecords = it },
            setIfChanged(ownRemoteDiaryDetails, snapshot.remoteOwnDiaryDetails) { ownRemoteDiaryDetails = it },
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
            SharingStarted.WhileSubscribed(5.seconds).command(_uiState.subscriptionCount)
                .distinctUntilChanged()
                .collectLatest { command ->
                    if (command != SharingCommand.START) return@collectLatest
                    combine(feed.sources) { feed.snapshot() }.distinctUntilChanged().collect { applyFeed(it) }
                }
        }
    }

    fun loadCorrelation() {
        loadJob?.cancel()
        recalculation.use(null)
        loadJob = viewModelScope.launch {
            if (isAnalysisRangeTooLong(startDate, endDate)) {
                _uiState.value = CorrelationUiState.RangeTooLong
                return@launch
            }
            _uiState.value = CorrelationUiState.Loading
            try {
                val startIso = startDate
                val endIso = endDate
                val targetUid = activeTargetUid

                val loadLocal = showOwnData || targetUid != null
                val includeOwnRemote = showsOwnRecords(showOwnData, targetUid)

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
                    localEntries,
                    localDiarySymptoms,
                    localAllergens,
                    symptomCatalog.getAllSymptomsOnce(),
                    syncedGroups
                )
                val entries = merged.entries

                val ownSymptomMarks: List<SymptomMark> = if (loadLocal) {
                    dayMarks.getSymptomMarksInRange(startIso, endIso, targetUid).filter { it.marked }
                } else emptyList()
                val childSymptomMarks = extraChildSymptomMarks.filter { it.marked && it.date in startIso..endIso }
                val ownRemoteMarks = if (includeOwnRemote) {
                    ownRemoteSymptomMarks.filter { it.marked && it.date in startIso..endIso }
                } else emptyList()
                val allSymptomMarks = ownSymptomMarks + childSymptomMarks + ownRemoteMarks
                ensureActive()

                if (entries.isEmpty() && allSymptomMarks.isEmpty()) {
                    val hasAny = diaryEntries.hasAnyDiaryData(targetUid)
                    ensureActive()
                    _uiState.value = CorrelationUiState.Empty(hasAny)
                    return@launch
                }

                val locatedSymptomMarks = allSymptomMarks
                    .map { DatedStation(it.date, PollenStation.fromIdOrDefault(it.stationId)) }
                    .distinct()

                val stationsToFetch =
                    entries.map { PollenStation.fromIdOrDefault(it.stationId) }.toSet() +
                        locatedSymptomMarks.map { it.station }

                val multiStationPollen = getMergedPollenData.forStations(
                    indicatorIds = PollenIndicator.entries.map { it.id }.toSet(),
                    startIso = startIso,
                    endIso = endIso,
                    stations = stationsToFetch
                )

                val unavailableStations = multiStationPollen.failedStations

                if (unavailableStations.isNotEmpty() && multiStationPollen.perStation.isEmpty()) {
                    AppLog.w(TAG, "pollen retrieval failed for every location") { "$unavailableStations" }
                    ensureActive()
                    _uiState.value = CorrelationUiState.Error(sourceServerFailure = multiStationPollen.sourceServerFailure)
                    return@launch
                }

                val scoredEntries = entries.filter {
                    PollenStation.fromIdOrDefault(it.stationId) !in unavailableStations
                }
                val scoredSymptomMarks = locatedSymptomMarks.filter { it.station !in unavailableStations }
                val excludedRecordCount =
                    (entries.size - scoredEntries.size) + (locatedSymptomMarks.size - scoredSymptomMarks.size)
                val scoredEntryIds = scoredEntries.map { it.id }.toSet()
                val diarySymptoms = merged.symptoms.filter { it.diaryEntryId in scoredEntryIds }
                val allergens = merged.allergens.filter { it.diaryEntryId in scoredEntryIds }

                val pollenByStation = multiStationPollen.perStation

                val localMedicationEntries = if (loadLocal) {
                    try {
                        medications.getMedicationEntriesInRange(startIso, endIso, targetUid)
                    } catch (e: CancellationException) { throw e } catch (e: Exception) {
                        AppLog.w(TAG, "Local medication courses failed to load; the analysis runs without them", e)
                        emptyList()
                    }
                } else {
                    emptyList()
                }
                val localMedicationRecords = if (loadLocal) {
                    try {
                        medications.getAllMedicationsOnce(targetUid).associateBy { it.id }
                    } catch (e: CancellationException) { throw e } catch (e: Exception) {
                        AppLog.w(TAG, "Local medication records failed to load; the analysis runs without them", e)
                        emptyMap()
                    }
                } else {
                    emptyMap()
                }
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
                val today = DateUtils.today(clock)
                val medicationPeriods = medicationPeriodsOf(medicationEntries, medicationRecords, today)

                val savedCopyUpTo = pollenByStation.values.flatten().savedCopyUpTo()
                ensureActive()
                val data = LoadedOverlaps(
                    analyse = { chosen ->
                        CorrelationAnalyzer.analyze(
                            entries = scoredEntries,
                            symptomMarks = scoredSymptomMarks,
                            allDiarySymptoms = diarySymptoms,
                            symptoms = merged.symptomCatalogue,
                            allergens = allergens,
                            pollenByStation = pollenByStation,
                            medicationPeriods = medicationPeriods,
                            startIso = startIso,
                            endIso = endIso,
                            filter = chosen
                        ).copy(savedCopyUpTo = savedCopyUpTo, filter = chosen)
                    },
                    unavailableStations = unavailableStations,
                    excludedRecordCount = excludedRecordCount
                )
                recalculation.use(data)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "correlation load failed", e)
                ensureActive()
                _uiState.value = CorrelationUiState.Error(sourceServerFailure = e.isSourceServerFailure())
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
    val entries = localEntries.toMutableList()
    val symptoms = localSymptoms.toMutableList()
    val allergens = localAllergens.toMutableList()
    val catalogue = SyncedSymptomCatalogue(localCatalogue, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
    val localById = localEntries.associateBy { it.id }
    val takenIds = localEntries.mapTo(mutableSetOf()) { it.id }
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
            entries += entry.copy(id = id)
            symptoms += catalogue.symptomsOf(detail).map { it.copy(diaryEntryId = id) }
            allergens += detail.allergens.map { it.copy(diaryEntryId = id) }
        }
    }
    return MergedDiary(entries, symptoms, allergens, catalogue.all)
}
