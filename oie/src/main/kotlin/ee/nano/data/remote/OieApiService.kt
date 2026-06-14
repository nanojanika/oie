package ee.nano.data.remote

import ee.nano.util.*
import ee.nano.ui.theme.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.analysis.*
import ee.nano.data.local.*
import ee.nano.data.remote.*
import ee.nano.sync.*
import ee.nano.sync.firestore.*
import ee.nano.notification.*
import ee.nano.ui.common.*
import ee.nano.ui.navigation.*
import ee.nano.ui.oie.*
import ee.nano.ui.diary.*
import ee.nano.ui.analysis.*
import ee.nano.ui.settings.*
import ee.nano.ui.auth.*
import ee.nano.app.*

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
