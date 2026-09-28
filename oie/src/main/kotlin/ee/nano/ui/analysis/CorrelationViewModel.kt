package ee.nano.ui.analysis

import ee.nano.util.DateUtils
import ee.nano.data.local.DiaryDao
import ee.nano.data.remote.DiaryEntryWithDetails
import ee.nano.domain.analysis.CorrelationAnalyzer
import ee.nano.domain.analysis.DatedStation
import ee.nano.domain.analysis.CorrelationResult
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.domain.usecase.GetMergedOieDataUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

private const val TAG = "CorrelationViewModel"

sealed class CorrelationUiState {
    data class Empty(val hasAnyDataOverall: Boolean) : CorrelationUiState()
    object Loading : CorrelationUiState()

    data class Ready(
        val result: CorrelationResult,
        val preset: DateRangePreset,
        val unavailableStations: Set<OieStation> = emptySet(),
        val excludedRecordCount: Int = 0
    ) : CorrelationUiState()

    object Error : CorrelationUiState()
}

class CorrelationViewModel(
    private val dao:          DiaryDao,
    private val getMergedOieData: GetMergedOieDataUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow<CorrelationUiState>(CorrelationUiState.Loading)
    val uiState: StateFlow<CorrelationUiState> = _uiState

    private val _selectedPreset = MutableStateFlow(DateRangePreset.DAYS_30)
    val selectedPreset: StateFlow<DateRangePreset> = _selectedPreset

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

    init { loadCorrelation() }

    fun selectPreset(preset: DateRangePreset) {
        _selectedPreset.value = preset
        loadCorrelation()
    }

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

    fun setExternalMedicationData(
        entries: List<MedicationEntry>,
        records: List<MedicationRecord>
    ) {
        if (entries == externalMedicationEntries && records == externalMedicationRecords) return
        externalMedicationEntries = entries
        externalMedicationRecords = records
        loadCorrelation()
    }

    fun loadCorrelation() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = CorrelationUiState.Loading
            try {
                val preset   = _selectedPreset.value
                val startIso = startDate
                val endIso   = endDate
                val targetUid = activeTargetUid

                val loadLocal = showOwnData || targetUid != null
                val includeOwnRemote = showOwnData && targetUid == null

                val localEntries = if (loadLocal) dao.getEntriesInRange(startIso, endIso, targetUid) else emptyList()
                val localDiarySymptoms = if (loadLocal) {
                    dao.getDiarySymptomsInRange(startIso, endIso, targetUid)
                } else emptyList()
                val localAllergens = if (loadLocal) {
                    dao.getAllergensInRange(startIso, endIso, targetUid)
                } else emptyList()

                val syncedGroups = buildList {
                    extraChildDiaryDetails.forEach { (uid, details) ->
                        add(SyncedDiaryGroup(details, sharesLocalRows = loadLocal && uid == targetUid))
                    }
                    if (includeOwnRemote) add(SyncedDiaryGroup(ownRemoteDiaryDetails, sharesLocalRows = true))
                }.map { group -> group.copy(details = group.details.filter { it.entry.date in startIso..endIso }) }
                val merged = mergeSyncedDiary(
                    localEntries, localDiarySymptoms, localAllergens, dao.getAllSymptomsOnce(), syncedGroups
                )
                val entries = merged.entries

                val ownSymptomMarks: List<SymptomMark> = if (loadLocal) {
                    dao.getSymptomMarksInRange(startIso, endIso, targetUid)
                } else emptyList()
                val childSymptomMarks = extraChildSymptomMarks.filter { it.date in startIso..endIso }
                val ownRemoteMarks = if (includeOwnRemote) {
                    ownRemoteSymptomMarks.filter { it.date in startIso..endIso }
                } else emptyList()
                val allSymptomMarks = ownSymptomMarks + childSymptomMarks + ownRemoteMarks
                ensureActive()
                _symptomMarkedDates.value = allSymptomMarks.map { it.date }.toSet()

                if (entries.isEmpty() && allSymptomMarks.isEmpty()) {
                    val hasAny = dao.hasAnyDiaryData(targetUid)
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
                    Log.w(TAG, "pollen retrieval failed for every location: $unavailableStations")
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
                    dao.getMedicationEntriesInRange(startIso, endIso, targetUid)
                } catch (_: Exception) { emptyList() } else emptyList()
                val localMedicationRecords = if (loadLocal) try {
                    dao.getAllMedicationsOnce(targetUid).associateBy { it.id }
                } catch (_: Exception) { emptyMap() } else emptyMap()
                val ownRemoteMedEntries = if (includeOwnRemote) ownRemoteMedicationEntries else emptyList()
                val ownRemoteMedRecords = if (includeOwnRemote) ownRemoteMedicationRecords else emptyList()
                val localEntryIds    = localMedicationEntries.map { it.id }.toSet()
                val localRecordIds   = localMedicationRecords.keys
                val localRecordNames = localMedicationRecords.values.map { it.name }.toSet()
                val extraRemoteEntries = ownRemoteMedEntries
                    .filter { it.id !in localEntryIds &&
                        it.startDate <= endIso &&
                        (it.endDate == null || it.endDate >= startIso) }
                val extraRemoteRecords = ownRemoteMedRecords
                    .filter { it.id !in localRecordIds && it.name !in localRecordNames }
                    .associateBy { it.id }
                val allKnownEntryIds  = localEntryIds + extraRemoteEntries.map { it.id }.toSet()
                val allKnownRecordIds = localRecordIds + extraRemoteRecords.keys
                val extraExternalEntries = externalMedicationEntries
                    .filter { it.id !in allKnownEntryIds &&
                        it.startDate <= endIso &&
                        (it.endDate == null || it.endDate >= startIso) }
                val extraExternalRecords = externalMedicationRecords
                    .filter { it.id !in allKnownRecordIds }
                    .associateBy { it.id }
                val medicationEntries = localMedicationEntries + extraRemoteEntries + extraExternalEntries
                val medicationRecords = localMedicationRecords + extraRemoteRecords + extraExternalRecords
                val medicationPeriods = medicationEntries.mapNotNull { entry ->
                    val record = medicationRecords[entry.medicationId] ?: return@mapNotNull null
                    MedicationPeriodDisplay(
                        medicationName = record.name,
                        category       = record.category,
                        startDate      = entry.startDate,
                        endDate        = entry.endDate,
                        status         = entry.status,
                        reminderType   = entry.reminderType,
                        reminderIntervalDays = entry.reminderIntervalDays,
                        reminderWeekdays = entry.reminderWeekdays
                    )
                }

                val result = CorrelationAnalyzer.analyze(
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
                ensureActive()
                _uiState.value = CorrelationUiState.Ready(
                    result = result,
                    preset = preset,
                    unavailableStations = unavailableStations,
                    excludedRecordCount = excludedRecordCount
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "correlation load failed", e)
                ensureActive()
                _uiState.value = CorrelationUiState.Error
            }
        }
    }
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
    val catalogue = localCatalogue.toMutableList()
    val catalogueIdByName = localCatalogue.associateTo(mutableMapOf()) { it.nameEt to it.id }
    val localById = localEntries.associateBy { it.id }
    val takenIds  = localEntries.mapTo(mutableSetOf()) { it.id }
    var nextSyntheticId = -1L
    var nextSyntheticSymptomId = -1L

    fun catalogueId(record: SymptomRecord): Long = catalogueIdByName.getOrPut(record.nameEt) {
        while (catalogue.any { it.id == nextSyntheticSymptomId }) nextSyntheticSymptomId--
        val id = nextSyntheticSymptomId--
        catalogue += record.copy(id = id)
        id
    }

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
            val recordsById = detail.symptomRecords.associateBy { it.id }
            symptoms  += detail.symptoms.map { symptom ->
                val symptomId = recordsById[symptom.symptomId]?.let(::catalogueId) ?: symptom.symptomId
                symptom.copy(diaryEntryId = id, symptomId = symptomId)
            }
            allergens += detail.allergens.map { it.copy(diaryEntryId = id) }
        }
    }
    return MergedDiary(entries, symptoms, allergens, catalogue)
}

private fun isSameRecord(local: DiaryEntry, synced: DiaryEntry): Boolean =
    local.id == synced.id && local.createdAt == synced.createdAt
