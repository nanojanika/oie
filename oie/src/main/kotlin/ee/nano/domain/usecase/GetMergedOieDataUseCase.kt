package ee.nano.domain.usecase

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.util.DateUtils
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
    private val clock: IClock
) {
    suspend operator fun invoke(
        indicatorIds: Set<Int>,
        startIso: String,
        endIso: String,
        station: OieStation
    ): List<OieMeasurement> {
        if (indicatorIds.isEmpty()) return emptyList()

        val measured = try {
            fetchMeasured(indicatorIds, startIso, endIso, station)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

        return mergeWithForecast(indicatorIds, startIso, endIso, station, measured)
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

        val results = coroutineScope {
            distinct.map { station ->
                async {
                    try {
                        val measured = fetchMeasured(indicatorIds, startIso, endIso, station)
                        StationOie(
                            station,
                            mergeWithForecast(indicatorIds, startIso, endIso, station, measured)
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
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
        indicatorIds: Set<Int>,
        startIso: String,
        endIso: String,
        station: OieStation
    ): List<OieMeasurement> {
        val indicatorStr = indicatorIds.sorted().joinToString(",")
        val range = "${DateUtils.isoToApiFormat(startIso)},${DateUtils.isoToApiFormat(endIso)}"
        return oieRepo.getOieDataCustom(indicatorStr, range, station)
    }

    private suspend fun mergeWithForecast(
        indicatorIds: Set<Int>,
        startIso: String,
        endIso: String,
        station: OieStation,
        rawMeasured: List<OieMeasurement>
    ): List<OieMeasurement> {
        val today = DateUtils.today()
        val nowIso = clock.nowIso()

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

        val hardExpiresAt = forecastSnapshot?.hardExpiresAt
        val isForecastExpired = hardExpiresAt != null && DateUtils.isAfter(nowIso, hardExpiresAt)
        val activeSnapshot = if (isForecastExpired) null else forecastSnapshot

        val merged = mutableListOf<OieMeasurement>()
        val dateSequence = DateUtils.generateDateSequence(startIso, endIso)

        for (date in dateSequence) {
            for (id in indicatorIds) {
                val measured = validMeasured.find { it.measured.take(10) == date && it.indicator == id }
                if (measured != null) {
                    merged.add(measured)
                    continue
                }

                if (activeSnapshot != null) {
                    val day = activeSnapshot.days.find { it.date == date }
                    val species = day?.species?.find { OieIndicator.fromSpeciesKey(it.speciesKey)?.id == id }

                    if (species != null && species.isAvailable && species.value != null) {
                        val isStale = activeSnapshot.staleAfter?.let { DateUtils.isAfter(nowIso, it) } ?: false
                        merged.add(
                            OieMeasurement(
                                measured = "${date} 00:00:00",
                                value = species.value.toString(),
                                station = station.id,
                                indicator = id,
                                isForecast = true,
                                staleAfter = activeSnapshot.staleAfter,
                                hardExpiresAt = activeSnapshot.hardExpiresAt,
                                isStale = isStale
                            )
                        )
                    }
                }
            }
        }

        return merged.sortedBy { it.measured }
    }
}
