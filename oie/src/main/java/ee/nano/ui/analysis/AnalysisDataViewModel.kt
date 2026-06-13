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
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Calendar

data class AnalysisDataUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val measurements: List<OieMeasurement> = emptyList(),
    val selectedStation: OieStation = OieStation.DEFAULT,
    val selectedIndicatorIds: Set<Int> = OieIndicator.values().map { it.id }.toSet(),
    val startDate: String = defaultStartIso(),
    val endDate: String = defaultEndIso(),
    val viewMode: AnalysisViewMode = AnalysisViewMode.GRAPH,
    val showSymptoms: Boolean = true,
    val symptomMarkedDates: Set<String> = emptySet(),
    val symptomSeverityByDate: Map<String, Int> = emptyMap(),
    val zoomLevel: Float = 1.0f,
    val showMedications: Boolean = true,
    val medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    val showSumSeries: Boolean = true
)

class AnalysisDataViewModel(application: Application) : AndroidViewModel(application) {

    private val db           = DiaryDatabase.getInstance(application)
    private val dao          = db.diaryDao()
    private val repo         = OieRepository()
    private val profileStore = UserProfileStore(application)

    private var externalSymptomMarks: List<SymptomMark> = emptyList()
    private var externalDiaryEntries: List<DiaryEntry>  = emptyList()

    private var ownRemoteSymptomMarks:      List<SymptomMark>      = emptyList()
    private var ownRemoteMedicationEntries: List<MedicationEntry>  = emptyList()
    private var ownRemoteMedicationRecords: List<MedicationRecord> = emptyList()

    private var externalMedicationEntries: List<MedicationEntry>  = emptyList()
    private var externalMedicationRecords: List<MedicationRecord> = emptyList()

    private var showOwnData: Boolean = true

    fun setShowOwnData(show: Boolean) {
        if (show == showOwnData) return
        showOwnData = show
        fetchData()
    }

    private var isGuestMode: Boolean = false

    fun setGuestMode(enabled: Boolean) {
        if (enabled == isGuestMode) return
        isGuestMode = enabled
        fetchData()
    }

    private val _uiState = MutableStateFlow(
        AnalysisDataUiState(
            selectedStation = profileStore.getSelectedStation()
        )
    )
    val uiState: StateFlow<AnalysisDataUiState> = _uiState.asStateFlow()

    private val _csvExportEvent = MutableSharedFlow<String>(replay = 0)
    val csvExportEvent: SharedFlow<String> = _csvExportEvent.asSharedFlow()

    init { fetchData() }

    fun setStation(station: OieStation) {
        _uiState.value = _uiState.value.copy(selectedStation = station)
        fetchData()
    }

    fun toggleIndicator(id: Int) {
        val current = _uiState.value.selectedIndicatorIds.toMutableSet()
        if (id in current) current.remove(id) else current.add(id)
        _uiState.value = _uiState.value.copy(selectedIndicatorIds = current)
        fetchData()
    }

    fun setIndicators(ids: Set<Int>) {
        _uiState.value = _uiState.value.copy(selectedIndicatorIds = ids)
        fetchData()
    }

    fun setDateRange(start: String, end: String) {
        _uiState.value = _uiState.value.copy(startDate = start, endDate = end)
        fetchData()
    }

    fun setViewMode(mode: AnalysisViewMode) {
        _uiState.value = _uiState.value.copy(viewMode = mode)
    }

    fun toggleShowSymptoms() {
        _uiState.value = _uiState.value.copy(showSymptoms = !_uiState.value.showSymptoms)
    }

    fun toggleShowMedications() {
        _uiState.value = _uiState.value.copy(showMedications = !_uiState.value.showMedications)
    }

    fun toggleShowSum() {
        _uiState.value = _uiState.value.copy(showSumSeries = !_uiState.value.showSumSeries)
    }

    fun selectAllIndicators() {
        val allIds = OieIndicator.values().map { it.id }.toSet()
        _uiState.value = _uiState.value.copy(selectedIndicatorIds = allIds)
        fetchData()
    }

