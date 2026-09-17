package ee.nano.domain.usecase

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.util.DateUtils
import ee.nano.util.IClock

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

        val indicatorStr = indicatorIds.sorted().joinToString(",")
        val range = "${DateUtils.isoToApiFormat(startIso)},${DateUtils.isoToApiFormat(endIso)}"
        val today = DateUtils.today()
        val nowIso = clock.nowIso()

        val rawMeasured = try {
            oieRepo.getOieDataCustom(indicatorStr, range, station)
        } catch (_: Exception) {
            emptyList()
        }

        val validMeasured = rawMeasured.filterNot {
            val isPlaceholder = it.value == "0" || it.value == "Ei tuvastatud" || it.value.isBlank()
            val date = it.measured.take(10)
            isPlaceholder && date >= today
        }

        val location = OieForecastLocation.fromStation(station)
        val forecastSnapshot = try {
            forecastRepo.getLatestForecast(location.locationId)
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
