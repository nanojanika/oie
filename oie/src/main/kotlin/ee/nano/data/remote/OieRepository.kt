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

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit

class OieRepository {
    private val json = Json { ignoreUnknownKeys = true }
    
    private val logging = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BODY
    }
    
    private val client = OkHttpClient.Builder()
        .addInterceptor(logging)
        .build()

    private val api = Retrofit.Builder()
        .baseUrl("https://www.ohuseire.ee/")
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(OieApiService::class.java)

    suspend fun getOieData(
        range:   String,
        station: OieStation = OieStation.DEFAULT
    ): List<OieMeasurement> {
        return api.getOieData(
            indicators = "44,47,48,49,51,57,59,62",
            range      = range,
            stations   = station.stationId
        )
    }

    suspend fun getOieDataCustom(
        indicators: String,
        range:      String,
        station:    OieStation = OieStation.DEFAULT
    ): List<OieMeasurement> {
        return api.getOieData(
            indicators = indicators,
            range      = range,
            stations   = station.stationId
        )
    }

    suspend fun getOieDataForMonth(
        year:    Int,
        month:   Int,
        station: OieStation = OieStation.DEFAULT
    ): List<OieMeasurement> {
        val cal = java.util.Calendar.getInstance()
        cal.set(year, month - 1, 1)
        val lastDay = cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
        val mm = month.toString().padStart(2, '0')
        val dd = lastDay.toString().padStart(2, '0')
        val range = "01.$mm.$year,$dd.$mm.$year"
        return getOieData(range, station)
    }
}
