package ee.nano.ui.forecast

import ee.nano.domain.model.MedicationChoice
import ee.nano.domain.model.PersonCourses
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.medicationChoiceOf
import ee.nano.domain.usecase.ObservePersonCoursesUseCase
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.ForecastDisposition.UNAVAILABLE
import ee.nano.domain.enum.ForecastDisposition.UNKNOWN
import ee.nano.domain.enum.PollenForecastLocation
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.PollenTrend.DOWN
import ee.nano.domain.enum.PollenTrend.STABLE
import ee.nano.domain.enum.PollenTrend.UP
import ee.nano.domain.model.FORECAST_INDICATORS
import ee.nano.domain.model.PollenDataPoint
import ee.nano.domain.model.PollenForecastDay
import ee.nano.domain.model.PollenForecastSnapshot
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.PollenStats
import ee.nano.domain.repository.IPollenForecastRepository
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
import ee.nano.util.IClock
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
import kotlinx.coroutines.flow.WhileSubscribed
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
import kotlin.time.Duration.Companion.seconds

sealed interface PollenForecastUiState {
    data class Loading(
        val selectedLocation: PollenForecastLocation,
        val locations: List<PollenForecastLocation> = PollenForecastLocation.entries,
    ) : PollenForecastUiState

    data class Content(
        val selectedLocation: PollenForecastLocation,
        val locations: List<PollenForecastLocation>,
        val snapshot: PollenForecastSnapshot,
        val selectableDays: List<PollenForecastDay>,
        val partialSpeciesKeys: List<String>,
        val stats: Map<String, PollenStats> = emptyMap(),
        val latestMeasurements: Map<String, PollenMeasurement> = emptyMap(),
        val sortedSpeciesKeys: List<String> = emptyList()
    ) : PollenForecastUiState

    data class Unavailable(
        val selectedLocation: PollenForecastLocation,
        val locations: List<PollenForecastLocation> = PollenForecastLocation.entries,
        val reasonKey: String = "forecast.unavailable.no_data"
    ) : PollenForecastUiState

    data class Error(
        val selectedLocation: PollenForecastLocation,
        val locations: List<PollenForecastLocation> = PollenForecastLocation.entries,
        val kind: RemoteErrorKind = RemoteErrorKind.SERVER
    ) : PollenForecastUiState {
        val messageKey: String
            get() = when (kind) {
                RemoteErrorKind.OFFLINE -> "forecast.error.offline"
                RemoteErrorKind.SERVER -> "forecast.error.server"
            }

        val showsConnectionHint: Boolean
            get() = kind == RemoteErrorKind.OFFLINE
    }
}

