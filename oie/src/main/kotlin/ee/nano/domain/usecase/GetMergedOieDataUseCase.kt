package ee.nano.domain.usecase

import ee.nano.util.AppLog
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.model.FORECAST_PAST_DAYS
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.isPlaceholderValue
import ee.nano.domain.model.lastMeasuredDay
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.util.DateUtils
import ee.nano.util.DefaultClock
import ee.nano.util.IClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

private const val TAG = "GetMergedOieData"

private val BY_TIME: Comparator<OieMeasurement> = compareBy({ it.measured }, { it.indicator })

private fun List<OieMeasurement>.firstPerDayAndSpecies(): List<OieMeasurement> =
    sortedWith(BY_TIME).distinctBy { it.date to it.indicator }

data class StationOie(
    val station: OieStation,
    val measurements: List<OieMeasurement>
)

data class MultiStationOie(
    val perStation: Map<OieStation, List<OieMeasurement>>,
    val failedStations: Set<OieStation>
)

class GetMergedOieDataUseCase(
    private val oieRepo: IOieRepository,
    private val forecastRepo: IOieForecastRepository,
    private val clock: IClock = DefaultClock()
) {
    suspend operator fun invoke(
        indicatorIds: Set<Int>,
        startIso: String,
        endIso: String,
        station: OieStation
    ): List<OieMeasurement> {
        if (indicatorIds.isEmpty()) return emptyList()
        val today = DateUtils.today(clock)

        val measured = try {
            fetchMeasured(startIso, endIso, station, today)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Measured pollen load failed", e)
            emptyList()
        }

        return mergeWithForecast(indicatorIds, startIso, endIso, station, measured, today)
    }

    suspend fun forStations(
        indicatorIds: Set<Int>,
        startIso: String,
        endIso: String,
        stations: Collection<OieStation>
    ): MultiStationOie {
        val distinct = stations.toSet()
        if (indicatorIds.isEmpty() || distinct.isEmpty()) {
            return MultiStationOie(emptyMap(), emptySet())
        }
        val today = DateUtils.today(clock)

        val results = coroutineScope {
            distinct.map { station ->
                async {
                    val measured = try {
                        fetchMeasured(startIso, endIso, station, today)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLog.w(TAG, "Measured pollen load failed for one station", e)
                        null
                    }
                    measured?.let { StationOie(station, measuredOnly(indicatorIds, startIso, endIso, it, today)) }
                }
            }.awaitAll()
        }

        val perStation = results.filterNotNull().associate { it.station to it.measurements }
        return MultiStationOie(
            perStation = perStation,
            failedStations = distinct - perStation.keys
        )
    }

    private suspend fun fetchMeasured(
        startIso: String,
        endIso: String,
        station: OieStation,
        today: String
    ): List<OieMeasurement> {
        val lookupEnd = if (endIso < today && endIso >= DateUtils.addDays(today, -FORECAST_PAST_DAYS)) today else endIso
        val indicatorStr = OieIndicator.entries.map { it.id }.sorted().joinToString(",")
        val range = "${DateUtils.isoToApiFormat(startIso)},${DateUtils.isoToApiFormat(lookupEnd)}"
        return oieRepo.getOieDataCustom(indicatorStr, range, station)
    }

    private fun measuredOnly(
        indicatorIds: Set<Int>,
        startIso: String,
        endIso: String,
        rawMeasured: List<OieMeasurement>,
        today: String
    ): List<OieMeasurement> = rawMeasured
        .filterNot { it.isPlaceholderValue() && it.date >= today }
        .filter { it.date in startIso..endIso && it.indicator in indicatorIds }
        .firstPerDayAndSpecies()

    private suspend fun mergeWithForecast(
        indicatorIds: Set<Int>,
        startIso: String,
        endIso: String,
        station: OieStation,
        rawMeasured: List<OieMeasurement>,
        today: String
    ): List<OieMeasurement> {

        val validMeasured = rawMeasured.filterNot { it.isPlaceholderValue() && it.date >= today }

        val location = OieForecastLocation.fromStation(station)
        val forecastSnapshot = try {
            forecastRepo.getLatestForecast(location.locationId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Forecast load for the merge failed", e)
            null
        }

        val lastMeasured = validMeasured.lastMeasuredDay(today)

        val measuredByDayAndIndicator = validMeasured.firstPerDayAndSpecies()
            .associateBy { it.date to it.indicator }
        val forecastSpeciesByDay = forecastSnapshot?.days.orEmpty().distinctBy { it.date }.associate { day ->
            day.date to day.species.mapNotNull { species -> OieIndicator.fromSpeciesKey(species.speciesKey)?.id?.let { it to species } }
                .distinctBy { it.first }.toMap()
        }

        val merged = mutableListOf<OieMeasurement>()
        val dateSequence = DateUtils.generateDateSequence(startIso, endIso)

        for (date in dateSequence) {
            for (id in indicatorIds) {
                val measured = measuredByDayAndIndicator[date to id]
                if (measured != null) {
                    merged.add(measured)
                    continue
                }

                if (forecastSnapshot != null && (lastMeasured == null || date > lastMeasured)) {
                    val species = forecastSpeciesByDay[date]?.get(id)

                    if (species != null && species.isAvailable && species.value != null) {
                        merged.add(
                            OieMeasurement(
                                measured = "${date} 00:00:00",
                                value = species.value.toString(),
                                station = station.id,
                                indicator = id,
                                isForecast = true
                            )
                        )
                    }
                }
            }
        }

        return merged.sortedWith(BY_TIME)
    }
}
