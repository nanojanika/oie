package ee.nano.ui.oie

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
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.asStateFlow

sealed class OieUiState {
    object Loading : OieUiState()
    data class Success(
        val measurements: List<OieMeasurement>,
        val stats: Map<Int, OieStats>,
        val sortedIndicatorIds: List<Int>
    ) : OieUiState()
    data class Error(val message: String) : OieUiState()
}

class OieViewModel(application: Application) : AndroidViewModel(application) {

    private val repository   = OieRepository()
    private val dao          = DiaryDatabase.getInstance(application).diaryDao()
    private val profileStore = UserProfileStore(application)

    private val _uiState = MutableStateFlow<OieUiState>(OieUiState.Loading)
    val uiState: StateFlow<OieUiState> = _uiState

    private val _selectedPreset = MutableStateFlow(DateRangePreset.DAYS_30)
    val selectedPreset: StateFlow<DateRangePreset> = _selectedPreset

    private val _sortMode = MutableStateFlow(SortMode.BY_VALUE)
    val sortMode: StateFlow<SortMode> = _sortMode

    private val _activeTab = MutableStateFlow(ActiveTab.CURRENT)
    val activeTab: StateFlow<ActiveTab> = _activeTab

    private val _selectedStation = MutableStateFlow(profileStore.getSelectedStation())
    val selectedStation: StateFlow<OieStation> = _selectedStation.asStateFlow()

    private val _customStartDate = MutableStateFlow<String?>(null)
    val customStartDate: StateFlow<String?> = _customStartDate.asStateFlow()

    private val _customEndDate = MutableStateFlow<String?>(null)
    val customEndDate: StateFlow<String?> = _customEndDate.asStateFlow()

    private val _useCustomRange = MutableStateFlow(false)
    val useCustomRange: StateFlow<Boolean> = _useCustomRange.asStateFlow()

    private val _isGuestMode = MutableStateFlow(false)

    fun setGuestMode(enabled: Boolean) {
        if (_isGuestMode.value == enabled) return
        _isGuestMode.value = enabled
        if (enabled) {
            _symptomMarkedDates.value = emptySet()
            _medicationPeriods.value  = emptyList()
        }
        if (_showSymptoms.value)    loadSymptomMarks()
        if (_showMedications.value) loadMedicationPeriods()
    }

    private val _showSymptoms = MutableStateFlow(false)
    val showSymptoms: StateFlow<Boolean> = _showSymptoms

    private val _symptomMarkedDates = MutableStateFlow<Set<String>>(emptySet())
    val symptomMarkedDates: StateFlow<Set<String>> = _symptomMarkedDates

    private val _showMedications = MutableStateFlow(false)
    val showMedications: StateFlow<Boolean> = _showMedications

    private val _medicationPeriods = MutableStateFlow<List<MedicationPeriodDisplay>>(emptyList())
    val medicationPeriods: StateFlow<List<MedicationPeriodDisplay>> = _medicationPeriods.asStateFlow()

    private val _allMedicationRecords = MutableStateFlow<List<MedicationRecord>>(emptyList())
    val allMedicationRecords: StateFlow<List<MedicationRecord>> = _allMedicationRecords.asStateFlow()

    init {
        fetchOieData()
        loadAllMedicationRecords()
    }

    private fun loadAllMedicationRecords() {
        viewModelScope.launch {
            try {
                _allMedicationRecords.value = dao.getAllMedicationsOnce()
            } catch (_: Exception) {
            }
        }
    }

    fun selectPreset(preset: DateRangePreset) {
        _useCustomRange.value = false
        _customStartDate.value = null
        _customEndDate.value = null
        _selectedPreset.value = preset
        fetchOieData()
    }

    fun setCustomDateRange(start: String, end: String) {
        _customStartDate.value = start
        _customEndDate.value   = end
        _useCustomRange.value  = true
        fetchOieData()
    }

    fun setStation(station: OieStation) {
        _selectedStation.value = station
        profileStore.setSelectedStation(station.id)
        fetchOieData()
    }

    fun setSortMode(mode: SortMode) {
        _sortMode.value = mode
        val current = _uiState.value
        if (current is OieUiState.Success) {
            _uiState.value = current.copy(
                sortedIndicatorIds = sortIndicators(current.stats, mode)
            )
        }
    }

    fun setTab(tab: ActiveTab) {
        _activeTab.value = tab
    }

    fun toggleShowSymptoms() {
        val newValue = !_showSymptoms.value
        _showSymptoms.value = newValue
        if (newValue) {
            loadSymptomMarks()
        } else {
            _symptomMarkedDates.value = emptySet()
        }
    }

    fun toggleShowMedications() {
        val newValue = !_showMedications.value
        _showMedications.value = newValue
        if (newValue) {
            loadMedicationPeriods()
        } else {
            _medicationPeriods.value = emptyList()
        }
    }

    fun fetchOieData() {
        viewModelScope.launch {
            _uiState.value = OieUiState.Loading
            try {
                val range = if (_useCustomRange.value &&
                               _customStartDate.value != null &&
                               _customEndDate.value != null) {
                    "${isoToApiFormat(_customStartDate.value!!)}," +
                    isoToApiFormat(_customEndDate.value!!)
                } else {
                    _selectedPreset.value.toRange()
                }
                val station = _selectedStation.value
                val data    = repository.getOieData(range, station)
                val stats   = computeStats(data)
                val sorted  = sortIndicators(stats, _sortMode.value)
                _uiState.value = OieUiState.Success(data, stats, sorted)
                if (_showSymptoms.value)    loadSymptomMarks()
                if (_showMedications.value) loadMedicationPeriods()
            } catch (e: Exception) {
                _uiState.value = OieUiState.Error(e.localizedMessage ?: "Tundmatu viga")
            }
        }
    }

