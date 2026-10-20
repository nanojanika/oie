package ee.nano.data.remote

import ee.nano.domain.model.FORECAST_PAST_DAYS
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Query

@Serializable
data class OpenMeteoResponse(
    val hourly: OpenMeteoHourlyData
)

@Serializable
data class OpenMeteoHourlyData(
    val time: List<Long>,
    @SerialName("alder_pollen") val alderPollen: List<Double?>? = null,
    @SerialName("birch_pollen") val birchPollen: List<Double?>? = null,
    @SerialName("grass_pollen") val grassPollen: List<Double?>? = null,
    @SerialName("mugwort_pollen") val mugwortPollen: List<Double?>? = null
)

interface PollenForecastApiService {
    @GET("v1/air-quality")
    suspend fun getForecast(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("hourly") hourly: String = "alder_pollen,birch_pollen,grass_pollen,mugwort_pollen",
        @Query("domains") domains: String = "cams_europe",
        @Query("timezone") timezone: String = "Europe/Tallinn",
        @Query("timeformat") timeformat: String = "unixtime",
        @Query("forecast_days") forecastDays: Int = 4,
        @Query("past_days") pastDays: Int = FORECAST_PAST_DAYS
    ): OpenMeteoResponse
}
