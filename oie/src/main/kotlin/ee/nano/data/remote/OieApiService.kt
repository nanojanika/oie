package ee.nano.data.remote

import ee.nano.domain.model.OieMeasurement

import retrofit2.http.GET
import retrofit2.http.Query

interface OieApiService {
    @GET("api/monitoring/et")
    suspend fun getOieData(
        @Query("indicators") indicators: String,
        @Query("range") range: String,
        @Query("resolution") resolution: String = "*",
        @Query("stations") stations: String = "23",
        @Query("type") type: String = "OIE"
    ): List<OieMeasurement>
}
