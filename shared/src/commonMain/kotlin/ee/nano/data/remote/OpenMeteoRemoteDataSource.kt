package ee.nano.data.remote

import ee.nano.domain.enum.ForecastDisposition.AVAILABLE
import ee.nano.domain.enum.ForecastDisposition.UNKNOWN
import ee.nano.domain.enum.PollenForecastLocation
import ee.nano.domain.model.PollenForecastDay
import ee.nano.domain.model.PollenForecastSnapshot
import ee.nano.domain.model.PollenForecastSpecies
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

class OpenMeteoRemoteDataSource(
    private val apiService: PollenForecastApiService,
    private val clock: IClock
) {
    private companion object {
        const val MIN_FULL_DAY_HOURS = 23
    }

    suspend fun getLatestForecast(locationId: String): PollenForecastSnapshot? {
        val location = PollenForecastLocation.fromLocationId(locationId) ?: return null

        val response = apiCall { apiService.getForecast(location.latitude, location.longitude) }.getOrThrow()
        val hourly = response.hourly

        val days = tallinnDays(hourly.time).map { (date, indices) ->
            val speciesList = listOf(
                createSpecies("ALDER", "Lepp", "Alder", hourly.alderPollen.dailyMax(indices)),
                createSpecies("BIRCH", "Kask", "Birch", hourly.birchPollen.dailyMax(indices)),
                createSpecies("GRASS", "Kõrrelised", "Grass", hourly.grassPollen.dailyMax(indices)),
                createSpecies("MUGWORT", "Puju", "Mugwort", hourly.mugwortPollen.dailyMax(indices))
            )

            PollenForecastDay(
                date = date,
                validFrom = "${date}T00:00:00",
                validTo = "${DateUtils.addDays(date, 1)}T00:00:00",
                species = speciesList
            )
        }.sortedBy { it.date }

        val nowBasis = DateUtils.today(clock)

        return PollenForecastSnapshot(
            locationId = locationId,
            locationName = location.displayName,
            source = "Open-Meteo/CAMS",
            runId = "remote-${clock.nowMillis()}",
            modelRunAt = nowBasis,
            validFrom = days.firstOrNull()?.date,
            validTo = days.lastOrNull()?.date,
            aggregationMethod = "daily_max",
            thresholdVersion = "oie-pollen-severity-2026-06",
            coverageStatus = "complete",
            partial = false,
            speciesDispositions = emptyMap(),
            missingSpecies = emptyList(),
            failedSpecies = emptyList(),
            failedLocations = emptyList(),
            days = days
        )
    }

    private fun tallinnDays(time: List<Long>): List<Pair<String, List<Int>>> {
        val days = time.indices
            .groupBy { Instant.fromEpochSeconds(time[it]).toLocalDateTime(DateUtils.APP_ZONE).date.toString() }
            .toList()
            .sortedBy { it.first }
        return days.filterIndexed { position, (_, indices) ->
            val neighbour = when (position) {
                0 -> days.getOrNull(1)
                days.lastIndex -> days.getOrNull(position - 1)
                else -> null
            }
            !(indices.size == 1 && neighbour != null && neighbour.second.size >= MIN_FULL_DAY_HOURS)
        }
    }

    private fun List<Double?>?.dailyMax(indices: List<Int>): Double? =
        indices.mapNotNull { index -> this?.getOrNull(index) }.maxOrNull()

    private fun createSpecies(
        key: String,
        labelEt: String,
        labelEn: String,
        value: Double?
    ): PollenForecastSpecies {
        return PollenForecastSpecies(
            speciesKey = key,
            labelEt = labelEt,
            labelEn = labelEn,
            value = value,
            unit = value?.let { "grains/m3" },
            trend = null,
            quality = if (value != null) "MODEL_FORECAST" else "UNKNOWN",
            isAvailable = value != null,
            disposition = if (value != null) AVAILABLE else UNKNOWN,
            visibility = "visible",
            forecastLabel = "prognoositud",
            unavailableReason = if (value == null) "source_variable_not_available" else null
        )
    }
}
