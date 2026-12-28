package ee.nano.data.remote

import ee.nano.domain.model.FORECAST_PAST_DAYS
import io.ktor.client.HttpClient
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class OpenMeteoResponse(
    val hourly: OpenMeteoHourlyData
)

@Serializable
data class OpenMeteoHourlyData(
    val time: List<Long>,

    @SerialName("alder_pollen")
    val alderPollen: List<Double?>? = null,

    @SerialName("birch_pollen")
    val birchPollen: List<Double?>? = null,

    @SerialName("grass_pollen")
    val grassPollen: List<Double?>? = null,

    @SerialName("mugwort_pollen")
    val mugwortPollen: List<Double?>? = null
)

interface PollenForecastApiService {
    suspend fun getForecast(
        latitude: Double,
        longitude: Double,
        hourly: String = "alder_pollen,birch_pollen,grass_pollen,mugwort_pollen",
        domains: String = "cams_europe",
        timezone: String = "Europe/Tallinn",
        timeformat: String = "unixtime",
        forecastDays: Int = 4,
        pastDays: Int = FORECAST_PAST_DAYS
    ): OpenMeteoResponse
}

class KtorPollenForecastApiService(
    private val client: HttpClient,
    private val baseUrl: String = OPEN_METEO_BASE_URL
) : PollenForecastApiService {

    init {
        require(baseUrl.endsWith("/")) { "baseUrl must end in /: $baseUrl" }
    }

    override suspend fun getForecast(
        latitude: Double,
        longitude: Double,
        hourly: String,
        domains: String,
        timezone: String,
        timeformat: String,
        forecastDays: Int,
        pastDays: Int
    ): OpenMeteoResponse = client.getJson(
        baseUrl + "v1/air-quality",
        "latitude" to latitude.toString(),
        "longitude" to longitude.toString(),
        "hourly" to hourly,
        "domains" to domains,
        "timezone" to timezone,
        "timeformat" to timeformat,
        "forecast_days" to forecastDays.toString(),
        "past_days" to pastDays.toString()
    )
}
