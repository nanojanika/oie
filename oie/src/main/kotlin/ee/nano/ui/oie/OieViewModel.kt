package ee.nano.ui.oie

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.SymptomMark
import ee.nano.util.DateUtils
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.OieDataPoint
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.OieStats
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.OieTrend
import ee.nano.domain.enum.SortMode
import ee.nano.data.local.DiaryDao
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.repository.IUserProfileRepository
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "OieViewModel"

sealed class OieUiState {
    object Loading : OieUiState()
    data class Success(
        val measurements: List<OieMeasurement>,
        val stats: Map<Int, OieStats>,
        val sortedIndicatorIds: List<Int>,
        val station: OieStation,
        val lastMeasuredDate: String?,
        val symptomsByDate: Map<String, List<String>> = emptyMap()
    ) : OieUiState()
    object Error : OieUiState()
}

class OieViewModel(
    private val repository:         IOieRepository,
    private val dao:                DiaryDao,
    private val profileStore:       IUserProfileRepository
) : ViewModel() {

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

    private val _externalSymptomMarks = MutableStateFlow<List<SymptomMark>>(emptyList())
    private val _externalMedicationEntries = MutableStateFlow<List<MedicationEntry>>(emptyList())
    private val _externalMedicationRecords = MutableStateFlow<List<MedicationRecord>>(emptyList())

    fun setExternalSymptomData(marks: List<SymptomMark>) {
        _externalSymptomMarks.value = marks
        if (showSymptoms.value) loadSymptomMarks()
    }

    fun setExternalMedicationData(entries: List<MedicationEntry>, records: List<MedicationRecord>) {
        _externalMedicationEntries.value = entries
        _externalMedicationRecords.value = records
        if (_showMedications.value) loadMedicationPeriods()
    }

    private var _activeTargetUid: String? = null

    fun setActiveTargetUid(uid: String?) {
        if (_activeTargetUid == uid) return
        _activeTargetUid = uid
        loadAllMedicationRecords()
        if (showSymptoms.value)    loadSymptomMarks()
        if (_showMedications.value) loadMedicationPeriods()
    }

    private val _isGuestMode = MutableStateFlow(false)

    fun setGuestMode(enabled: Boolean) {
        if (_isGuestMode.value == enabled) return
        _isGuestMode.value = enabled
        if (enabled) {
            _symptomMarkedDates.value = emptySet()
            _medicationPeriods.value  = emptyList()
        }
        if (showSymptoms.value)    loadSymptomMarks()
        if (_showMedications.value) loadMedicationPeriods()
    }

    val showSymptoms: StateFlow<Boolean> = profileStore.showSymptomsFlow

    private val _symptomMarkedDates = MutableStateFlow<Set<String>>(emptySet())
    val symptomMarkedDates: StateFlow<Set<String>> = _symptomMarkedDates

    private val _symptomsByDate = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val symptomsByDate: StateFlow<Map<String, List<String>>> = _symptomsByDate

    private val _showMedications = MutableStateFlow(false)
    val showMedications: StateFlow<Boolean> = _showMedications

    private val _medicationPeriods = MutableStateFlow<List<MedicationPeriodDisplay>>(emptyList())
    val medicationPeriods: StateFlow<List<MedicationPeriodDisplay>> = _medicationPeriods.asStateFlow()

    private val _allMedicationRecords = MutableStateFlow<List<MedicationRecord>>(emptyList())
    val allMedicationRecords: StateFlow<List<MedicationRecord>> = _allMedicationRecords.asStateFlow()

    private val _monitoredSymptomIds = MutableStateFlow<Set<Long>>(emptySet())
    val monitoredSymptomIds: StateFlow<Set<Long>> = _monitoredSymptomIds.asStateFlow()

    fun setMonitoredSymptomIds(ids: Set<Long>) {
        if (_monitoredSymptomIds.value == ids) return
        _monitoredSymptomIds.value = ids
        if (showSymptoms.value) loadSymptomMarks()
    }

    private val _allSymptoms = MutableStateFlow<List<SymptomRecord>>(emptyList())
    val allSymptoms: StateFlow<List<SymptomRecord>> = _allSymptoms.asStateFlow()

    private fun loadAllSymptoms() {
        viewModelScope.launch {
            try { _allSymptoms.value = dao.getAllSymptomsOnce() } catch (_: Exception) {}
        }
    }

    init {
        fetchOieData()
        loadAllMedicationRecords()
        loadAllSymptoms()

        viewModelScope.launch {
            showSymptoms.collect { enabled ->
                if (enabled) {
                    loadSymptomMarks()
                } else {
                    _symptomMarkedDates.value = emptySet()
                    _symptomsByDate.value = emptyMap()
                }
            }
        }
    }

    private fun loadAllMedicationRecords() {
        viewModelScope.launch {
            try {
                _allMedicationRecords.value = dao.getAllMedicationsOnce(_activeTargetUid)
            } catch (_: Exception) {
            }
        }
    }

    fun selectPreset(preset: DateRangePreset) {
        if (!_useCustomRange.value && _selectedPreset.value == preset && _uiState.value !is OieUiState.Loading) return
        _useCustomRange.value = false
        _customStartDate.value = null
        _customEndDate.value = null
        _selectedPreset.value = preset
        fetchOieData()
    }

    fun setCustomDateRange(start: String, end: String) {
        val range = DateRange.of(start, end)
        if (_useCustomRange.value && _customStartDate.value == range.startIso && _customEndDate.value == range.endIso) return
        _customStartDate.value = range.startIso
        _customEndDate.value   = range.endIso
        _useCustomRange.value  = true
        fetchOieData()
    }

    fun setStation(station: OieStation) {
        if (_selectedStation.value == station && _uiState.value !is OieUiState.Loading) return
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
        profileStore.setShowSymptoms(!showSymptoms.value)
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

    private val _activeRangeStart = MutableStateFlow(DateUtils.today())
    private val _activeRangeEnd = MutableStateFlow(DateUtils.today())

    fun fetchOieData() {
        viewModelScope.launch {
            _uiState.value = OieUiState.Loading
            try {
                val isPreset = !(_useCustomRange.value &&
                               _customStartDate.value != null &&
                               _customEndDate.value != null)

                val rangeStr = if (!isPreset) {
                    "${DateUtils.isoToApiFormat(_customStartDate.value!!)}," +
                    DateUtils.isoToApiFormat(_customEndDate.value!!)
                } else {
                    _selectedPreset.value.toRange(extraDays = 14)
                }
                val station = _selectedStation.value
                val rawData = repository.getOieData(rangeStr, station).filterNot { it.isForecast }

                val today = DateUtils.today()

                val lastMeasuredIso = rawData
                    .filter { it.value.toFloatOrNull() ?: 0f > 0f }
                    .maxOfOrNull { it.measured.take(10) }

                val (effectiveStart, effectiveEnd) = when {
                    !isPreset -> {
                        _customStartDate.value!! to _customEndDate.value!!
                    }
                    lastMeasuredIso != null -> {
                        val end = lastMeasuredIso
                        val start = DateUtils.addDays(end, -(_selectedPreset.value.days - 1))
                        start to end
                    }
                    else -> {
                        DateUtils.daysAgo(_selectedPreset.value.days - 1) to today
                    }
                }

                _activeRangeStart.value = effectiveStart
                _activeRangeEnd.value = effectiveEnd

                val data = rawData.filter { it.measured.take(10) in effectiveStart..effectiveEnd }

                val stats   = computeStats(data)
                val sorted  = sortIndicators(stats, _sortMode.value)
                _uiState.value = OieUiState.Success(data, stats, sorted, station, lastMeasuredIso)
                
                if (showSymptoms.value)    loadSymptomMarks()
                if (_showMedications.value) loadMedicationPeriods()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "fetchOieData failed", e)
                _uiState.value = OieUiState.Error
            }
        }
    }

    private fun loadSymptomMarks() {
        if (_isGuestMode.value) {
            _symptomMarkedDates.value = emptySet()
            _symptomsByDate.value = emptyMap()
            return
        }
        viewModelScope.launch {
            try {
                val (startIso, endIso) = effectiveDateRange()
                val symptomIds = _monitoredSymptomIds.value
                
                val showQuickMarks = symptomIds.isEmpty() || -1L in symptomIds
                val localMarkedDates = if (showQuickMarks) {
                    dao.getMarkedDatesInRange(startIso, endIso, _activeTargetUid).toSet()
                } else emptySet()
                
                val externalMarkedDates = if (showQuickMarks) {
                    _externalSymptomMarks.value
                        .filter { it.date in startIso..endIso }
                        .map { it.date }
                        .toSet()
                } else emptySet()
                
                _symptomMarkedDates.value = localMarkedDates + externalMarkedDates

                val symptomRecords = dao.getAllSymptomsOnce().associateBy { it.id }
                val diarySymptoms = dao.getDiarySymptomsInRange(startIso, endIso, _activeTargetUid)
                val entries = dao.getEntriesInRange(startIso, endIso, _activeTargetUid)
                val entryIdToDate = entries.associate { it.id to it.date }
                
                val specificIds = symptomIds.filter { it > 0 }
                val filteredDiarySymptoms = when {
                    symptomIds.isEmpty() -> diarySymptoms
                    specificIds.isNotEmpty() -> diarySymptoms.filter { it.symptomId in specificIds }
                    else -> emptyList()
                }

                val symptomsMap = filteredDiarySymptoms
                    .mapNotNull { ds ->
                        val date = entryIdToDate[ds.diaryEntryId] ?: return@mapNotNull null
                        val record = symptomRecords[ds.symptomId] ?: return@mapNotNull null
                        date to "${record.icon} ${record.nameEt}"
                    }
                    .groupBy({ it.first }, { it.second })
                    .mapValues { it.value.distinct() }
                
                _symptomsByDate.value = symptomsMap

            } catch (_: Exception) {
                _symptomMarkedDates.value = emptySet()
                _symptomsByDate.value = emptyMap()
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
                val localEntries = dao.getMedicationEntriesInRange(startIso, endIso, _activeTargetUid)
                val localRecords = dao.getAllMedicationsOnce(_activeTargetUid).associateBy { it.id }
                
                val externalEntries = _externalMedicationEntries.value.filter { entry ->
                    entry.startDate <= endIso && (entry.endDate == null || entry.endDate >= startIso)
                }
                val externalRecords = _externalMedicationRecords.value.associateBy { it.id }
                
                val allEntries = (localEntries + externalEntries).distinctBy { it.id }
                val allRecords = localRecords + externalRecords

                _medicationPeriods.value = allEntries.mapNotNull { entry ->
                    val record = allRecords[entry.medicationId] ?: return@mapNotNull null
                    MedicationPeriodDisplay(
                        medicationName       = record.name,
                        category             = record.category,
                        startDate            = entry.startDate,
                        endDate              = entry.endDate,
                        status               = entry.status,
                        reminderType         = entry.reminderType,
                        reminderIntervalDays = entry.reminderIntervalDays,
                        reminderWeekdays     = entry.reminderWeekdays
                    )
                }
            } catch (_: Exception) {
                _medicationPeriods.value = emptyList()
            }
        }
    }

    private fun effectiveDateRange(): Pair<String, String> {
        return _activeRangeStart.value to _activeRangeEnd.value
    }

    private fun computeStats(measurements: List<OieMeasurement>): Map<Int, OieStats> {
        return measurements
            .groupBy { it.indicator }
            .mapValues { (indicatorId, readings) ->

                val dataPoints = readings
                    .sortedBy { it.measured }
                    .map { m ->
                        OieDataPoint(
                            date = m.measured.take(10),
                            value = m.value.toFloatOrNull() ?: 0f,
                            isForecast = m.isForecast
                        )
                    }

                val floatValues = dataPoints.map { it.value }
                val maxVal = floatValues.maxOrNull() ?: 0f
                val avgVal = if (floatValues.isEmpty()) 0f
                             else floatValues.average().toFloat()

                val peakPair = dataPoints.maxByOrNull { it.value }
                val peakDate = DateUtils.isoToDisplay(peakPair?.date ?: "")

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

}