    fun deselectAllIndicators() {
        _uiState.value = _uiState.value.copy(selectedIndicatorIds = emptySet())
        fetchData()
    }

    fun zoomIn() {
        _uiState.value = _uiState.value.copy(zoomLevel = (_uiState.value.zoomLevel + 0.5f).coerceAtMost(4.0f))
    }

    fun zoomOut() {
        _uiState.value = _uiState.value.copy(zoomLevel = (_uiState.value.zoomLevel - 0.5f).coerceAtLeast(1.0f))
    }

    fun resetZoom() {
        _uiState.value = _uiState.value.copy(zoomLevel = 1.0f)
    }

    fun setZoom(zoom: Float) {
        _uiState.value = _uiState.value.copy(zoomLevel = zoom.coerceIn(1f, 4f))
    }

    fun exportCsv() {
        val state = _uiState.value
        viewModelScope.launch {
            val csv = buildCsv(state)
            _csvExportEvent.emit(csv)
        }
    }

    fun setExternalSymptomData(marks: List<SymptomMark>, diaryEntries: List<DiaryEntry>) {
        if (marks == externalSymptomMarks && diaryEntries == externalDiaryEntries) return
        externalSymptomMarks = marks
        externalDiaryEntries = diaryEntries
        fetchData()
    }

    fun setExternalMedicationData(
        entries: List<MedicationEntry>,
        records: List<MedicationRecord>
    ) {
        if (entries == externalMedicationEntries && records == externalMedicationRecords) return
        externalMedicationEntries = entries
        externalMedicationRecords = records
        fetchData()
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
        fetchData()
    }

    fun fetchData() {
        viewModelScope.launch {
            val state = _uiState.value
            _uiState.value = state.copy(isLoading = true, errorMessage = null)
            try {
                val range        = "${isoToApiDate(state.startDate)},${isoToApiDate(state.endDate)}"
                val indicatorStr = state.selectedIndicatorIds.sorted().joinToString(",")

                val measurements = if (state.selectedIndicatorIds.isEmpty()) {
                    emptyList()
                } else {
                    try {
                        repo.getOieDataCustom(indicatorStr, range, state.selectedStation)
                    } catch (_: Exception) {
                        emptyList()
                    }
                }

                val effectiveShowOwnLocal = showOwnData && !isGuestMode
                val ownMarkedDates: Set<String> = if (effectiveShowOwnLocal) try {
                    dao.getMarkedDatesInRange(state.startDate, state.endDate).toSet()
                } catch (_: Exception) {
                    emptySet()
                } else emptySet()
                val childMarkDates = externalSymptomMarks
                    .filter { it.date in state.startDate..state.endDate }
                    .map    { it.date }
                    .toSet()
                val ownRemoteMarkDates = ownRemoteSymptomMarks
                    .filter { it.date in state.startDate..state.endDate }
                    .map    { it.date }
                    .toSet()
                val markedDates = ownMarkedDates + childMarkDates + ownRemoteMarkDates

                val ownDiaryEntries: List<DiaryEntry> = if (effectiveShowOwnLocal) try {
                    dao.getEntriesInRange(state.startDate, state.endDate)
                } catch (_: Exception) {
                    emptyList()
                } else emptyList()
                val childDiaryEntries = externalDiaryEntries
                    .filter { it.date in state.startDate..state.endDate }
                val diaryEntries = ownDiaryEntries + childDiaryEntries
                val severityByDate: Map<String, Int> = diaryEntries
                    .groupBy { it.date }
                    .mapValues { (_, entries) -> entries.maxOf { it.overallSeverity } }

                val allSymptomDates = markedDates + severityByDate.keys

                val localMedicationEntries = if (effectiveShowOwnLocal) {
                    try {
                        dao.getMedicationEntriesInRange(state.startDate, state.endDate)
                    } catch (_: Exception) { emptyList() }
                } else emptyList()
                val localMedicationRecords = if (effectiveShowOwnLocal) {
                    try {
                        dao.getAllMedicationsOnce().associateBy { it.id }
                    } catch (_: Exception) { emptyMap() }
                } else emptyMap()
                val localEntryIds    = localMedicationEntries.map { it.id }.toSet()
                val localRecordIds   = localMedicationRecords.keys
                val localRecordNames = localMedicationRecords.values.map { it.name }.toSet()
                val extraRemoteEntries = ownRemoteMedicationEntries
                    .filter { it.id !in localEntryIds &&
                        it.startDate <= state.endDate &&
                        (it.endDate == null || it.endDate >= state.startDate) }
                val extraRemoteRecords = ownRemoteMedicationRecords
                    .filter { it.id !in localRecordIds && it.name !in localRecordNames }
                    .associateBy { it.id }
                val allKnownEntryIds    = localEntryIds + extraRemoteEntries.map { it.id }
                val allKnownRecordIds   = localRecordIds + extraRemoteRecords.keys
                val allKnownRecordNames = localRecordNames + extraRemoteRecords.values.map { it.name }
                val extraExternalEntries = externalMedicationEntries
                    .filter { it.id !in allKnownEntryIds &&
                        it.startDate <= state.endDate &&
                        (it.endDate == null || it.endDate >= state.startDate) }
                val extraExternalRecords = externalMedicationRecords
                    .filter { it.id !in allKnownRecordIds }
                    .associateBy { it.id }
                val medicationEntries = localMedicationEntries + extraRemoteEntries + extraExternalEntries
                val medicationRecords  = localMedicationRecords + extraRemoteRecords + extraExternalRecords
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

                _uiState.value = _uiState.value.copy(
                    isLoading             = false,
                    measurements          = measurements,
                    symptomMarkedDates    = allSymptomDates,
                    symptomSeverityByDate = severityByDate,
                    medicationPeriods     = medicationPeriods
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = e.localizedMessage ?: "Tundmatu viga"
                )
            }
        }
    }

