package ee.nano.ui.forecast

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.ForecastDisposition
import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.OieTrend
import ee.nano.domain.model.OieDataPoint
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.OieStats
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.SyncedSymptomCatalogue
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.usecase.ForecastMarkOverlays
import ee.nano.domain.usecase.LoadForecastMarkOverlaysUseCase
import ee.nano.util.DateUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingCommand
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ee.nano.util.AppLog
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.domain.model.remoteErrorKind

sealed interface OieForecastUiState {
    data class Loading(
        val selectedLocation: OieForecastLocation,
        val locations: List<OieForecastLocation> = OieForecastLocation.entries,
    ) : OieForecastUiState

    data class Content(
        val selectedLocation: OieForecastLocation,
        val locations: List<OieForecastLocation>,
        val snapshot: OieForecastSnapshot,
        val selectableDays: List<OieForecastDay>,
        val selectedDay: OieForecastDay,
        val partialSpeciesKeys: List<String>,
        val stats: Map<String, OieStats> = emptyMap(),
        val latestMeasurements: Map<String, OieMeasurement> = emptyMap(),
        val sortedSpeciesKeys: List<String> = emptyList()
    ) : OieForecastUiState

    data class Unavailable(
        val selectedLocation: OieForecastLocation,
        val locations: List<OieForecastLocation> = OieForecastLocation.entries,
        val reasonKey: String = "forecast.unavailable.no_data"
    ) : OieForecastUiState

    data class Error(
        val selectedLocation: OieForecastLocation,
        val locations: List<OieForecastLocation> = OieForecastLocation.entries,
        val kind: RemoteErrorKind = RemoteErrorKind.SERVER
    ) : OieForecastUiState {
        val messageKey: String
            get() = when (kind) {
                RemoteErrorKind.OFFLINE -> "forecast.error.offline"
                RemoteErrorKind.SERVER -> "forecast.error.server"
            }

        val showsConnectionHint: Boolean
            get() = kind == RemoteErrorKind.OFFLINE
    }
}

