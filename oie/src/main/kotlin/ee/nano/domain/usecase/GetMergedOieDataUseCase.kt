package ee.nano.domain.usecase

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.model.FORECAST_PAST_DAYS
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.util.DateUtils
import ee.nano.util.DefaultClock
import ee.nano.util.IClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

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
        } catch (_: Exception) {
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
                    } catch (_: Exception) {
                        null
                    }
                    measured?.let {
                        StationOie(station, mergeWithForecast(indicatorIds, startIso, endIso, station, it, today))
                    }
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

    private suspend fun mergeWithForecast(
        indicatorIds: Set<Int>,
        startIso: String,
        endIso: String,
        station: OieStation,
        rawMeasured: List<OieMeasurement>,
        today: String
    ): List<OieMeasurement> {

        val validMeasured = rawMeasured.filterNot {
            val isPlaceholder = it.value == "0" || it.value == "Ei tuvastatud" || it.value.isBlank()
            val date = it.measured.take(10)
            isPlaceholder && date >= today
        }

        val location = OieForecastLocation.fromStation(station)
        val forecastSnapshot = try {
            forecastRepo.getLatestForecast(location.locationId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

        val lastMeasured = validMeasured
            .filter { it.value.isNotBlank() }
            .map { it.measured.take(10) }
            .filter { it <= today }
            .maxOrNull()

        val merged = mutableListOf<OieMeasurement>()
        val dateSequence = DateUtils.generateDateSequence(startIso, endIso)

        for (date in dateSequence) {
            for (id in indicatorIds) {
                val measured = validMeasured.find { it.measured.take(10) == date && it.indicator == id }
                if (measured != null) {
                    merged.add(measured)
                    continue
                }

                if (forecastSnapshot != null && (lastMeasured == null || date > lastMeasured)) {
                    val day = forecastSnapshot.days.find { it.date == date }
                    val species = day?.species?.find { OieIndicator.fromSpeciesKey(it.speciesKey)?.id == id }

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

        return merged.sortedBy { it.measured }
    }
}
