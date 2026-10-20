package ee.nano.data.remote

import retrofit2.http.GET
import retrofit2.http.Query

interface PollenApiService {
    @GET("api/monitoring/et")
    suspend fun getPollenData(
        @Query("indicators") indicators: String,
        @Query("range") range: String,
        @Query("resolution") resolution: String = "*",
        @Query("stations") stations: String = "23",
        @Query("type") type: String = "POLLEN"
    ): List<PollenMeasurementDto>
}
