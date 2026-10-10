package ee.nano.ui.oie

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SelectedAppContext
import ee.nano.util.DateUtils
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.mergeMedicationLayers
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.lastMeasuredDay
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.domain.model.remoteErrorKind
import ee.nano.domain.model.OieDataPoint
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.OieStats
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.OieTrend
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.usecase.UpdateMeasuredDateUseCase
import ee.nano.util.AppLog
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val TAG = "OieViewModel"

private const val LAGGING_STATION_BUFFER_DAYS = 14

private const val TREND_UP_FACTOR = 1.15

private const val TREND_DOWN_FACTOR = 0.85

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
    data class Error(val kind: RemoteErrorKind) : OieUiState()
}

class OieViewModel(
    private val repository:         IOieRepository,
    private val diaryEntries:       IDiaryEntryRepository,
    private val symptomCatalog:     ISymptomCatalogRepository,
    private val dayMarks:           IDayMarkRepository,
    private val medications:        IMedicationRepository,
    private val profileStore:       IUserProfileRepository,
    private val contextRepo:        ISelectedContextRepository,
    private val updateMeasuredDate: UpdateMeasuredDateUseCase,
    private val savedState:         SavedStateHandle
) : ViewModel() {

    internal companion object {
        const val KEY_ACTIVE_TAB = "oie.activeTab"
    }

    private val _uiState = MutableStateFlow<OieUiState>(OieUiState.Loading)
    val uiState: StateFlow<OieUiState> = _uiState.asStateFlow()

    private var fetchJob: Job? = null

    private val initialPeriod = contextRepo.selectedContext.value.customRangeOrNull()

    private val _selectedPreset = MutableStateFlow(contextRepo.selectedContext.value.dateRangePreset)
    val selectedPreset: StateFlow<DateRangePreset> = _selectedPreset.asStateFlow()

    private val _activeTab = MutableStateFlow(ActiveTab.fromSavedName(savedState.get<Any?>(KEY_ACTIVE_TAB) as? String))
    val activeTab: StateFlow<ActiveTab> = _activeTab.asStateFlow()

    private val _selectedStation = MutableStateFlow(profileStore.getSelectedStation())
    val selectedStation: StateFlow<OieStation> = _selectedStation.asStateFlow()

    private val _customStartDate = MutableStateFlow(initialPeriod?.first)
    val customStartDate: StateFlow<String?> = _customStartDate.asStateFlow()

    private val _customEndDate = MutableStateFlow(initialPeriod?.second)
    val customEndDate: StateFlow<String?> = _customEndDate.asStateFlow()

    private val _useCustomRange = MutableStateFlow(initialPeriod != null)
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

    val showSymptoms: StateFlow<Boolean> = profileStore.showSymptomsFlow

    private val _symptomMarkedDates = MutableStateFlow<Set<String>>(emptySet())
    val symptomMarkedDates: StateFlow<Set<String>> = _symptomMarkedDates.asStateFlow()

    private val _symptomsByDate = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val symptomsByDate: StateFlow<Map<String, List<String>>> = _symptomsByDate.asStateFlow()

    private val _showMedications = MutableStateFlow(false)
    val showMedications: StateFlow<Boolean> = _showMedications.asStateFlow()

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
            try { _allSymptoms.value = symptomCatalog.getAllSymptomsOnce() } catch (e: CancellationException) { throw e } catch (_: Exception) {}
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
                _allMedicationRecords.value = medications.getAllMedicationsOnce(_activeTargetUid)
            } catch (e: CancellationException) {
                throw e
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

    fun setTab(tab: ActiveTab) {
        _activeTab.value = tab
        savedState[KEY_ACTIVE_TAB] = tab.name
    }

    fun toggleShowSymptoms() {
        profileStore.setShowSymptoms(!showSymptoms.value)
    }

    fun toggleShowMedications() {
        val newValue = _showMedications.updateAndGet { !it }
        if (newValue) {
            loadMedicationPeriods()
        } else {
            _medicationPeriods.value = emptyList()
        }
    }

    private val _activeRangeStart = MutableStateFlow(DateUtils.today())
    private val _activeRangeEnd = MutableStateFlow(DateUtils.today())

    fun fetchOieData() {
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            _uiState.value = OieUiState.Loading
            try {
                val isPreset = !(_useCustomRange.value &&
                               _customStartDate.value != null &&
                               _customEndDate.value != null)

                val rangeStr = if (!isPreset) {
                    "${DateUtils.isoToApiFormat(_customStartDate.value!!)}," +
                    DateUtils.isoToApiFormat(_customEndDate.value!!)
                } else {
                    _selectedPreset.value.toRange(extraDays = LAGGING_STATION_BUFFER_DAYS)
                }
                val station = _selectedStation.value
                val rawData = repository.getOieData(rangeStr, station).filterNot { it.isForecast }

                val today = DateUtils.today()

                val lastMeasuredIso = rawData.lastMeasuredDay(today)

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
                val sorted  = sortIndicators(stats)
                _uiState.value = OieUiState.Success(data, stats, sorted, station, lastMeasuredIso)
                
                if (showSymptoms.value)    loadSymptomMarks()
                if (_showMedications.value) loadMedicationPeriods()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "fetchOieData failed", e)
                _uiState.value = OieUiState.Error(e.remoteErrorKind())
            }
        }
    }

    private fun loadSymptomMarks() {
        viewModelScope.launch {
            try {
                val (startIso, endIso) = effectiveDateRange()
                val symptomIds = _monitoredSymptomIds.value
                
                val monitorsAllSymptoms = symptomIds.isEmpty()
                val showQuickMarks = monitorsAllSymptoms || MARKED_DAY_SYMPTOM_ID in symptomIds
                val localMarkedDates = if (showQuickMarks) {
                    dayMarks.getMarkedDatesInRange(startIso, endIso, _activeTargetUid).toSet()
                } else emptySet()
                
                val externalMarkedDates = if (showQuickMarks) {
                    _externalSymptomMarks.value
                        .filter { it.date in startIso..endIso }
                        .map { it.date }
                        .toSet()
                } else emptySet()
                
                _symptomMarkedDates.value = localMarkedDates + externalMarkedDates

                val symptomRecords = symptomCatalog.getAllSymptomsOnce().associateBy { it.id }
                val diarySymptoms = diaryEntries.getDiarySymptomsInRange(startIso, endIso, _activeTargetUid)
                val entries = diaryEntries.getEntriesInRange(startIso, endIso, _activeTargetUid)
                val entryIdToDate = entries.associate { it.id to it.date }
                
                val specificIds = symptomIds.filter { it > 0 }
                val filteredDiarySymptoms = when {
                    monitorsAllSymptoms -> diarySymptoms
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

            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _symptomMarkedDates.value = emptySet()
                _symptomsByDate.value = emptyMap()
            }
        }
    }

    private fun loadMedicationPeriods() {
        viewModelScope.launch {
            try {
                val (startIso, endIso) = effectiveDateRange()
                val localEntries = medications.getMedicationEntriesInRange(startIso, endIso, _activeTargetUid)
                val localRecords = medications.getAllMedicationsOnce(_activeTargetUid)

                val externalEntries = _externalMedicationEntries.value.filter { entry ->
                    entry.startDate <= endIso && (entry.endDate == null || entry.endDate >= startIso)
                }
                val merged = mergeMedicationLayers(
                    MedicationLayer(localEntries, localRecords),
                    MedicationLayer(externalEntries, _externalMedicationRecords.value)
                )
                val allEntries = merged.entries
                val allRecords = merged.records.associateBy { it.id }

                _medicationPeriods.value = allEntries.mapNotNull { entry ->
                    val record = allRecords[entry.medicationId] ?: return@mapNotNull null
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
            } catch (e: CancellationException) {
                throw e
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
                    floatValues.size < 2 -> OieTrend.STABLE
                    secondAvg > firstAvg * TREND_UP_FACTOR -> OieTrend.UP
                    secondAvg < firstAvg * TREND_DOWN_FACTOR -> OieTrend.DOWN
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

    private fun sortIndicators(stats: Map<Int, OieStats>): List<Int> =
        stats.keys.sortedByDescending { stats[it]?.maxValue ?: 0f }

    init {
        val initialStation = _selectedStation.value
        viewModelScope.launch {
            var first = true
            contextRepo.selectedContext.map { it.station }.distinctUntilChanged().collect { station ->
                val skip = first && station == initialStation
                first = false
                if (!skip) setStation(station)
            }
        }
        val initialPreset = _selectedPreset.value
        viewModelScope.launch {
            var first = true
            contextRepo.selectedContext.map { it.dateRangePreset to it.customRangeOrNull() }.distinctUntilChanged().collect { (preset, custom) ->
                val skip = first && preset == initialPreset && custom == initialPeriod
                first = false
                if (skip) return@collect
                if (custom != null) {
                    _selectedPreset.value = preset
                    setCustomDateRange(custom.first, custom.second)
                } else {
                    selectPreset(preset)
                }
            }
        }
        viewModelScope.launch {
            contextRepo.selectedContext.map { it.monitoredSymptomIds }.distinctUntilChanged().collect { setMonitoredSymptomIds(it) }
        }
        viewModelScope.launch {
            _uiState.collect { state ->
                if (state is OieUiState.Success) updateMeasuredDate.setLastMeasuredDate(state.lastMeasuredDate, state.station)
            }
        }
    }
}

private fun SelectedAppContext.customRangeOrNull(): Pair<String, String>? {
    val start = dateRange.startIso
    val end = dateRange.endIso
    return if (useCustomRange && !start.isNullOrBlank() && !end.isNullOrBlank()) start to end else null
}
