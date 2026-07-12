package ee.nano.ui.forecast

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.enum.OieTrend
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.model.OieForecastSpecies
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.OieStats
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.util.DateUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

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
        val sortedSpeciesKeys: List<String> = emptyList(),
        val selectedSpeciesDetail: OieForecastSpecies? = null
    ) : OieForecastUiState

    data class Unavailable(
        val selectedLocation: OieForecastLocation,
        val locations: List<OieForecastLocation> = OieForecastLocation.entries,
        val reasonKey: String = "forecast.unavailable.no_data"
    ) : OieForecastUiState

    data class Error(
        val selectedLocation: OieForecastLocation,
        val locations: List<OieForecastLocation> = OieForecastLocation.entries,
        val messageKey: String = "forecast.error.generic"
    ) : OieForecastUiState
}

class OieForecastViewModel(
    private val repository: IOieForecastRepository,
    profileRepository: IUserProfileRepository
) : ViewModel() {
    private val locations = OieForecastLocation.entries
    private var selectedLocation = OieForecastLocation.fromStation(profileRepository.getSelectedStation())
    private var selectedDayDate: String? = null
    private var lastMeasuredDate: String? = null

    private var startDate: String? = null
    private var endDate: String? = null

    private val _uiState = MutableStateFlow<OieForecastUiState>(
        OieForecastUiState.Loading(selectedLocation, locations)
    )
    val uiState: StateFlow<OieForecastUiState> = _uiState.asStateFlow()

    private val _activeTab = MutableStateFlow(ActiveTab.CURRENT)
    val activeTab: StateFlow<ActiveTab> = _activeTab.asStateFlow()

    fun setTab(tab: ActiveTab) {
        _activeTab.value = tab
    }

    fun setLastMeasuredDate(date: String?) {
        if (lastMeasuredDate == date) return
        lastMeasuredDate = date
        val current = uiState.value
        if (current is OieForecastUiState.Content) {
            val trendMeasurements = computeTrendMeasurements(
                current.stats,
                current.selectedLocation.mappedStationId,
                current.snapshot.modelRunAt
            )
            _uiState.value = current.copy(
                latestMeasurements = trendMeasurements,
                sortedSpeciesKeys = sortSpeciesKeys(current.stats, trendMeasurements)
            )
        }
    }

    fun retryForecastRead() {
        viewModelScope.launch {
            loadLatestForecast(selectedLocation.locationId)
        }
    }

    fun setDateRange(start: String, end: String) {
        if (start == startDate && end == endDate) return
        startDate = start
        endDate = end
        val current = uiState.value
        if (current is OieForecastUiState.Content) {
            _uiState.value = current.snapshot.toUiState(selectedLocation)
        }
    }

    fun selectLocation(location: OieForecastLocation) {
        if ((location == selectedLocation) && (uiState.value !is OieForecastUiState.Error)) return
        selectedLocation = location
        viewModelScope.launch {
            loadLatestForecast(location.locationId)
        }
    }

    fun selectDay(date: String) {
        val content = uiState.value as? OieForecastUiState.Content ?: return
        val day = content.selectableDays.firstOrNull { it.date == date } ?: return
        selectedDayDate = day.date
        val trendMeasurements = computeTrendMeasurements(
            content.stats,
            content.selectedLocation.mappedStationId,
            content.snapshot.modelRunAt
        )
        _uiState.value = content.copy(
            selectedDay = day,
            partialSpeciesKeys = partialSpeciesKeys(day, content.snapshot),
            latestMeasurements = trendMeasurements,
            sortedSpeciesKeys = sortSpeciesKeys(content.stats, trendMeasurements),
            selectedSpeciesDetail = null
        )
    }

    fun openSpeciesDetail(speciesKey: String) {
        val content = uiState.value as? OieForecastUiState.Content ?: return
        val species = content.selectedDay.species
            .firstOrNull { it.speciesKey == speciesKey && it.visibility != "hidden" }
            ?: return
        _uiState.value = content.copy(selectedSpeciesDetail = species)
    }

    fun closeSpeciesDetail() {
        val content = uiState.value as? OieForecastUiState.Content ?: return
        _uiState.value = content.copy(selectedSpeciesDetail = null)
    }

    suspend fun loadLatestForecast(
        locationId: String = selectedLocation.locationId
    ) {
        selectedLocation = OieForecastLocation.fromLocationId(locationId) ?: selectedLocation
        _uiState.value = OieForecastUiState.Loading(selectedLocation, locations)
        try {
            val snapshot = repository.getLatestForecast(selectedLocation.locationId)
            _uiState.value = snapshot.toUiState(selectedLocation)
        } catch (e: Exception) {
            logForecastLoadFailure(selectedLocation.locationId, e)
            _uiState.value = OieForecastUiState.Error(selectedLocation, locations)
        }
    }

    private fun OieForecastSnapshot?.toUiState(location: OieForecastLocation): OieForecastUiState {
        val snapshot = this ?: return OieForecastUiState.Unavailable(location, locations)
        val today = DateUtils.today()
        val minSelectableDate = DateUtils.daysAgo(PAST_FORECAST_DAYS)

        val selectableDays = snapshot.days
            .asSequence()
            .filter { it.date >= minSelectableDate }
            .sortedBy { it.date }
            .filter { day ->
                day.species.any { it.visibility != "hidden" && it.isAvailable }
            }
            .take(MAX_FORECAST_DAYS)
            .toList()

        if (selectableDays.isEmpty() && snapshot.days.isNotEmpty()) {
            val hasFutureDays = snapshot.days.any { it.date >= minSelectableDate }
            val reason = if (!hasFutureDays) "forecast.unavailable.stale_expired" else "forecast.unavailable.no_day"
            return OieForecastUiState.Unavailable(location, locations, reason)
        } else if (selectableDays.isEmpty()) {
            return OieForecastUiState.Unavailable(location, locations, "forecast.unavailable.no_data")
        }
        
        val selectedDay = selectableDays.firstOrNull { it.date == selectedDayDate }
            ?: selectableDays.firstOrNull { it.date == today }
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

    private fun computeForecastStats(days: List<OieForecastDay>): Map<String, OieStats> {
        return EXPECTED_VISIBLE_SPECIES_ORDER.associateWith { key ->
            val dataPoints = days.mapNotNull { d ->
                val s = d.species.find { it.speciesKey == key }
                if (s?.value != null) Pair(d.date, s.value.toFloat()) else null
            }.sortedBy { it.first }

            val values = dataPoints.map { it.second }
            val maxVal = values.maxOrNull() ?: 0f
            val avgVal = if (values.isEmpty()) 0f else values.average().toFloat()
            val peakPoint = dataPoints.maxByOrNull { it.second }

            val trend = when {
                dataPoints.size < 2 -> OieTrend.STABLE
                dataPoints.last().second > dataPoints.first().second + 0.1f -> OieTrend.UP
                dataPoints.last().second < dataPoints.first().second - 0.1f -> OieTrend.DOWN
                else -> OieTrend.STABLE
            }

            OieStats(
                indicatorId = speciesKeyToIndicatorId(key),
                maxValue = maxVal,
                avgValue = avgVal,
                peakDate = peakPoint?.first ?: "",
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
        val basisTimestamp = (lastMeasuredDate ?: modelRunAt?.let(DateUtils::parseIsoUtcInstant)?.let {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(it)
        }) ?: "${DateUtils.today()} 00:00:00"

        return EXPECTED_VISIBLE_SPECIES_ORDER.associateWith { key ->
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
        "HAZEL"      -> 59
        "BIRCH"      -> 48
        "GRASS"      -> 49
        "MUGWORT"    -> 57
        "GOOSEFOOT"  -> 62
        "ALTERNARIA" -> 44
        "JUNIPER"    -> 47
        else         -> 0
    }

    private fun partialSpeciesKeys(
        day: OieForecastDay,
        snapshot: OieForecastSnapshot
    ): List<String> {
        val presentExpected = day.species
            .filter { it.speciesKey in EXPECTED_VISIBLE_SPECIES && it.visibility != "hidden" }
        val presentUnavailable = presentExpected
            .filter { !it.isAvailable || it.disposition == "unknown" || it.disposition == "unavailable" }
            .map { it.speciesKey }
        val absentExpected = EXPECTED_VISIBLE_SPECIES - presentExpected.map { it.speciesKey }.toSet()

        return (snapshot.missingSpecies.filter { it in EXPECTED_VISIBLE_SPECIES } + presentUnavailable + absentExpected)
            .distinct()
            .sortedBy { EXPECTED_VISIBLE_SPECIES_ORDER.indexOf(it).takeIf { index -> index >= 0 } ?: Int.MAX_VALUE }
    }

    companion object {
        private const val PAST_FORECAST_DAYS = 3
        private const val MAX_FORECAST_DAYS = 15
        private val EXPECTED_VISIBLE_SPECIES_ORDER = listOf("ALDER", "HAZEL", "BIRCH", "GRASS", "MUGWORT")
        private val EXPECTED_VISIBLE_SPECIES = EXPECTED_VISIBLE_SPECIES_ORDER.toSet()
    }
}

private fun logForecastLoadFailure(locationId: String, error: Exception) {
    try {
        android.util.Log.e("OieForecast", "Load failed for $locationId", error)
    } catch (_: RuntimeException) {
    }
}
