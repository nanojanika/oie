package ee.nano.ui.pollen

import ee.nano.domain.model.statusOn
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.customRangeOrNull
import ee.nano.util.DateUtils
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.mergeMedicationLayers
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.lastMeasuredDay
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.domain.model.isSourceServerFailure
import ee.nano.domain.model.remoteErrorKind
import ee.nano.domain.model.PollenDataPoint
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.PollenStats
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.PollenTrend
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.usecase.LoadMeasuredPollenUseCase
import ee.nano.domain.usecase.UpdateMeasuredDateUseCase
import ee.nano.ui.common.ShownPeriod
import ee.nano.util.AppLog
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingCommand
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private const val TAG = "PollenViewModel"

private const val TREND_UP_FACTOR = 1.15

private const val TREND_DOWN_FACTOR = 0.85

private const val MIN_READINGS_FOR_TREND = 2

sealed class PollenUiState {
    object Loading : PollenUiState()
    data class Success(
        val measurements: List<PollenMeasurement>,
        val stats: Map<Int, PollenStats>,
        val sortedIndicatorIds: List<Int>,
        val station: PollenStation,
        val lastMeasuredDate: String?,
        val latestKnown: Boolean = true
    ) : PollenUiState()
    data class Error(val kind: RemoteErrorKind, val sourceServerFailure: Boolean = false) : PollenUiState()
}

