package ee.nano.data.remote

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
    val time: List<String>,
    @SerialName("alder_pollen") val alderOie: List<Double?>? = null,
    @SerialName("birch_pollen") val birchOie: List<Double?>? = null,
    @SerialName("grass_pollen") val grassOie: List<Double?>? = null,
    @SerialName("mugwort_pollen") val mugwortOie: List<Double?>? = null,
    @SerialName("olive_pollen") val oliveOie: List<Double?>? = null,
    @SerialName("ragweed_pollen") val ragweedOie: List<Double?>? = null,
    @SerialName("alternaria_pollen") val alternariaOie: List<Double?>? = null,
    @SerialName("juniper_pollen") val juniperOie: List<Double?>? = null,
    @SerialName("goosefoot_pollen") val goosefootOie: List<Double?>? = null
)

interface OieForecastApiService {
    @GET("v1/air-quality")
    suspend fun getForecast(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("hourly") hourly: String = "alder_pollen,birch_pollen,grass_pollen,mugwort_pollen,olive_pollen,ragweed_pollen,alternaria_pollen,juniper_pollen,goosefoot_pollen",
        @Query("domains") domains: String = "cams_europe",
        @Query("timezone") timezone: String = "Europe/Tallinn",
        @Query("forecast_days") forecastDays: Int = 4,
        @Query("past_days") pastDays: Int = 3
    ): OpenMeteoResponse
}
