package ee.nano.ui.analysis

import ee.nano.util.DateUtils
import ee.nano.data.local.DiaryDao
import ee.nano.data.local.UserProfileStore
import ee.nano.data.remote.OieRepository
import ee.nano.domain.analysis.CorrelationAnalyzer
import ee.nano.domain.analysis.DatedStation
import ee.nano.domain.analysis.CorrelationResult
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiarySymptom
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
    private val repo:         OieRepository,
    private val profileStore: UserProfileStore,
    private val getMergedOieData: GetMergedOieDataUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow<CorrelationUiState>(CorrelationUiState.Loading)
    val uiState: StateFlow<CorrelationUiState> = _uiState

    private val _selectedPreset = MutableStateFlow(DateRangePreset.DAYS_30)
    val selectedPreset: StateFlow<DateRangePreset> = _selectedPreset

    private val _symptomMarkedDates = MutableStateFlow<Set<String>>(emptySet())
    val symptomMarkedDates: StateFlow<Set<String>> = _symptomMarkedDates.asStateFlow()

    private var extraChildEntries:      List<DiaryEntry>  = emptyList()
    private var extraChildSymptomMarks: List<SymptomMark> = emptyList()
    private var extraChildAllergensByDate: Map<String, List<AllergenEvent>> = emptyMap()
    private var extraChildSymptomIdsByDate: Map<String, List<Long>> = emptyMap()

    private var ownRemoteSymptomMarks:      List<SymptomMark>      = emptyList()
    private var ownRemoteMedicationEntries: List<MedicationEntry>  = emptyList()
    private var ownRemoteMedicationRecords: List<MedicationRecord> = emptyList()
    private var ownRemoteAllergensByDate: Map<String, List<AllergenEvent>> = emptyMap()
    private var ownRemoteSymptomIdsByDate: Map<String, List<Long>> = emptyMap()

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

    private var lastMeasuredDate: String? = null
    fun setLastMeasuredDate(date: String?) {
        if (lastMeasuredDate == date) return
        lastMeasuredDate = date
        loadCorrelation()
    }

    private var startDate: String? = DateUtils.daysAgo(29)
    private var endDate:   String? = DateUtils.today()

    fun setDateRange(start: String, end: String) {
        if (startDate == start && endDate == end) return
        startDate = start
        endDate   = end
        loadCorrelation()
    }

    init { loadCorrelation() }

    fun selectPreset(preset: DateRangePreset) {
        _selectedPreset.value = preset
        loadCorrelation()
    }

    fun setExternalSymptomData(
        marks:            List<SymptomMark>,
        entries:          List<DiaryEntry>,
        allergensByDate:  Map<String, List<AllergenEvent>>,
        symptomIdsByDate: Map<String, List<Long>>
    ) {
        extraChildSymptomMarks     = marks
        extraChildEntries          = entries
        extraChildAllergensByDate  = allergensByDate
        extraChildSymptomIdsByDate = symptomIdsByDate
        loadCorrelation()
    }

    fun setOwnRemoteData(
        marks:            List<SymptomMark>,
        medicationEntries: List<MedicationEntry>,
        medicationRecords: List<MedicationRecord>,
        allergensByDate:  Map<String, List<AllergenEvent>>,
        symptomIdsByDate: Map<String, List<Long>>
    ) {
        if (marks == ownRemoteSymptomMarks &&
            medicationEntries == ownRemoteMedicationEntries &&
            medicationRecords == ownRemoteMedicationRecords &&
            allergensByDate == ownRemoteAllergensByDate &&
            symptomIdsByDate == ownRemoteSymptomIdsByDate) return
        ownRemoteSymptomMarks      = marks
        ownRemoteMedicationEntries = medicationEntries
        ownRemoteMedicationRecords = medicationRecords
        ownRemoteAllergensByDate   = allergensByDate
        ownRemoteSymptomIdsByDate  = symptomIdsByDate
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
        viewModelScope.launch {
            _uiState.value = CorrelationUiState.Loading
            try {
                val preset   = _selectedPreset.value
                val station  = profileStore.getSelectedStation()

                val bufferedRange = if (startDate != null && endDate != null) {
                    "${DateUtils.isoToApiFormat(DateUtils.addDays(startDate!!, -7))},${DateUtils.isoToApiFormat(DateUtils.addDays(endDate!!, 7))}"
                } else {
                    preset.toRange(extraDays = 14)
                }
                val oieDataRaw = try { repo.getOieData(bufferedRange, station) } catch (_: Exception) { emptyList() }

                val (startIso, endIso) = when {
                    startDate != null && endDate != null -> startDate!! to endDate!!
                    lastMeasuredDate != null -> {
                        val end = lastMeasuredDate!!
                        val start = DateUtils.addDays(end, -(preset.days - 1))
                        start to end
                    }
                    else -> {
                        val latestInBuffered = oieDataRaw
                            .filter {
                                val value = it.value.trim()
                                value.isNotBlank() && value != "0" && value != "Ei tuvastatud"
                            }
                            .maxOfOrNull { it.measured.take(10) }

                        if (latestInBuffered != null) {
                            val end = latestInBuffered
                            val start = DateUtils.addDays(end, -(preset.days - 1))
                            start to end
                        } else {
                            DateUtils.daysAgo(preset.days - 1) to DateUtils.today()
                        }
                    }
                }

                val ownEntries = if (showOwnData || activeTargetUid != null) dao.getEntriesInRange(startIso, endIso, activeTargetUid) else emptyList()

                val childEntries = extraChildEntries.filter {
                    it.date in startIso..endIso
                }
                val entries = ownEntries + childEntries

                val ownSymptomMarks: List<SymptomMark> = if (showOwnData || activeTargetUid != null) {
                    dao.getSymptomMarksInRange(startIso, endIso, activeTargetUid)
                } else emptyList()
                val ownMarkedDates: Set<String> = ownSymptomMarks.map { it.date }.toSet()
                val childMarkDates = extraChildSymptomMarks
                    .filter { it.date in startIso..endIso }
                    .map    { it.date }
                    .toSet()
                val ownRemoteMarkDates = ownRemoteSymptomMarks
                    .filter { it.date in startIso..endIso }
                    .map    { it.date }
                    .toSet()
                _symptomMarkedDates.value = ownMarkedDates + childMarkDates + ownRemoteMarkDates

                if (entries.isEmpty() && _symptomMarkedDates.value.isEmpty()) {
                    val hasAny = dao.hasAnyDiaryData(activeTargetUid)
                    _uiState.value = CorrelationUiState.Empty(hasAny)
                    return@launch
                }

                val locatedSymptomMarks = (
                    ownSymptomMarks +
                    extraChildSymptomMarks.filter { it.date in startIso..endIso } +
                    ownRemoteSymptomMarks.filter { it.date in startIso..endIso }
                ).map { DatedStation(it.date, OieStation.fromIdOrDefault(it.stationId)) }
                    .distinct()

                val recordStations =
                    entries.map { OieStation.fromIdOrDefault(it.stationId) }.toSet() +
                    locatedSymptomMarks.map { it.station }
                val stationsToFetch = recordStations.ifEmpty { setOf(station) }

                val multiStationOie = getMergedOieData.forStations(
                    indicatorIds = OieIndicator.entries.map { it.id }.toSet(),
                    startIso     = startIso,
                    endIso       = endIso,
                    stations     = stationsToFetch
                )

                val unavailableStations = multiStationOie.failedStations

                if (unavailableStations.isNotEmpty() && multiStationOie.perStation.isEmpty()) {
                    Log.w(TAG, "oie retrieval failed for every location: $unavailableStations")
                    _uiState.value = CorrelationUiState.Error
                    return@launch
                }

                val scoredEntries = entries.filter {
                    OieStation.fromIdOrDefault(it.stationId) !in unavailableStations
                }
                val scoredSymptomMarks = locatedSymptomMarks.filter { it.station !in unavailableStations }
                val excludedRecordCount =
                    (entries.size - scoredEntries.size) + (locatedSymptomMarks.size - scoredSymptomMarks.size)
                val excludedEntryIds = (entries - scoredEntries.toSet()).map { it.id }.toSet()

                val oieByStation = multiStationOie.perStation

                val symptoms      = dao.getAllSymptomsOnce()
                val loadLocal = showOwnData || activeTargetUid != null
                val localDiarySymptoms = if (loadLocal) {
                    dao.getDiarySymptomsInRange(startIso, endIso, activeTargetUid)
                } else emptyList()
                val localAllergens     = if (loadLocal) {
                    dao.getAllergensInRange(startIso, endIso, activeTargetUid)
                } else emptyList()

                val dateToIdMap = scoredEntries.associateBy { it.date }

                val extraChildSymptomList = extraChildSymptomIdsByDate.filterKeys { it in startIso..endIso }.flatMap { (date, ids) ->
                    val entryId = dateToIdMap[date]?.id ?: 0L
                    ids.map { id -> DiarySymptom(entryId, id, 3) }
                }
                val ownRemoteSymptomList = ownRemoteSymptomIdsByDate.filterKeys { it in startIso..endIso }.flatMap { (date, ids) ->
                    val entryId = dateToIdMap[date]?.id ?: 0L
                    ids.map { id -> DiarySymptom(entryId, id, 3) }
                }
                val diarySymptoms = (localDiarySymptoms + extraChildSymptomList + ownRemoteSymptomList)
                    .filter { it.diaryEntryId !in excludedEntryIds }

                val extraChildAllergenList = extraChildAllergensByDate.filterKeys { it in startIso..endIso }.flatMap { (date, events) ->
                    val entryId = dateToIdMap[date]?.id ?: 0L
                    events.map { e -> AllergenEntry(0L, entryId, e.name, e.category, e.severity) }
                }
                val ownRemoteAllergenList = ownRemoteAllergensByDate.filterKeys { it in startIso..endIso }.flatMap { (date, events) ->
                    val entryId = dateToIdMap[date]?.id ?: 0L
                    events.map { e -> AllergenEntry(0L, entryId, e.name, e.category, e.severity) }
                }
                val allergens = (localAllergens + extraChildAllergenList + ownRemoteAllergenList)
                    .filter { it.diaryEntryId !in excludedEntryIds }

                val localMedicationEntries = if (showOwnData || activeTargetUid != null) try {
                    dao.getMedicationEntriesInRange(startIso, endIso, activeTargetUid)
                } catch (_: Exception) { emptyList() } else emptyList()
                val localMedicationRecords = if (showOwnData || activeTargetUid != null) try {
                    dao.getAllMedicationsOnce(activeTargetUid).associateBy { it.id }
                } catch (_: Exception) { emptyMap() } else emptyMap()
                val localEntryIds    = localMedicationEntries.map { it.id }.toSet()
                val localRecordIds   = localMedicationRecords.keys
                val localRecordNames = localMedicationRecords.values.map { it.name }.toSet()
                val extraRemoteEntries = ownRemoteMedicationEntries
                    .filter { it.id !in localEntryIds &&
                        it.startDate <= endIso &&
                        (it.endDate == null || it.endDate >= startIso) }
                val extraRemoteRecords = ownRemoteMedicationRecords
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
                    symptoms           = symptoms,
                    allergens          = allergens,
                    oieByStation    = oieByStation,
                    medicationPeriods  = medicationPeriods,
                    startIso           = startIso,
                    endIso             = endIso
                )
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
                _uiState.value = CorrelationUiState.Error
            }
        }
    }

}
