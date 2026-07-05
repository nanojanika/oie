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
import java.util.Date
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
    profileRepository: IUserProfileRepository,
    private val nowIsoUtc: () -> String = ::currentIsoUtc
) : ViewModel() {
    private val locations = OieForecastLocation.entries
    private var selectedLocation = OieForecastLocation.fromStation(profileRepository.getSelectedStation())
    private var selectedDayDate: String? = null
    private var lastMeasuredDate: String? = null
    private var lastMeasuredDateFull: String? = null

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

    fun retryForecastRead() {
        viewModelScope.launch {
            loadLatestForecast(selectedLocation.locationId)
        }
    }

    fun setLastMeasuredDate(date: String?) {
        if (date == lastMeasuredDateFull || date == lastMeasuredDate) return
        lastMeasuredDateFull = date
        lastMeasuredDate = date?.let { it.takeIf { s -> s.length >= 10 }?.substring(0, 10) }
        val current = uiState.value
        if (current is OieForecastUiState.Content) {
            _uiState.value = current.snapshot.toUiState(selectedLocation)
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
        _uiState.value = content.copy(
            selectedDay = day,
            partialSpeciesKeys = partialSpeciesKeys(day, content.snapshot),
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
        val now = nowIsoUtc()
        if (snapshot.hardExpiresAt != null && snapshot.hardExpiresAt <= now) {
            return OieForecastUiState.Unavailable(location, locations, "forecast.unavailable.stale_expired")
        }

        val selectableDays = snapshot.days
            .asSequence()
            .sortedBy { it.date }
            .filter { it.isSelectable(snapshot, now) }
            .filter { day ->
                val lastMeasured = lastMeasuredDate
                if (lastMeasured != null) {
                    day.date > lastMeasured
                } else true
            }
            .filter { day ->
                val start = startDate
                val end = endDate
                if (start != null && end != null) {
                    day.date in start..end
                } else true
            }
            .take(MAX_FORECAST_DAYS)
            .toList()
        if (selectableDays.isEmpty() && snapshot.isStale && snapshot.days.isNotEmpty()) {
            return OieForecastUiState.Unavailable(location, locations, "forecast.unavailable.stale_expired")
        }
        val selectedDay = selectableDays.firstOrNull { it.date == selectedDayDate }
            ?: selectableDays.firstOrNull()
            ?: return OieForecastUiState.Unavailable(location, locations, "forecast.unavailable.no_day")

        selectedDayDate = selectedDay.date

        val statsMap = computeForecastStats(selectableDays)
        val latestMap = computeLatestMeasurements(selectableDays, location.mappedStationId, snapshot.modelRunAt)
        val sortedKeys = (statsMap.keys + latestMap.keys).distinct()
            .sortedBy { EXPECTED_VISIBLE_SPECIES_ORDER.indexOf(it).takeIf { i -> i >= 0 } ?: Int.MAX_VALUE }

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
        val speciesKeys = days.flatMap { d -> d.species.map { it.speciesKey } }.distinct()
        return speciesKeys.associateWith { key ->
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

    private fun computeLatestMeasurements(
        days: List<OieForecastDay>,
        stationId: Int,
        modelRunAt: String?
    ): Map<String, OieMeasurement> {
        val firstDay = days.firstOrNull() ?: return emptyMap()

        val measuredTimestamp = lastMeasuredDateFull?.let { raw ->
            if (raw.contains("T")) {
                DateUtils.parseIsoUtcInstant(raw)?.let { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(it) }
            } else raw
        }

        val basisTimestamp = measuredTimestamp
            ?: modelRunAt?.let(DateUtils::parseIsoUtcInstant)?.let { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(it) }
            ?: "${firstDay.date} 00:00:00"

        return firstDay.species.associateBy({ it.speciesKey }, { s ->
            OieMeasurement(
                measured = basisTimestamp,
                value = (s.value ?: 0.0).toString(),
                station = stationId,
                indicator = speciesKeyToIndicatorId(s.speciesKey),
                isForecast = true
            )
        })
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

    private fun OieForecastDay.isSelectable(snapshot: OieForecastSnapshot, now: String): Boolean {
        val displayWindowEnd = validTo ?: snapshot.validTo
        if (snapshot.isStale && displayWindowEnd != null && displayWindowEnd <= now) return false
        if (displayWindowEnd != null && displayWindowEnd <= now) return false
        return species.any { it.visibility != "hidden" && it.isAvailable }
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
        private const val MAX_FORECAST_DAYS = 5
        private val EXPECTED_VISIBLE_SPECIES_ORDER = listOf("ALDER", "HAZEL", "BIRCH", "GRASS", "MUGWORT")
        private val EXPECTED_VISIBLE_SPECIES = EXPECTED_VISIBLE_SPECIES_ORDER.toSet()
    }
}

private fun currentIsoUtc(): String =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date())

private fun logForecastLoadFailure(locationId: String, error: Exception) {
    try {
        android.util.Log.e("OieForecast", "Load failed for $locationId", error)
    } catch (_: RuntimeException) {
    }
}
