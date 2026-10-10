package ee.nano.data.remote

import ee.nano.domain.enum.ForecastDisposition
import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.model.OieForecastSpecies
import ee.nano.util.DateUtils
import java.time.Instant
import java.time.ZoneId

class OpenMeteoRemoteDataSource(
    private val apiService: OieForecastApiService
) {
    private companion object {
        val TALLINN: ZoneId = ZoneId.of("Europe/Tallinn")

        const val MIN_FULL_DAY_HOURS = 23
    }

    suspend fun getLatestForecast(locationId: String): OieForecastSnapshot? {
        val location = OieForecastLocation.fromLocationId(locationId) ?: return null

        val response = apiCall { apiService.getForecast(location.latitude, location.longitude) }.getOrThrow()
        val hourly = response.hourly

        val days = tallinnDays(hourly.time).map { (date, indices) ->
            val speciesList = listOf(
                createSpecies("ALDER", "Lepp", "Alder", hourly.alderOie.dailyMax(indices)),
                createSpecies("BIRCH", "Kask", "Birch", hourly.birchOie.dailyMax(indices)),
                createSpecies("GRASS", "Kõrrelised", "Grass", hourly.grassOie.dailyMax(indices)),
                createSpecies("MUGWORT", "Puju", "Mugwort", hourly.mugwortOie.dailyMax(indices))
            )

            OieForecastDay(
                date = date,
                validFrom = "${date}T00:00:00",
                validTo = "${DateUtils.addDays(date, 1)}T00:00:00",
                species = speciesList
            )
        }.sortedBy { it.date }

        val nowBasis = DateUtils.today()

        return OieForecastSnapshot(
            locationId = locationId,
            locationName = location.displayName,
            source = "Open-Meteo/CAMS",
            runId = "remote-${System.currentTimeMillis()}",
            modelRunAt = nowBasis,
            validFrom = days.firstOrNull()?.date,
            validTo = days.lastOrNull()?.date,
            aggregationMethod = "daily_max",
            thresholdVersion = "oie-pollen-severity-2026-06",
            disclaimerEt = "Prognoos põhineb mudelandmetel ega asenda mõõdetud õietolmuandmeid ega meditsiinilist nõu.",
            disclaimerEn = "Forecasts are model-based and do not replace measured pollen data or medical advice.",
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
            .groupBy { Instant.ofEpochSecond(time[it]).atZone(TALLINN).toLocalDate().toString() }
            .toSortedMap()
            .toList()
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
        value: Double?,
        disposition: ForecastDisposition = ForecastDisposition.AVAILABLE
    ): OieForecastSpecies {
        return OieForecastSpecies(
            speciesKey = key,
            labelEt = labelEt,
            labelEn = labelEn,
            value = value,
            unit = value?.let { "grains/m3" },
            trend = null,
            quality = if (value != null) "MODEL_FORECAST" else "UNKNOWN",
            isAvailable = value != null,
            disposition = disposition,
            visibility = "visible",
            forecastLabel = "prognoositud",
            unavailableReason = if (value == null) "source_variable_not_available" else null
        )
    }
}
