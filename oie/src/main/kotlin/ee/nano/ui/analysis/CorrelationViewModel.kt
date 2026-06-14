package ee.nano.ui.analysis

import ee.nano.util.*
import ee.nano.ui.theme.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.analysis.*
import ee.nano.data.local.*
import ee.nano.data.remote.*
import ee.nano.sync.*
import ee.nano.sync.firestore.*
import ee.nano.notification.*
import ee.nano.ui.common.*
import ee.nano.ui.navigation.*
import ee.nano.ui.oie.*
import ee.nano.ui.diary.*
import ee.nano.ui.analysis.*
import ee.nano.ui.settings.*
import ee.nano.ui.auth.*
import ee.nano.app.*

import android.app.Application
import androidx.lifecycle.AndroidViewModel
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

class CorrelationViewModel(application: Application) : AndroidViewModel(application) {

    private val db           = DiaryDatabase.getInstance(application)
    private val dao          = db.diaryDao()
    private val repo         = OieRepository()
    private val profileStore = UserProfileStore(application)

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
                val range    = preset.toRange()
                val station  = profileStore.getSelectedStation()
                val (startIso, endIso) = rangeToIso(range)

                val ownEntries = if (showOwnData) dao.getEntriesInRange(startIso, endIso) else emptyList()

                val childEntries = extraChildEntries.filter {
                    it.date in startIso..endIso
                }
                val entries = ownEntries + childEntries

                val ownMarkedDates: Set<String> = if (showOwnData) try {
                    dao.getMarkedDatesInRange(startIso, endIso).toSet()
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
                val diarySymptoms = dao.getDiarySymptomsInRange(startIso, endIso)
                val allergens     = dao.getAllergensInRange(startIso, endIso)
                val oieData    = try { repo.getOieData(range, station) } catch (_: Exception) { emptyList() }

                val localMedicationEntries = if (showOwnData) try {
                    dao.getMedicationEntriesInRange(startIso, endIso)
                } catch (_: Exception) { emptyList() } else emptyList()
                val localMedicationRecords = if (showOwnData) try {
                    dao.getAllMedicationsOnce().associateBy { it.id }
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
        return if (parts.size == 2) ddMmYyyyToIso(parts[0]) to ddMmYyyyToIso(parts[1])
               else "" to ""
    }

    private fun ddMmYyyyToIso(d: String): String {
        val p = d.split(".")
        return if (p.size == 3) "${p[2]}-${p[1]}-${p[0]}" else d
    }
}
