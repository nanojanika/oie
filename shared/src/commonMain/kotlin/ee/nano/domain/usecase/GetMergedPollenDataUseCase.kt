package ee.nano.domain.usecase

import ee.nano.util.AppLog
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.PollenForecastLocation
import ee.nano.domain.model.FORECAST_PAST_DAYS
import ee.nano.domain.model.MeasuredPollenFailure
import ee.nano.domain.model.isSourceServerFailure
import ee.nano.domain.model.measuredPollenFailure
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.isPlaceholderValue
import ee.nano.domain.model.lastMeasuredDay
import ee.nano.domain.model.measuredIndicatorIds
import ee.nano.domain.model.measuredLookupRange
import ee.nano.domain.repository.IPollenForecastRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

private const val TAG = "GetMergedPollenData"

private val BY_TIME: Comparator<PollenMeasurement> = compareBy({ it.measured }, { it.indicator })

private fun List<PollenMeasurement>.firstPerDayAndSpecies(): List<PollenMeasurement> =
    sortedWith(BY_TIME).distinctBy { it.date to it.indicator }

data class StationPollen(
    val station: PollenStation,
    val measurements: List<PollenMeasurement>
)

data class MultiStationPollen(
    val perStation: Map<PollenStation, List<PollenMeasurement>>,
    val failedStations: Set<PollenStation>,
    val sourceServerFailure: Boolean = false
)

data class MergedPollen(
    val measurements: List<PollenMeasurement>,
    val measuredFailure: MeasuredPollenFailure? = null
)

class GetMergedPollenDataUseCase(
    private val pollenRepo: IPollenRepository,
    private val forecastRepo: IPollenForecastRepository,
    private val clock: IClock
) {
    suspend operator fun invoke(
        indicatorIds: Set<Int>,
        startIso: String,
        endIso: String,
        station: PollenStation
    ): List<PollenMeasurement> = withMeasuredStatus(indicatorIds, startIso, endIso, station).measurements

    suspend fun withMeasuredStatus(
        indicatorIds: Set<Int>,
        startIso: String,
        endIso: String,
        station: PollenStation
    ): MergedPollen {
        if (indicatorIds.isEmpty()) return MergedPollen(emptyList())
        val today = DateUtils.today(clock)

        var failure: MeasuredPollenFailure? = null
        val measured = try {
            fetchMeasured(startIso, endIso, station, today)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Measured pollen load failed", e)
            failure = e.measuredPollenFailure()
            emptyList()
        }

        return MergedPollen(mergeWithForecast(indicatorIds, startIso, endIso, station, measured, today), failure)
    }

    suspend fun forStations(
        indicatorIds: Set<Int>,
        startIso: String,
        endIso: String,
        stations: Collection<PollenStation>
    ): MultiStationPollen {
        val distinct = stations.toSet()
        if (indicatorIds.isEmpty() || distinct.isEmpty()) {
            return MultiStationPollen(emptyMap(), emptySet())
        }
        val today = DateUtils.today(clock)

        val results = coroutineScope {
            distinct.map { station ->
                async {
                    try {
                        val measured = fetchMeasured(startIso, endIso, station, today)
                        StationPollen(station, measuredOnly(indicatorIds, startIso, endIso, measured, today)) to null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLog.w(TAG, "Measured pollen load failed for one station", e)
                        null to e
                    }
                }
            }.awaitAll()
        }

        val perStation = results.mapNotNull { it.first }.associate { it.station to it.measurements }
        return MultiStationPollen(
            perStation = perStation,
            failedStations = distinct - perStation.keys,
            sourceServerFailure = results.any { it.second?.isSourceServerFailure() == true }
        )
    }

    private suspend fun fetchMeasured(
        startIso: String,
        endIso: String,
        station: PollenStation,
        today: String
    ): List<PollenMeasurement> {
        val indicatorStr = measuredIndicatorIds()
        val range = measuredLookupRange(startIso, endIso, today)
        return pollenRepo.getPollenDataCustom(indicatorStr, range, station)
    }

    private fun measuredOnly(
        indicatorIds: Set<Int>,
        startIso: String,
        endIso: String,
        rawMeasured: List<PollenMeasurement>,
        today: String
    ): List<PollenMeasurement> = rawMeasured
        .filterNot { it.isPlaceholderValue() && it.date >= today }
        .filter { it.date in startIso..endIso && it.indicator in indicatorIds }
        .firstPerDayAndSpecies()

    private suspend fun mergeWithForecast(
        indicatorIds: Set<Int>,
        startIso: String,
        endIso: String,
        station: PollenStation,
        rawMeasured: List<PollenMeasurement>,
        today: String
    ): List<PollenMeasurement> {

        val validMeasured = rawMeasured.filterNot { it.isPlaceholderValue() && it.date >= today }

        val location = PollenForecastLocation.fromStation(station)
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
            day.date to day.species.mapNotNull { species -> PollenIndicator.fromSpeciesKey(species.speciesKey)?.id?.let { it to species } }
                .distinctBy { it.first }.toMap()
        }

        val merged = mutableListOf<PollenMeasurement>()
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
                            PollenMeasurement(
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