class OieForecastViewModel(
    private val repository: IOieForecastRepository,
    private val profileRepository: IUserProfileRepository,
    private val contextRepo: ISelectedContextRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    private val loadOverlays: LoadForecastMarkOverlaysUseCase,
    private val savedState: SavedStateHandle
) : ViewModel() {
    private val locations = OieForecastLocation.entries
    private var selectedLocation = OieForecastLocation.fromStation(profileRepository.getSelectedStation())
    private var selectedDayDate: String? = null

    private val lastMeasuredDateByStation = mutableMapOf<Int, String>()
    private val lastMeasuredDate: String?
        get() = lastMeasuredDateByStation[selectedLocation.mappedStationId]

    private val _forecastState = MutableStateFlow<OieForecastUiState>(
        OieForecastUiState.Loading(selectedLocation, locations)
    )

    val forecastState: StateFlow<OieForecastUiState> = _forecastState.asStateFlow()

    private var loadJob: Job? = null

    private val _activeTab = MutableStateFlow(ActiveTab.fromSavedName(savedState.get<Any?>(KEY_ACTIVE_TAB) as? String))
    val activeTab: StateFlow<ActiveTab> = _activeTab.asStateFlow()

    fun setTab(tab: ActiveTab) {
        _activeTab.value = tab
        savedState[KEY_ACTIVE_TAB] = tab.name
    }

    fun setLastMeasuredDate(
        date: String?,
        station: OieStation = OieStation.fromIdOrDefault(selectedLocation.mappedStationId)
    ) {
        if (lastMeasuredDateByStation[station.id] == date) return
        if (date == null) lastMeasuredDateByStation.remove(station.id) else lastMeasuredDateByStation[station.id] = date
        if (station.id != selectedLocation.mappedStationId) return
        selectedDayDate = null
        val before = _forecastState.getAndUpdate { current ->
            if (current is OieForecastUiState.Content) current.snapshot.toUiState(current.selectedLocation) else current
        }
        if (before is OieForecastUiState.Unavailable || before is OieForecastUiState.Error) {
            launchLoad(selectedLocation.locationId)
        }
    }

    fun retryForecastRead() {
        repository.invalidate(selectedLocation.locationId)
        overlayEntries.update { it + 1 }
        launchLoad(selectedLocation.locationId)
    }

    fun onScreenShown() {
        overlayEntries.update { it + 1 }
        launchLoad(selectedLocation.locationId)
    }

    private fun followCity(location: OieForecastLocation) {
        if (_uiState.subscriptionCount.value > 0) {
            selectLocation(location)
        } else if (location != selectedLocation) {
            loadJob?.cancel()
            updateSelectedLocation(location)
            _forecastState.value = OieForecastUiState.Loading(location, locations)
        }
    }

    fun selectLocation(location: OieForecastLocation) {
        if ((location == selectedLocation) && (_forecastState.value !is OieForecastUiState.Error)) return
        updateSelectedLocation(location)
        launchLoad(location.locationId)
    }

    fun selectDay(date: String) {
        val content = _forecastState.value as? OieForecastUiState.Content ?: return
        val day = content.selectableDays.firstOrNull { it.date == date } ?: return
        selectedDayDate = day.date
        _forecastState.update { state ->
            val shown = state as? OieForecastUiState.Content ?: return@update state
            val shownDay = shown.selectableDays.firstOrNull { it.date == date } ?: return@update state
            val trendMeasurements = computeTrendMeasurements(
                shown.stats,
                shown.selectedLocation.mappedStationId,
                shown.snapshot.modelRunAt
            )
            shown.copy(
                selectedDay = shownDay,
                partialSpeciesKeys = partialSpeciesKeys(shownDay, shown.snapshot),
                latestMeasurements = trendMeasurements,
                sortedSpeciesKeys = sortSpeciesKeys(shown.stats, trendMeasurements)
            )
        }
    }

    private fun launchLoad(locationId: String) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch { loadLatestForecast(locationId) }
    }

    private suspend fun loadLatestForecast(locationId: String) {
        updateSelectedLocation(OieForecastLocation.fromLocationId(locationId) ?: selectedLocation)
        _forecastState.value = OieForecastUiState.Loading(selectedLocation, locations)
        try {
            val snapshot = repository.getLatestForecast(selectedLocation.locationId)
            _forecastState.value = snapshot.toUiState(selectedLocation)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logForecastLoadFailure(selectedLocation.locationId, e)
            _forecastState.value = OieForecastUiState.Error(selectedLocation, locations, e.remoteErrorKind())
        }
    }

    private fun updateSelectedLocation(location: OieForecastLocation) {
        if (location == selectedLocation) return
        selectedLocation = location
        selectedDayDate = null
    }

    private fun OieForecastSnapshot?.toUiState(location: OieForecastLocation): OieForecastUiState {
        val snapshot = this ?: return OieForecastUiState.Unavailable(location, locations)
        val today = DateUtils.today()
        val minSelectableDate = firstForecastDateAfterMeasuredData()

        val selectableDays = snapshot.days
            .asSequence()
            .filter { it.date >= minSelectableDate }
            .map { it.withForecastableSpeciesOnly() }
            .sortedBy { it.date }
            .filter { day ->
                day.species.any { it.visibility != "hidden" && it.isAvailable }
            }
            .take(MAX_FORECAST_DAYS)
            .toList()

        if (selectableDays.isEmpty() && snapshot.days.isNotEmpty()) {
            val hasFutureDays = snapshot.days.any { it.date >= minSelectableDate }
            val reason = if (!hasFutureDays) "forecast.unavailable.no_days_to_show" else "forecast.unavailable.no_day"
            return OieForecastUiState.Unavailable(location, locations, reason)
        } else if (selectableDays.isEmpty()) {
            return OieForecastUiState.Unavailable(location, locations, "forecast.unavailable.no_data")
        }
        
        val selectedDay = selectableDays.firstOrNull { it.date == selectedDayDate }
            ?: if (lastMeasuredDate != null) {
                selectableDays.firstOrNull()
            } else {
                selectableDays.firstOrNull { it.date == today }
            }
            ?: selectableDays.firstOrNull()
            ?: return OieForecastUiState.Unavailable(location, locations, "forecast.unavailable.no_day")

        selectedDayDate = selectedDay.date

        val statsMap = computeForecastStats(selectableDays)
        val latestMap = computeTrendMeasurements(statsMap, location.mappedStationId, snapshot.modelRunAt)
        val sortedKeys = sortSpeciesKeys(statsMap, latestMap)

        return OieForecastUiState.Content(
            selectedLocation = location,
            locations = locations,
            snapshot = snapshot,
            selectableDays = selectableDays,
            selectedDay = selectedDay,
            partialSpeciesKeys = partialSpeciesKeys(selectedDay, snapshot),
            stats = statsMap,
            latestMeasurements = latestMap,
            sortedSpeciesKeys = sortedKeys
        )
    }

    private fun firstForecastDateAfterMeasuredData(): String =
        lastMeasuredDate?.let(DateUtils::nextDay) ?: DateUtils.daysAgo(PAST_FORECAST_DAYS)

    private fun computeForecastStats(days: List<OieForecastDay>): Map<String, OieStats> {
        return EXPECTED_VISIBLE_SPECIES_ORDER.associateWith { key ->
            val dataPoints = days.mapNotNull { d ->
                val s = d.species.find { it.speciesKey == key }
                if (s?.value != null) {
                    OieDataPoint(
                        date = d.date,
                        value = s.value.toFloat(),
                        isForecast = true
                    )
                } else null
            }.sortedBy { it.date }

            val values = dataPoints.map { it.value }
            val maxVal = values.maxOrNull() ?: 0f
            val avgVal = if (values.isEmpty()) 0f else values.average().toFloat()
            val peakPoint = dataPoints.maxByOrNull { it.value }

            val trend = when {
                dataPoints.size < 2 -> OieTrend.STABLE
                dataPoints.last().value > dataPoints.first().value + FORECAST_TREND_TOLERANCE -> OieTrend.UP
                dataPoints.last().value < dataPoints.first().value - FORECAST_TREND_TOLERANCE -> OieTrend.DOWN
                else -> OieTrend.STABLE
            }

            OieStats(
                indicatorId = speciesKeyToIndicatorId(key),
                maxValue = maxVal,
                avgValue = avgVal,
                peakDate = peakPoint?.date ?: "",
                totalReadings = dataPoints.size,
                trend = trend,
                dataPoints = dataPoints
            )
        }
    }

    private fun computeTrendMeasurements(
        stats: Map<String, OieStats>,
        stationId: Int,
        modelRunAt: String?
    ): Map<String, OieMeasurement> {
        val basisTimestamp = lastMeasuredDate ?: modelRunAt?.let(DateUtils::parseIsoUtcInstantToBasis)
            ?: "${DateUtils.today()} 00:00:00"

        return EXPECTED_VISIBLE_SPECIES_ORDER
            .filter { key -> (stats[key]?.totalReadings ?: 0) > 0 }
            .associateWith { key ->
                OieMeasurement(
                    measured = basisTimestamp,
                    value = (stats[key]?.maxValue ?: 0f).toString(),
                    station = stationId,
                    indicator = speciesKeyToIndicatorId(key),
                    isForecast = true
                )
            }
    }

    private fun sortSpeciesKeys(
        stats: Map<String, OieStats>,
        measurements: Map<String, OieMeasurement>
    ): List<String> {
        val fallbackOrder = EXPECTED_VISIBLE_SPECIES_ORDER
            .withIndex()
            .associate { it.value to it.index }

        return (stats.keys + measurements.keys)
            .distinct()
            .filter { it in EXPECTED_VISIBLE_SPECIES }
            .sortedWith(
                compareByDescending<String> { stats[it]?.maxValue ?: 0f }
                    .thenByDescending { stats[it]?.totalReadings ?: 0 }
                    .thenBy { fallbackOrder[it] ?: Int.MAX_VALUE }
            )
    }

    private fun speciesKeyToIndicatorId(key: String): Int = when (key.uppercase()) {
        "ALDER"      -> 51
        "BIRCH"      -> 48
        "GRASS"      -> 49
        "MUGWORT"    -> 57
        else         -> 0
    }

    private fun OieForecastDay.withForecastableSpeciesOnly(): OieForecastDay =
        copy(species = species.filter { it.speciesKey in EXPECTED_VISIBLE_SPECIES })

    private fun partialSpeciesKeys(
        day: OieForecastDay,
        snapshot: OieForecastSnapshot
    ): List<String> {
        val presentExpected = day.species
            .filter { it.speciesKey in EXPECTED_VISIBLE_SPECIES && it.visibility != "hidden" }
        val presentUnavailable = presentExpected
            .filter { !it.isAvailable || it.disposition == ForecastDisposition.UNKNOWN || it.disposition == ForecastDisposition.UNAVAILABLE }
            .map { it.speciesKey }
        val absentExpected = EXPECTED_VISIBLE_SPECIES - presentExpected.map { it.speciesKey }.toSet()

        return (snapshot.missingSpecies.filter { it in EXPECTED_VISIBLE_SPECIES } + presentUnavailable + absentExpected)
            .distinct()
            .sortedBy { EXPECTED_VISIBLE_SPECIES_ORDER.indexOf(it).takeIf { index -> index >= 0 } ?: Int.MAX_VALUE }
    }

    val headerExpanded: StateFlow<Boolean> = savedState.getStateFlow(KEY_HEADER, false)

    fun setHeaderExpanded(expanded: Boolean) {
        savedState[KEY_HEADER] = expanded
    }

    private val allSymptoms: StateFlow<List<SymptomRecord>> = symptomCatalog.getAllSymptoms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private data class OverlayScope(val accountUid: String?, val activePerson: PersonTarget, val monitoredSymptomIds: Set<Long>)

    private data class LoadedOverlays(val scope: OverlayScope?, val overlays: ForecastMarkOverlays)

    private fun scopeNow(): OverlayScope {
        val context = contextRepo.selectedContext.value
        return OverlayScope(profileRepository.profileFlow.value.firebaseUid, context.activePerson, context.monitoredSymptomIds)
    }

    private val overlays = MutableStateFlow(LoadedOverlays(null, ForecastMarkOverlays.NONE))
    private var overlayJob: Job? = null

    private val overlayEntries = MutableStateFlow(0)

    private var overlayKey: OverlayKey? = null

    private data class OverlayKey(
        val entry: Int,
        val firstDate: String?,
        val lastDate: String?,
        val scope: OverlayScope,
        val allSymptoms: List<SymptomRecord>
    )

    private val stateSources: List<StateFlow<*>> = listOf(
        _forecastState, activeTab, headerExpanded, contextRepo.selectedContext, profileRepository.profileFlow,
        linkedChildrenData.linkedChildren, dependentsData.dependents, allSymptoms, profileRepository.showSymptomsFlow, overlays,
        overlayEntries
    )

    private fun stateNow() = ForecastScreenState(
        forecast = _forecastState.value,
        activeTab = activeTab.value,
        headerExpanded = headerExpanded.value,
        selectedContext = contextRepo.selectedContext.value,
        profile = profileRepository.profileFlow.value,
        linkedChildren = linkedChildrenData.linkedChildren.value,
        dependents = dependentsData.dependents.value,
        allSymptoms = allSymptoms.value,
        showSymptoms = profileRepository.showSymptomsFlow.value,
        overlays = overlays.value.takeIf { it.scope == scopeNow() }?.overlays ?: ForecastMarkOverlays.NONE
    )

    private val _uiState = MutableStateFlow(stateNow())

    val uiState: StateFlow<ForecastScreenState> = _uiState.asStateFlow()

    fun refreshUiState(): StateFlow<ForecastScreenState> {
        _uiState.value = stateNow()
        return uiState
    }

    private fun applyScreenEffects(state: ForecastScreenState) {
        if (state.forecast is OieForecastUiState.Loading) return
        val dates = (state.forecast as? OieForecastUiState.Content)?.selectableDays?.map { it.date }.orEmpty()
        val key = OverlayKey(overlayEntries.value, dates.firstOrNull(), dates.lastOrNull(), scopeNow(), state.allSymptoms)
        if (key == overlayKey) return
        overlayKey = key
        loadForecastMarkOverlays(key.firstDate, key.lastDate)
    }

    fun loadForecastMarkOverlays(startDate: String?, endDate: String?) {
        overlayJob?.cancel()
        if (startDate.isNullOrBlank() || endDate.isNullOrBlank()) {
            overlays.value = LoadedOverlays(scopeNow(), ForecastMarkOverlays.NONE)
            return
        }
        val range = DateRange.of(startDate, endDate)
        val start = range.startIso ?: startDate
        val end = range.endIso ?: endDate
        overlayJob = viewModelScope.launch {
            val scope = scopeNow()
            try {
                val catalogue = SyncedSymptomCatalogue(symptomCatalog.getAllSymptoms().first(), SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
                val loaded = loadOverlays(
                    start, end, scope.monitoredSymptomIds, scope.activePerson, catalogue::symptomsOf, symptomRecords = { catalogue.all }
                )
                ensureActive()
                overlays.value = LoadedOverlays(scope, loaded)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w("OieForecast", "Overlay load failed", e)
                overlays.value = LoadedOverlays(scope, ForecastMarkOverlays.NONE)
            }
        }
    }

    init {
        viewModelScope.launch {
            SharingStarted.WhileSubscribed(5_000).command(_uiState.subscriptionCount)
                .distinctUntilChanged()
                .collectLatest { command ->
                    if (command == SharingCommand.START) {
                        combine(stateSources) { stateNow() }.collect { state ->
                            _uiState.value = state
                            applyScreenEffects(state)
                        }
                    }
                }
        }
    }

    init {
        viewModelScope.launch {
            contextRepo.selectedContext.map { it.station to it.lastMeasuredDate }.distinctUntilChanged().collect { (station, date) ->
                setLastMeasuredDate(date, station)
            }
        }
        viewModelScope.launch {
            contextRepo.selectedContext.map { it.station }.distinctUntilChanged().collect { station ->
                followCity(OieForecastLocation.fromStation(station))
            }
        }
    }

    internal companion object {
        const val KEY_ACTIVE_TAB = "forecast.activeTab"

        const val KEY_HEADER = "forecast.headerExpanded"
        private const val PAST_FORECAST_DAYS = 8
        private const val MAX_FORECAST_DAYS = 15

        private const val FORECAST_TREND_TOLERANCE = 0.1f
        private val EXPECTED_VISIBLE_SPECIES_ORDER = listOf("ALDER", "BIRCH", "GRASS", "MUGWORT")
        private val EXPECTED_VISIBLE_SPECIES = EXPECTED_VISIBLE_SPECIES_ORDER.toSet()
    }
}

private fun logForecastLoadFailure(locationId: String, error: Exception) {
    AppLog.e("OieForecast", "Load failed", error) { "location $locationId" }
}