class PollenViewModel(
    private val loadMeasured:       LoadMeasuredPollenUseCase,
    private val diaryEntries:       IDiaryEntryRepository,
    private val symptomCatalog:     ISymptomCatalogRepository,
    private val dayMarks:           IDayMarkRepository,
    private val medications:        IMedicationRepository,
    private val profileStore:       IUserProfileRepository,
    private val contextRepo:        ISelectedContextRepository,
    private val updateMeasuredDate: UpdateMeasuredDateUseCase,
    ownRemoteData:                  OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData:     DependentsData,
    private val savedState:         SavedStateHandle
) : ViewModel() {

    internal companion object {
        const val KEY_ACTIVE_TAB = "pollen.activeTab"

        const val KEY_HEADER = "pollen.headerExpanded"
    }

    private val _pollenState = MutableStateFlow<PollenUiState>(PollenUiState.Loading)

    val pollenState: StateFlow<PollenUiState> = _pollenState.asStateFlow()

    private var fetchJob: Job? = null

    private var symptomJob: Job? = null
    private var medicationJob: Job? = null

    private val _activeRangeStart = MutableStateFlow(loadMeasured.currentDay())
    private val _activeRangeEnd = MutableStateFlow(_activeRangeStart.value)
    private val _loadedPresetEnd = MutableStateFlow<String?>(null)

    private val initialPeriod = contextRepo.selectedContext.value.customRangeOrNull()

    private val _selectedPreset = MutableStateFlow(contextRepo.selectedContext.value.dateRangePreset)
    val selectedPreset: StateFlow<DateRangePreset> = _selectedPreset.asStateFlow()

    private val _activeTab = MutableStateFlow(ActiveTab.fromSavedName(savedState.get<Any?>(KEY_ACTIVE_TAB) as? String))
    val activeTab: StateFlow<ActiveTab> = _activeTab.asStateFlow()

    val headerExpanded: StateFlow<Boolean> = savedState.getStateFlow(KEY_HEADER, false)

    fun setHeaderExpanded(expanded: Boolean) {
        savedState[KEY_HEADER] = expanded
    }

    private val _selectedStation = MutableStateFlow(profileStore.getSelectedStation())
    val selectedStation: StateFlow<PollenStation> = _selectedStation.asStateFlow()

    private val _customStartDate = MutableStateFlow(initialPeriod?.first)
    val customStartDate: StateFlow<String?> = _customStartDate.asStateFlow()

    private val _customEndDate = MutableStateFlow(initialPeriod?.second)
    val customEndDate: StateFlow<String?> = _customEndDate.asStateFlow()

    private val _useCustomRange = MutableStateFlow(initialPeriod != null)
    val useCustomRange: StateFlow<Boolean> = _useCustomRange.asStateFlow()

    private val feed = PollenSyncedFeed(contextRepo, ownRemoteData, linkedChildrenData, dependentsData)

    private val _externalSymptomMarks = MutableStateFlow<List<SymptomMark>>(emptyList())
    private val _externalMedicationEntries = MutableStateFlow<List<MedicationEntry>>(emptyList())
    private val _externalMedicationRecords = MutableStateFlow<List<MedicationRecord>>(emptyList())
    private val _externalDiaryDetails = MutableStateFlow<List<DiaryEntryWithDetails>>(emptyList())

    private var shownTargetUid: String? = null

    private var appliedFeed: PollenSyncedSnapshot? = null

    private fun applyFeed(load: Boolean = true) {
        val snapshot = feed.snapshot()
        if (snapshot == appliedFeed) return
        val before = appliedFeed
        appliedFeed = snapshot
        val personChanged = before?.targetUid != snapshot.targetUid || before == null
        if (personChanged && before != null) {
            _symptomMarkedDates.value = emptySet()
            _symptomsByDate.value = emptyMap()
            _medicationPeriods.value = emptyList()
        }
        shownTargetUid = snapshot.targetUid
        _externalSymptomMarks.value = snapshot.marks
        _externalMedicationEntries.value = snapshot.medicationEntries
        _externalMedicationRecords.value = snapshot.medicationRecords
        _externalDiaryDetails.value = snapshot.diaryDetails
        if (!load) return
        val reloadSymptoms = personChanged || before.marks != snapshot.marks || before.diaryDetails != snapshot.diaryDetails
        if (showSymptoms.value && reloadSymptoms) loadSymptomMarks()
        val reloadMedications = personChanged ||
            before.medicationEntries != snapshot.medicationEntries ||
            before.medicationRecords != snapshot.medicationRecords
        if (_showMedications.value && reloadMedications) loadMedicationPeriods()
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

    private val _monitoredSymptomIds = MutableStateFlow<Set<Long>>(contextRepo.selectedContext.value.monitoredSymptomIds)
    val monitoredSymptomIds: StateFlow<Set<Long>> = _monitoredSymptomIds.asStateFlow()

    fun setMonitoredSymptomIds(ids: Set<Long>) {
        if (_monitoredSymptomIds.value == ids) return
        _monitoredSymptomIds.value = ids
        if (showSymptoms.value) loadSymptomMarks()
    }

    val allSymptoms: StateFlow<List<SymptomRecord>> = flow { emitAll(symptomCatalog.getAllSymptoms()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        applyFeed(load = false)
        fetch(refresh = false)

        viewModelScope.launch {
            showSymptoms.collect { enabled ->
                if (enabled) {
                    loadSymptomMarks()
                } else {
                    symptomJob?.cancel()
                    _symptomMarkedDates.value = emptySet()
                    _symptomsByDate.value = emptyMap()
                }
            }
        }
    }

    fun selectPreset(preset: DateRangePreset) {
        if (!_useCustomRange.value && _selectedPreset.value == preset && _pollenState.value !is PollenUiState.Loading) return
        _useCustomRange.value = false
        _customStartDate.value = null
        _customEndDate.value = null
        _selectedPreset.value = preset
        fetch(refresh = false)
    }

    fun setCustomDateRange(start: String, end: String) {
        val range = DateRange.of(start, end)
        if (_useCustomRange.value && _customStartDate.value == range.startIso && _customEndDate.value == range.endIso) return
        _customStartDate.value = range.startIso
        _customEndDate.value   = range.endIso
        _useCustomRange.value  = true
        fetch(refresh = false)
    }

    fun setStation(station: PollenStation) {
        if (_selectedStation.value == station && _pollenState.value !is PollenUiState.Loading) return
        _selectedStation.value = station
        profileStore.setSelectedStation(station.id)
        fetch(refresh = false)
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
            medicationJob?.cancel()
            _medicationPeriods.value = emptyList()
        }
    }

    fun fetchPollenData(): Unit = fetch(refresh = true)

    private fun fetch(refresh: Boolean) {
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            _pollenState.value = PollenUiState.Loading
            try {
                val today = loadMeasured.currentDay()
                val custom = if (_useCustomRange.value) {
                    _customStartDate.value?.let { start -> _customEndDate.value?.let { end -> notAfter(start to end, today) } }
                } else null
                val station = _selectedStation.value
                val cityLatest = if (custom != null) async { cityLatestMeasuredDay(station, refresh) } else null
                val rawData = loadMeasured.period(_selectedPreset.value, custom, station, refresh)

                val latest = cityLatest?.await() ?: CityLatest(rawData.lastMeasuredDay(today), known = true)
                val lastMeasuredIso = latest.day

                val (effectiveStart, effectiveEnd) = when {
                    custom != null -> custom
                    lastMeasuredIso != null -> {
                        val end = lastMeasuredIso
                        val start = DateUtils.addDays(end, -(_selectedPreset.value.days - 1))
                        start to end
                    }
                    else -> {
                        DateUtils.addDays(today, -(_selectedPreset.value.days - 1)) to today
                    }
                }

                _activeRangeStart.value = effectiveStart
                _activeRangeEnd.value = effectiveEnd
                if (custom == null) _loadedPresetEnd.value = effectiveEnd

                val data = rawData.filter { it.date in effectiveStart..effectiveEnd }

                val stats   = computeStats(data)
                val sorted  = sortIndicators(stats)
                _pollenState.value = PollenUiState.Success(data, stats, sorted, station, lastMeasuredIso, latestKnown = latest.known)

                if (showSymptoms.value)    loadSymptomMarks()
                if (_showMedications.value) loadMedicationPeriods()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "fetchPollenData failed", e)
                _pollenState.value = PollenUiState.Error(e.remoteErrorKind(), sourceServerFailure = e.isSourceServerFailure())
            }
        }
    }

    private class CityLatest(val day: String?, val known: Boolean)

    private suspend fun cityLatestMeasuredDay(station: PollenStation, refresh: Boolean): CityLatest {
        val preset = _selectedPreset.value
        return try {
            CityLatest(loadMeasured.latestMeasuredDay(preset, station, refresh), known = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Latest measured day load failed", e)
            loadMeasured.keptLatestMeasuredDay(preset, station)?.let { CityLatest(it, known = true) }
                ?: CityLatest(contextRepo.selectedContext.value.takeIf { it.station == station }?.lastMeasuredDate, known = false)
        }
    }

    private fun loadSymptomMarks() {
        applyFeed(load = false)
        symptomJob?.cancel()
        symptomJob = viewModelScope.launch {
            try {
                val (startIso, endIso) = effectiveDateRange()
                val symptomIds = _monitoredSymptomIds.value
                val targetUid = shownTargetUid

                val monitorsAllSymptoms = symptomIds.isEmpty()
                val showMarkedDays = monitorsAllSymptoms || MARKED_DAY_SYMPTOM_ID in symptomIds
                val localMarkedDates = if (showMarkedDays) {
                    dayMarks.getMarkedDatesInRange(startIso, endIso, targetUid).toSet()
                } else emptySet()

                val externalMarkedDates = if (showMarkedDays) {
                    _externalSymptomMarks.value
                        .filter { it.marked && it.date in startIso..endIso }
                        .map { it.date }
                        .toSet()
                } else emptySet()

                val diarySymptoms = diaryEntries.getDiarySymptomsInRange(startIso, endIso, targetUid)
                val entries = diaryEntries.getEntriesInRange(startIso, endIso, targetUid)
                val entryIdToDate = entries.associate { it.id to it.date }
                val localSymptoms = diarySymptoms.mapNotNull { ds -> entryIdToDate[ds.diaryEntryId]?.let { it to ds } }
                val syncedDetails = _externalDiaryDetails.value.filter { it.entry.date in startIso..endIso }

                val specificIds = symptomIds.filter { it > 0 }.toSet()
                val symptomsMap = pollenSymptomLabels(localSymptoms, syncedDetails, symptomCatalog.getAllSymptomsOnce()) { id ->
                    monitorsAllSymptoms || id in specificIds
                }

                ensureActive()
                _symptomMarkedDates.value = localMarkedDates + externalMarkedDates
                _symptomsByDate.value = symptomsMap

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Symptom marks for the pollen chart failed to load", e)
                _symptomMarkedDates.value = emptySet()
                _symptomsByDate.value = emptyMap()
            }
        }
    }

    private fun loadMedicationPeriods() {
        applyFeed(load = false)
        medicationJob?.cancel()
        medicationJob = viewModelScope.launch {
            try {
                val (startIso, endIso) = effectiveDateRange()
                val targetUid = shownTargetUid
                val localEntries = medications.getMedicationEntriesInRange(startIso, endIso, targetUid)
                val localRecords = medications.getAllMedicationsOnce(targetUid)

                val externalEntries = _externalMedicationEntries.value.filter { entry ->
                    entry.startDate <= endIso && (entry.endDate == null || entry.endDate >= startIso)
                }
                val merged = mergeMedicationLayers(
                    MedicationLayer(localEntries, localRecords),
                    MedicationLayer(externalEntries, _externalMedicationRecords.value)
                )
                val allEntries = merged.entries
                val allRecords = merged.records.associateBy { it.id }

                val today = loadMeasured.currentDay()
                val periods = allEntries.mapNotNull { entry ->
                    val record = allRecords[entry.medicationId] ?: return@mapNotNull null
                    MedicationPeriodDisplay(
                        medicationName       = record.name,
                        isCustom             = record.isCustom,
                        category             = record.category,
                        startDate            = entry.startDate,
                        endDate              = entry.endDate,
                        status               = entry.statusOn(today),
                        reminderType         = entry.reminderType,
                        reminderIntervalDays = entry.reminderIntervalDays,
                        reminderWeekdays     = entry.reminderWeekdays
                    )
                }
                ensureActive()
                _medicationPeriods.value = periods
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Medication periods for the pollen chart failed to load", e)
                _medicationPeriods.value = emptyList()
            }
        }
    }

    private fun effectiveDateRange(): Pair<String, String> {
        return _activeRangeStart.value to _activeRangeEnd.value
    }


    private fun computeStats(measurements: List<PollenMeasurement>): Map<Int, PollenStats> {
        return measurements
            .groupBy { it.indicator }
            .mapValues { (indicatorId, readings) ->

                val dataPoints = readings
                    .sortedBy { it.measured }
                    .map { m ->
                        PollenDataPoint(
                            date = m.date,
                            value = m.concentration ?: 0f,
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
                    floatValues.size < MIN_READINGS_FOR_TREND -> PollenTrend.STABLE
                    secondAvg > firstAvg * TREND_UP_FACTOR -> PollenTrend.UP
                    secondAvg < firstAvg * TREND_DOWN_FACTOR -> PollenTrend.DOWN
                    else                         -> PollenTrend.STABLE
                }

                PollenStats(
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

    private fun sortIndicators(stats: Map<Int, PollenStats>): List<Int> =
        stats.keys.sortedByDescending { stats[it]?.maxValue ?: 0f }


    private val stateSources: List<StateFlow<*>> = listOf(
        _pollenState, _activeTab, headerExpanded, _selectedPreset, _selectedStation, _useCustomRange, _customStartDate,
        _customEndDate, showSymptoms, _symptomMarkedDates, _symptomsByDate, _showMedications, _medicationPeriods,
        contextRepo.selectedContext, profileStore.profileFlow, linkedChildrenData.linkedChildren, dependentsData.dependents,
        allSymptoms, _loadedPresetEnd
    )

    private fun stateNow() = PollenScreenState(
        pollen = _pollenState.value,
        activeTab = _activeTab.value,
        headerExpanded = headerExpanded.value,
        selectedPreset = _selectedPreset.value,
        selectedStation = _selectedStation.value,
        useCustomRange = _useCustomRange.value,
        customStartDate = _customStartDate.value,
        customEndDate = _customEndDate.value,
        showSymptoms = showSymptoms.value,
        symptomMarkedDates = _symptomMarkedDates.value,
        symptomsByDate = _symptomsByDate.value,
        showMedications = _showMedications.value,
        medicationPeriods = _medicationPeriods.value,
        selectedContext = contextRepo.selectedContext.value,
        profile = profileStore.profileFlow.value,
        linkedChildren = linkedChildrenData.linkedChildren.value,
        dependents = dependentsData.dependents.value,
        allSymptoms = allSymptoms.value,
        shownPeriod = shownPeriodNow()
    )

    private fun shownPeriodNow(): ShownPeriod {
        val today = loadMeasured.currentDay()
        return ShownPeriod(pollenShownRange(contextRepo.selectedContext.value, today, _loadedPresetEnd.value), today)
    }

    private val _uiState = MutableStateFlow(stateNow())

    val uiState: StateFlow<PollenScreenState> = _uiState.asStateFlow()

    fun refreshUiState(): StateFlow<PollenScreenState> {
        applyFeed()
        _uiState.value = stateNow()
        return uiState
    }

    init {
        viewModelScope.launch {
            SharingStarted.WhileSubscribed(5_000).command(_uiState.subscriptionCount)
                .distinctUntilChanged()
                .collectLatest { command ->
                    if (command != SharingCommand.START) return@collectLatest
                    combine(stateSources + feed.sources) { }.collect {
                        applyFeed()
                        _uiState.value = stateNow()
                    }
                }
        }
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
            _pollenState.collect { state ->
                if (state is PollenUiState.Success && state.latestKnown) updateMeasuredDate.setLastMeasuredDate(state.lastMeasuredDate, state.station)
            }
        }
    }
}