    private fun buildCsv(state: AnalysisDataUiState): String {
        val selectedIndicators = OieIndicator.values()
            .filter { it.id in state.selectedIndicatorIds }
            .sortedBy { it.id }

        val byDate = mutableMapOf<String, MutableMap<Int, Float>>()
        state.measurements.forEach { m ->
            val date = m.measured.take(10)
            byDate.getOrPut(date) { mutableMapOf() }[m.indicator] = m.value.toFloatOrNull() ?: 0f
        }

        val sb = StringBuilder()
        sb.append("Kuupäev")
        selectedIndicators.forEach { ind -> sb.append(",").append(ind.displayNameEt) }
        sb.append(",Sümptom,Ravim\n")

        val allDates = byDate.keys.sorted()
        allDates.forEach { date ->
            sb.append(isoToDisplayDate(date))
            selectedIndicators.forEach { ind ->
                val v = byDate[date]?.get(ind.id) ?: 0f
                sb.append(",").append(if (v == 0f) "" else "%.0f".format(v))
            }
            val symCell = when {
                date !in state.symptomMarkedDates                  -> "Ei"
                state.symptomSeverityByDate.containsKey(date)      ->
                    "Jah (${state.symptomSeverityByDate[date]}/10)"
                else                                               -> "Jah"
            }
            sb.append(",").append(symCell)
            val medNames = state.medicationPeriods
                .filter { it.coversDate(date) }
                .joinToString("; ") { it.medicationName }
            sb.append(",").append(medNames)
            sb.append("\n")
        }
        return sb.toString()
    }

    private fun isoToApiDate(iso: String): String {
        val parts = iso.split("-")
        return if (parts.size == 3) "${parts[2]}.${parts[1]}.${parts[0]}" else iso
    }

    private fun isoToDisplayDate(iso: String): String = isoToApiDate(iso)
}

private fun defaultEndIso(): String {
    val cal = Calendar.getInstance()
    return "%04d-%02d-%02d".format(
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH) + 1,
        cal.get(Calendar.DAY_OF_MONTH)
    )
}

private fun defaultStartIso(): String {
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_MONTH, -13)
    return "%04d-%02d-%02d".format(
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH) + 1,
        cal.get(Calendar.DAY_OF_MONTH)
    )
}