class PollenForecastViewModel(
    private val repository: IPollenForecastRepository,
    private val profileRepository: IUserProfileRepository,
    private val contextRepo: ISelectedContextRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    private val loadOverlays: LoadForecastMarkOverlaysUseCase,
    observePersonCourses: ObservePersonCoursesUseCase,
    private val savedState: SavedStateHandle,
    private val clock: IClock
) : ViewModel() {
    private val locations = PollenForecastLocation.entries
    private var selectedLocation = PollenForecastLocation.fromStation(profileRepository.getSelectedStation())

    private val lastMeasuredDateByStation = mutableMapOf<Int, String>()
    private val lastMeasuredDate: String?
        get() = lastMeasuredDateByStation[selectedLocation.mappedStationId]

    private val _forecastState = MutableStateFlow<PollenForecastUiState>(
        PollenForecastUiState.Loading(selectedLocation, locations)
    )

    val forecastState: StateFlow<PollenForecastUiState> = _forecastState.asStateFlow()

    private var loadJob: Job? = null

    private val _activeTab = MutableStateFlow(ActiveTab.fromSavedName(savedState.get<Any?>(KEY_ACTIVE_TAB) as? String))
    val activeTab: StateFlow<ActiveTab> = _activeTab.asStateFlow()

    fun setTab(tab: ActiveTab) {
        _activeTab.value = tab
        savedState[KEY_ACTIVE_TAB] = tab.name
    }

    fun setLastMeasuredDate(
        date: String?,
        station: PollenStation = PollenStation.fromIdOrDefault(selectedLocation.mappedStationId)
    ) {
        if (lastMeasuredDateByStation[station.id] == date) return
        if (date == null) lastMeasuredDateByStation.remove(station.id) else lastMeasuredDateByStation[station.id] = date
        if (station.id != selectedLocation.mappedStationId) return
        val before = _forecastState.getAndUpdate { current ->
            if (current is PollenForecastUiState.Content) current.snapshot.toUiState(current.selectedLocation) else current
        }
        if (before is PollenForecastUiState.Unavailable || before is PollenForecastUiState.Error) {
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

    private fun followCity(location: PollenForecastLocation) {
        if (_uiState.subscriptionCount.value > 0) {
            selectLocation(location)
        } else if (location != selectedLocation) {
            loadJob?.cancel()
            updateSelectedLocation(location)
            _forecastState.value = PollenForecastUiState.Loading(location, locations)
        }
    }

    fun selectLocation(location: PollenForecastLocation) {
        if ((location == selectedLocation) && (_forecastState.value !is PollenForecastUiState.Error)) return
        updateSelectedLocation(location)
        launchLoad(location.locationId)
    }

    private fun launchLoad(locationId: String) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch { loadLatestForecast(locationId) }
    }

    private suspend fun loadLatestForecast(locationId: String) {
        updateSelectedLocation(PollenForecastLocation.fromLocationId(locationId) ?: selectedLocation)
        _forecastState.value = PollenForecastUiState.Loading(selectedLocation, locations)
        try {
            val snapshot = repository.getLatestForecast(selectedLocation.locationId)
            _forecastState.value = snapshot.toUiState(selectedLocation)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logForecastLoadFailure(selectedLocation.locationId, e)
            _forecastState.value = PollenForecastUiState.Error(selectedLocation, locations, e.remoteErrorKind())
        }
    }

    private fun updateSelectedLocation(location: PollenForecastLocation) {
        if (location == selectedLocation) return
        selectedLocation = location
    }

    private fun PollenForecastSnapshot?.toUiState(location: PollenForecastLocation): PollenForecastUiState {
        val snapshot = this ?: return PollenForecastUiState.Unavailable(location, locations)
        val today = DateUtils.today(clock)
        val minSelectableDate = firstForecastDateAfterMeasuredData(today)

        val selectableDays = snapshot.days
            .asSequence()
            .filter { it.date >= minSelectableDate }
            .map { it.withForecastableSpeciesOnly() }
            .sortedBy { it.date }
            .filter { day ->
                day.species.any { it.visibility != "hidden" && it.isAvailable }
            }
            .toList()
            .forecastWindow(today)

        if (selectableDays.isEmpty() && snapshot.days.isNotEmpty()) {
            val hasFutureDays = snapshot.days.any { it.date >= minSelectableDate }
            val reason = if (!hasFutureDays) "forecast.unavailable.no_days_to_show" else "forecast.unavailable.no_species"
            return PollenForecastUiState.Unavailable(location, locations, reason)
        } else if (selectableDays.isEmpty()) {
            return PollenForecastUiState.Unavailable(location, locations, "forecast.unavailable.no_data")
        }

        val firstShownDay = firstShownDay(selectableDays, today)

        val statsMap = computeForecastStats(selectableDays)
        val latestMap = computeTrendMeasurements(statsMap, location.mappedStationId, snapshot.modelRunAt, today)
        val sortedKeys = sortSpeciesKeys(statsMap, latestMap)

        return PollenForecastUiState.Content(
            selectedLocation = location,
            locations = locations,
            snapshot = snapshot,
            selectableDays = selectableDays,
            partialSpeciesKeys = partialSpeciesKeys(firstShownDay, snapshot),
            stats = statsMap,
            latestMeasurements = latestMap,
            sortedSpeciesKeys = sortedKeys
        )
    }

    private fun List<PollenForecastDay>.forecastWindow(today: String): List<PollenForecastDay> {
        val (past, fromToday) = partition { it.date < today }
        val kept = fromToday.take(MAX_FORECAST_DAYS)
        return past.takeLast(MAX_FORECAST_DAYS - kept.size) + kept
    }

    private fun firstShownDay(selectableDays: List<PollenForecastDay>, today: String): PollenForecastDay =
        (if (lastMeasuredDate != null) null else selectableDays.firstOrNull { it.date == today }) ?: selectableDays.first()

    private fun firstForecastDateAfterMeasuredData(today: String): String =
        lastMeasuredDate?.let(DateUtils::nextDay) ?: DateUtils.addDays(today, -PAST_FORECAST_DAYS)

    private fun computeForecastStats(days: List<PollenForecastDay>): Map<String, PollenStats> {
        return EXPECTED_VISIBLE_SPECIES_ORDER.associateWith { key ->
            val dataPoints = days.mapNotNull { d ->
                val s = d.species.find { it.speciesKey == key }
                if (s?.value != null) {
                    PollenDataPoint(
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
                dataPoints.size < 2 -> STABLE
                dataPoints.last().value > dataPoints.first().value + FORECAST_TREND_TOLERANCE -> UP
                dataPoints.last().value < dataPoints.first().value - FORECAST_TREND_TOLERANCE -> DOWN
                else -> STABLE
            }

            PollenStats(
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
        stats: Map<String, PollenStats>,
        stationId: Int,
        modelRunAt: String?,
        today: String
    ): Map<String, PollenMeasurement> {
        val basisTimestamp = lastMeasuredDate ?: modelRunAt?.let(DateUtils::parseIsoUtcInstantToBasis)
            ?: "$today 00:00:00"

        return EXPECTED_VISIBLE_SPECIES_ORDER
            .filter { key -> (stats[key]?.totalReadings ?: 0) > 0 }
            .associateWith { key ->
                PollenMeasurement(
                    measured = basisTimestamp,
                    value = (stats[key]?.maxValue ?: 0f).toString(),
                    station = stationId,
                    indicator = speciesKeyToIndicatorId(key),
                    isForecast = true
                )
            }
    }

    private fun sortSpeciesKeys(
        stats: Map<String, PollenStats>,
        measurements: Map<String, PollenMeasurement>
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

    private fun PollenForecastDay.withForecastableSpeciesOnly(): PollenForecastDay =
        copy(species = species.filter { it.speciesKey in EXPECTED_VISIBLE_SPECIES })

    private fun partialSpeciesKeys(
        day: PollenForecastDay,
        snapshot: PollenForecastSnapshot
    ): List<String> {
        val presentExpected = day.species
            .filter { it.speciesKey in EXPECTED_VISIBLE_SPECIES && it.visibility != "hidden" }
        val presentUnavailable = presentExpected
            .filter { !it.isAvailable || it.disposition == UNKNOWN || it.disposition == UNAVAILABLE }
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
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), emptyList())

    private val personCourses: StateFlow<PersonCourses?> = observePersonCourses()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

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
        val allSymptoms: List<SymptomRecord>,
        val courses: PersonCourses?
    )

    private val stateSources: List<StateFlow<*>> = listOf(
        _forecastState, activeTab, headerExpanded, contextRepo.selectedContext, profileRepository.profileFlow,
        linkedChildrenData.linkedChildren, dependentsData.dependents, allSymptoms, profileRepository.showSymptomsFlow, overlays,
        overlayEntries, personCourses
    )

    private fun stateNow(): ForecastScreenState {
        val context = contextRepo.selectedContext.value
        return stateOf(context, medicationChoiceOf(personCourses.value, context))
    }

    private fun shownOverlays(medicationChoice: MedicationChoice): ForecastMarkOverlays {
        val loaded = overlays.value.takeIf { it.scope == scopeNow() }?.overlays ?: ForecastMarkOverlays.NONE
        return loaded.copy(medicationPeriods = medicationChoice.shown(loaded.medicationPeriods))
    }

    private fun stateOf(context: SelectedAppContext, medicationChoice: MedicationChoice) = ForecastScreenState(
        forecast = _forecastState.value,
        activeTab = activeTab.value,
        headerExpanded = headerExpanded.value,
        selectedContext = context,
        profile = profileRepository.profileFlow.value,
        linkedChildren = linkedChildrenData.linkedChildren.value,
        dependents = dependentsData.dependents.value,
        allSymptoms = allSymptoms.value,
        showSymptoms = profileRepository.showSymptomsFlow.value,
        overlays = shownOverlays(medicationChoice),
        medicationChoice = medicationChoice
    )

    private val _uiState = MutableStateFlow(stateNow())

    val uiState: StateFlow<ForecastScreenState> = _uiState.asStateFlow()

    fun refreshUiState(): StateFlow<ForecastScreenState> {
        _uiState.value = stateNow()
        return uiState
    }

    private fun applyScreenEffects(state: ForecastScreenState) {
        if (state.forecast is PollenForecastUiState.Loading) return
        val dates = (state.forecast as? PollenForecastUiState.Content)?.selectableDays?.map { it.date }.orEmpty()
        val key = OverlayKey(overlayEntries.value, dates.firstOrNull(), dates.lastOrNull(), scopeNow(), state.allSymptoms, personCourses.value)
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
                val loaded = loadOverlays(start, end, scope.monitoredSymptomIds, scope.activePerson, catalogue::symptomsOf, symptomRecords = { catalogue.all })
                ensureActive()
                overlays.value = LoadedOverlays(scope, loaded)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w("PollenForecast", "Overlay load failed", e)
                overlays.value = LoadedOverlays(scope, ForecastMarkOverlays.NONE)
            }
        }
    }

    init {
        viewModelScope.launch {
            SharingStarted.WhileSubscribed(5.seconds).command(_uiState.subscriptionCount)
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
                followCity(PollenForecastLocation.fromStation(station))
            }
        }
    }

    internal companion object {
        const val KEY_ACTIVE_TAB = "forecast.activeTab"

        const val KEY_HEADER = "forecast.headerExpanded"
        private const val PAST_FORECAST_DAYS = 8
        private const val MAX_FORECAST_DAYS = 15

        private const val FORECAST_TREND_TOLERANCE = 0.1f
        private val EXPECTED_VISIBLE_SPECIES_ORDER = FORECAST_INDICATORS.map { it.name }
        private val EXPECTED_VISIBLE_SPECIES = EXPECTED_VISIBLE_SPECIES_ORDER.toSet()
    }
}

private fun logForecastLoadFailure(locationId: String, error: Exception) {
    AppLog.e("PollenForecast", "Load failed", error) { "location $locationId" }
}