    private fun loadSymptomMarks() {
        if (_isGuestMode.value) {
            _symptomMarkedDates.value = emptySet()
            return
        }
        viewModelScope.launch {
            try {
                val (startIso, endIso) = effectiveDateRange()
                val dates = dao.getMarkedDatesInRange(startIso, endIso).toSet()
                _symptomMarkedDates.value = dates
            } catch (_: Exception) {
                _symptomMarkedDates.value = emptySet()
            }
        }
    }

    private fun loadMedicationPeriods() {
        if (_isGuestMode.value) {
            _medicationPeriods.value = emptyList()
            return
        }
        viewModelScope.launch {
            try {
                val (startIso, endIso) = effectiveDateRange()
                val entries  = dao.getMedicationEntriesInRange(startIso, endIso)
                val records  = dao.getAllMedicationsOnce().associateBy { it.id }
                _medicationPeriods.value = entries.mapNotNull { entry ->
                    val record = records[entry.medicationId] ?: return@mapNotNull null
                    MedicationPeriodDisplay(
                        medicationName = record.name,
                        category       = record.category,
                        startDate      = entry.startDate,
                        endDate        = entry.endDate,
                        status         = entry.status
                    )
                }
            } catch (_: Exception) {
                _medicationPeriods.value = emptyList()
            }
        }
    }

    private fun effectiveDateRange(): Pair<String, String> {
        val start = _customStartDate.value
        val end   = _customEndDate.value
        return if (_useCustomRange.value && start != null && end != null) {
            start to end
        } else {
            isoDateDaysAgo(_selectedPreset.value.days) to isoDateToday()
        }
    }

    private fun isoDateToday(): String {
        val c = java.util.Calendar.getInstance()
        return "%04d-%02d-%02d".format(
            c.get(java.util.Calendar.YEAR),
            c.get(java.util.Calendar.MONTH) + 1,
            c.get(java.util.Calendar.DAY_OF_MONTH)
        )
    }

    private fun isoDateDaysAgo(days: Int): String {
        val c = java.util.Calendar.getInstance()
        c.add(java.util.Calendar.DAY_OF_YEAR, -days)
        return "%04d-%02d-%02d".format(
            c.get(java.util.Calendar.YEAR),
            c.get(java.util.Calendar.MONTH) + 1,
            c.get(java.util.Calendar.DAY_OF_MONTH)
        )
    }

    private fun computeStats(measurements: List<OieMeasurement>): Map<Int, OieStats> {
        return measurements
            .groupBy { it.indicator }
            .mapValues { (indicatorId, readings) ->

                val dataPoints = readings
                    .sortedBy { it.measured }
                    .map { m -> Pair(m.measured.take(10), m.value.toFloatOrNull() ?: 0f) }

                val floatValues = dataPoints.map { it.second }
                val maxVal = floatValues.maxOrNull() ?: 0f
                val avgVal = if (floatValues.isEmpty()) 0f
                             else floatValues.average().toFloat()

                val peakPair = dataPoints.maxByOrNull { it.second }
                val peakDate = formatIsoDate(peakPair?.first ?: "")

                val mid = floatValues.size / 2
                val firstAvg  = if (mid > 0) floatValues.take(mid).average() else 0.0
                val secondAvg = if (floatValues.size - mid > 0) floatValues.drop(mid).average() else 0.0
                val trend = when {
                    secondAvg > firstAvg * 1.15 -> OieTrend.UP
                    secondAvg < firstAvg * 0.85 -> OieTrend.DOWN
                    else                         -> OieTrend.STABLE
                }

                OieStats(
                    indicatorId  = indicatorId,
                    maxValue     = maxVal,
                    avgValue     = avgVal,
                    peakDate     = peakDate,
                    totalReadings = readings.size,
                    trend        = trend,
                    dataPoints   = dataPoints
                )
            }
    }

    private fun sortIndicators(stats: Map<Int, OieStats>, mode: SortMode): List<Int> =
        when (mode) {
            SortMode.BY_VALUE -> stats.keys.sortedByDescending { stats[it]?.maxValue ?: 0f }
            SortMode.BY_NAME  -> stats.keys.sortedBy {
                OieIndicator.fromId(it)?.displayNameEt ?: "Ω$it"
            }
            SortMode.BY_TREND -> stats.keys.sortedWith(
                compareByDescending<Int> {
                    when (stats[it]?.trend) {
                        OieTrend.UP     -> 2
                        OieTrend.STABLE -> 1
                        else               -> 0
                    }
                }.thenByDescending { stats[it]?.maxValue ?: 0f }
            )
        }

    private fun isoToApiFormat(iso: String): String {
        val parts = iso.split("-")
        return if (parts.size == 3) "${parts[2]}.${parts[1]}.${parts[0]}" else iso
    }

    private fun formatIsoDate(iso: String): String {
        if (iso.length < 10) return iso
        val p = iso.split("-")
        return if (p.size == 3) "${p[2]}.${p[1]}.${p[0]}" else iso
    }
}
