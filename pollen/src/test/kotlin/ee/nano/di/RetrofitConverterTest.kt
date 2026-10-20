package ee.nano.di

import ee.nano.data.remote.PollenApiService
import ee.nano.data.remote.PollenForecastApiService
import ee.nano.data.remote.PollenMeasurementDto
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import retrofit2.HttpException

class RetrofitConverterTest {

    private val requests = mutableListOf<Request>()
    private val clients = mutableListOf<OkHttpClient>()

    @After
    fun shutDownClients() {
        clients.forEach {
            it.dispatcher.executorService.shutdown()
            it.connectionPool.evictAll()
        }
    }

    private fun answering(code: Int, json: String, debug: Boolean = false): OkHttpClient =
        buildHttpClient(debug).newBuilder()
            .addInterceptor { chain ->
                requests += chain.request()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code == 200) "OK" else "Error")
                    .body(json.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
            .also { clients += it }

    private val openMeteoBody = """
        {"latitude": 59.4, "generationtime_ms": 0.2, "hourly_units": {"time": "unixtime"},
         "hourly": {"time": [1759276800, 1759280400], "alder_pollen": [1.5, null], "birch_pollen": [0.0, 2.0],
                    "grass_pollen": [null, null], "ragweed_pollen": [9.0, 9.0]}}
    """.trimIndent()

    private fun assertOpenMeteoDecodes(debug: Boolean) = runBlocking {
        val service = createRetrofitService<PollenForecastApiService>(OPEN_METEO_BASE_URL, answering(200, openMeteoBody, debug))

        val hourly = service.getForecast(latitude = 59.437, longitude = 24.7536).hourly

        assertEquals(listOf(1_759_276_800L, 1_759_280_400L), hourly.time)
        assertEquals(listOf(1.5, null), hourly.alderPollen)
        assertEquals(listOf(0.0, 2.0), hourly.birchPollen)
        assertEquals(listOf(null, null), hourly.grassPollen)
        assertNull(hourly.mugwortPollen)
        val url = requests.single().url
        assertEquals("/v1/air-quality", url.encodedPath)
        assertEquals("unixtime", url.queryParameter("timeformat"))
        assertEquals("alder_pollen,birch_pollen,grass_pollen,mugwort_pollen", url.queryParameter("hourly"))
    }

    @Test
    fun `an open-meteo answer decodes with nulls, missing species and unknown keys`() = assertOpenMeteoDecodes(debug = false)

    @Test
    fun `the debug client's body logging leaves the body for the converter`() = assertOpenMeteoDecodes(debug = true)

    @Test
    fun `an ohuseire answer decodes into the measurement rows, a missing id as null`() = runBlocking {
        val body = """
            [{"id": 812, "measured": "2026-10-01 01:00:00", "value": "3", "station": 23, "indicator": 48, "unit": "tk/m3"},
             {"measured": "2026-10-01 02:00:00", "value": "0", "station": 23, "indicator": 48}]
        """.trimIndent()
        val service = createRetrofitService<PollenApiService>(OHUSEIRE_BASE_URL, answering(200, body))

        val rows = service.getPollenData(indicators = "48", range = "01.10.2026,01.10.2026")

        assertEquals(
            listOf(
                PollenMeasurementDto(id = 812, measured = "2026-10-01 01:00:00", value = "3", station = 23, indicator = 48),
                PollenMeasurementDto(id = null, measured = "2026-10-01 02:00:00", value = "0", station = 23, indicator = 48)
            ),
            rows
        )
        assertEquals("/api/monitoring/et", requests.single().url.encodedPath)
    }

    @Test
    fun `an error status reaches the caller as an http exception, not a decoding error`() {
        val service = createRetrofitService<PollenApiService>(OHUSEIRE_BASE_URL, answering(502, """{"error": "bad gateway"}"""))

        val thrown = assertThrows(HttpException::class.java) {
            runBlocking { service.getPollenData(indicators = "48", range = "01.10.2026,01.10.2026") }
        }

        assertEquals(502, thrown.code())
    }

    @Test
    fun `a body that does not decode stays a serialization error, never an io error that would read as offline`() {
        val service = createRetrofitService<PollenApiService>(OHUSEIRE_BASE_URL, answering(200, """[{"measured": "2026-10-01 01:00:00"}]"""))

        assertThrows(SerializationException::class.java) {
            runBlocking { service.getPollenData(indicators = "48", range = "01.10.2026,01.10.2026") }
        }
    }
}
