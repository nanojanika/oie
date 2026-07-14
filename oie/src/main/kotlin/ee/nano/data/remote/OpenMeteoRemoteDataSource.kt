package ee.nano.data.remote

import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.enum.OieForecastRiskLevel
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.model.OieForecastSpecies
import ee.nano.util.DateUtils

class OpenMeteoRemoteDataSource(
    private val apiService: OieForecastApiService
) {
    suspend fun getLatestForecast(locationId: String): OieForecastSnapshot? {
        val location = OieForecastLocation.fromLocationId(locationId) ?: return null

        val response = apiService.getForecast(location.latitude, location.longitude)
        val hourly = response.hourly

        val dateToIndices = hourly.time.indices.groupBy { hourly.time[it].take(10) }

        val days = dateToIndices.map { (date, indices) ->
            val speciesList = listOf(
                createSpecies("ALDER", "Lepp", "Alder", hourly.alderOie.dailyMax(indices)),
                createSpecies("HAZEL", "Sarapuu", "Hazel", null, "unavailable"),
                createSpecies("BIRCH", "Kask", "Birch", hourly.birchOie.dailyMax(indices)),
                createSpecies("GRASS", "Kõrrelised", "Grass", hourly.grassOie.dailyMax(indices)),
                createSpecies("MUGWORT", "Puju", "Mugwort", hourly.mugwortOie.dailyMax(indices)),
                createSpecies("ALTERNARIA", "Alternaria", "Alternaria", hourly.alternariaOie.dailyMax(indices), if (hourly.alternariaOie != null) "available" else "unavailable"),
                createSpecies("JUNIPER", "Kadakas", "Juniper", hourly.juniperOie.dailyMax(indices), if (hourly.juniperOie != null) "available" else "unavailable"),
                createSpecies("GOOSEFOOT", "Malts", "Goosefoot", hourly.goosefootOie.dailyMax(indices), if (hourly.goosefootOie != null) "available" else "unavailable")
            )

            OieForecastDay(
                date = date,
                validFrom = "${date}T00:00:00",
                validTo = "${DateUtils.addDays(date, 1)}T00:00:00",
                species = speciesList
            )
        }.sortedBy { it.date }

        val now = DateUtils.today()

        return OieForecastSnapshot(
            locationId = locationId,
            locationName = location.displayName,
            source = "Open-Meteo/CAMS",
            runId = "remote-${System.currentTimeMillis()}",
            modelRunAt = now,
            generatedAt = now,
            updatedAt = now,
            expectedNextUpdateAt = null,
            staleAfter = null,
            hardExpiresAt = null,
            validFrom = days.firstOrNull()?.date,
            validTo = days.lastOrNull()?.date,
            isStale = false,
            staleReason = null,
            aggregationMethod = "daily_max",
            thresholdVersion = "oie-oie-severity-2026-06",
            disclaimerEt = "Prognoos põhineb mudelandmetel ega asenda mõõdetud õietolmuandmeid ega meditsiinilist nõu.",
            disclaimerEn = "Forecasts are model-based and do not replace measured oie data or medical advice.",
            coverageStatus = "complete",
            partial = false,
            speciesDispositions = emptyMap(),
            missingSpecies = emptyList(),
            failedSpecies = emptyList(),
            failedLocations = emptyList(),
            days = days
        )
    }

    private fun List<Double?>?.dailyMax(indices: List<Int>): Double? =
        indices.mapNotNull { index -> this?.getOrNull(index) }.maxOrNull()

    private fun createSpecies(
        key: String,
        labelEt: String,
        labelEn: String,
        value: Double?,
        disposition: String = "available"
    ): OieForecastSpecies {
        return OieForecastSpecies(
            speciesKey = key,
            labelEt = labelEt,
            labelEn = labelEn,
            value = value,
            unit = value?.let { "grains/m3" },
            riskLevel = OieForecastRiskLevel.fromConcentration(value),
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
