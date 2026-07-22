package ee.nano.ui.analysis

import ee.nano.util.DateUtils
import ee.nano.data.local.DiaryDao
import ee.nano.data.local.UserProfileStore
import ee.nano.data.remote.OieRepository
import ee.nano.domain.analysis.CorrelationAnalyzer
import ee.nano.domain.analysis.CorrelationResult
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.enum.DateRangePreset

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed class CorrelationUiState {
    object Empty   : CorrelationUiState()
    object Loading : CorrelationUiState()
    data class Ready(val result: CorrelationResult, val preset: DateRangePreset) : CorrelationUiState()
    data class Error(val message: String) : CorrelationUiState()
}

class CorrelationViewModel(
    private val dao:          DiaryDao,
    private val repo:         OieRepository,
    private val profileStore: UserProfileStore
) : ViewModel() {

    private val _uiState = MutableStateFlow<CorrelationUiState>(CorrelationUiState.Loading)
    val uiState: StateFlow<CorrelationUiState> = _uiState

    private val _selectedPreset = MutableStateFlow(DateRangePreset.DAYS_30)
    val selectedPreset: StateFlow<DateRangePreset> = _selectedPreset

    private val _symptomMarkedDates = MutableStateFlow<Set<String>>(emptySet())
    val symptomMarkedDates: StateFlow<Set<String>> = _symptomMarkedDates.asStateFlow()

    private var extraChildEntries:      List<DiaryEntry>  = emptyList()
    private var extraChildSymptomMarks: List<SymptomMark> = emptyList()

    private var ownRemoteSymptomMarks:      List<SymptomMark>      = emptyList()
    private var ownRemoteMedicationEntries: List<MedicationEntry>  = emptyList()
    private var ownRemoteMedicationRecords: List<MedicationRecord> = emptyList()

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

    init { loadCorrelation() }

    fun selectPreset(preset: DateRangePreset) {
        _selectedPreset.value = preset
        loadCorrelation()
    }

    fun setChildEntries(entries: List<DiaryEntry>) {
        extraChildEntries = entries
        loadCorrelation()
    }

    fun setChildSymptomMarks(marks: List<SymptomMark>) {
        extraChildSymptomMarks = marks
        loadCorrelation()
    }

    fun setOwnRemoteData(
        marks:            List<SymptomMark>,
        medicationEntries: List<MedicationEntry>,
        medicationRecords: List<MedicationRecord>
    ) {
        if (marks == ownRemoteSymptomMarks &&
            medicationEntries == ownRemoteMedicationEntries &&
            medicationRecords == ownRemoteMedicationRecords) return
        ownRemoteSymptomMarks      = marks
        ownRemoteMedicationEntries = medicationEntries
        ownRemoteMedicationRecords = medicationRecords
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

                val bufferedRange = preset.toRange(extraDays = 14)
                val oieDataRaw = try { repo.getOieData(bufferedRange, station) } catch (_: Exception) { emptyList() }

                val lastMeasuredIso = oieDataRaw
                    .filter {
                        val value = it.value.trim()
                        value.isNotBlank() && value != "0" && value != "Ei tuvastatud"
                    }
                    .maxOfOrNull { it.measured.take(10) }

                val (startIso, endIso) = when {
                    lastMeasuredIso != null -> {
                        val end = lastMeasuredIso
                        val start = DateUtils.addDays(end, -(preset.days - 1))
                        start to end
                    }
                    else -> {
                        DateUtils.daysAgo(preset.days - 1) to DateUtils.today()
                    }
                }

                val oieData = oieDataRaw.filter { it.measured.take(10) in startIso..endIso }

                val ownEntries = if (showOwnData || activeTargetUid != null) dao.getEntriesInRange(startIso, endIso, activeTargetUid) else emptyList()

                val childEntries = extraChildEntries.filter {
                    it.date in startIso..endIso
                }
                val entries = ownEntries + childEntries

                val ownMarkedDates: Set<String> = if (showOwnData || activeTargetUid != null) try {
                    dao.getMarkedDatesInRange(startIso, endIso, activeTargetUid).toSet()
                } catch (_: Exception) { emptySet() } else emptySet()
                val childMarkDates = extraChildSymptomMarks
                    .filter { it.date in startIso..endIso }
                    .map    { it.date }
                    .toSet()
                val ownRemoteMarkDates = ownRemoteSymptomMarks
                    .filter { it.date in startIso..endIso }
                    .map    { it.date }
                    .toSet()
                _symptomMarkedDates.value = ownMarkedDates + childMarkDates + ownRemoteMarkDates

                if (entries.isEmpty()) {
                    _uiState.value = CorrelationUiState.Empty
                    return@launch
                }

                val symptoms      = dao.getAllSymptomsOnce()
                val diarySymptoms = dao.getDiarySymptomsInRange(startIso, endIso, activeTargetUid)
                val allergens     = dao.getAllergensInRange(startIso, endIso)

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
                        status         = entry.status
                    )
                }

                val result = CorrelationAnalyzer.analyze(
                    entries            = entries,
                    allDiarySymptoms   = diarySymptoms,
                    symptoms           = symptoms,
                    allergens          = allergens,
                    oieMeasurements = oieData,
                    medicationPeriods  = medicationPeriods,
                    startIso           = startIso,
                    endIso             = endIso
                )
                _uiState.value = CorrelationUiState.Ready(result, preset)
            } catch (e: Exception) {
                _uiState.value = CorrelationUiState.Error(e.localizedMessage ?: "Tundmatu viga")
            }
        }
    }

    private fun rangeToIso(range: String): Pair<String, String> {
        val parts = range.split(",")
        return if (parts.size == 2) DateUtils.apiToIso(parts[0]) to DateUtils.apiToIso(parts[1])
               else "" to ""
    }
}
