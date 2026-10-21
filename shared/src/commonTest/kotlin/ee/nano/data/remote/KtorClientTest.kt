package ee.nano.data.remote

import ee.nano.domain.enum.PollenForecastLocation
import ee.nano.domain.enum.PollenStation
import ee.nano.testsupport.OHUSEIRE_WIRE_URL
import ee.nano.testsupport.OPEN_METEO_WIRE_URL
import ee.nano.testsupport.assertSameBytes
import ee.nano.testsupport.wireQuery
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class KtorClientTest {

    private val requests = mutableListOf<HttpRequestData>()

    private fun answering(code: Int, json: String, debug: Boolean = false): HttpClient =
        buildHttpClient(
            MockEngine { request ->
                requests += request
                respond(
                    content = json,
                    status = HttpStatusCode.fromValue(code),
                    headers = headersOf(HttpHeaders.ContentType, "application/json")
                )
            },
            debug
        )

    private val openMeteoBody = """
        {"latitude": 59.4, "generationtime_ms": 0.2, "hourly_units": {"time": "unixtime"},
         "hourly": {"time": [1759276800, 1759280400], "alder_pollen": [1.5, null], "birch_pollen": [0.0, 2.0],
                    "grass_pollen": [null, null], "ragweed_pollen": [9.0, 9.0]}}
    """.trimIndent()

    private fun assertOpenMeteoDecodes(debug: Boolean) = runTest {
        val client = answering(200, openMeteoBody, debug)
        val service = KtorPollenForecastApiService(client)

        val hourly = service.getForecast(latitude = 59.437, longitude = 24.7536).hourly

        assertEquals(listOf(1_759_276_800L, 1_759_280_400L), hourly.time)
        assertEquals(listOf(1.5, null), hourly.alderPollen)
        assertEquals(listOf(0.0, 2.0), hourly.birchPollen)
        assertEquals(listOf(null, null), hourly.grassPollen)
        assertNull(hourly.mugwortPollen)
        val url = requests.single().url
        assertEquals("/v1/air-quality", url.encodedPath)
        assertEquals("unixtime", url.parameters["timeformat"])
        assertEquals("alder_pollen,birch_pollen,grass_pollen,mugwort_pollen", url.parameters["hourly"])
        client.close()
    }

    @Test
    fun `an open-meteo answer decodes with nulls - missing species and unknown keys`() = assertOpenMeteoDecodes(debug = false)

    @Test
    fun `the debug client's body logging leaves the body for the decoder`() = assertOpenMeteoDecodes(debug = true)

    @Test
    fun `an ohuseire answer decodes into the measurement rows - a missing id as null`() = runTest {
        val body = """
            [{"id": 812, "measured": "2026-10-01 01:00:00", "value": "3", "station": 23, "indicator": 48, "unit": "tk/m3"},
             {"measured": "2026-10-01 02:00:00", "value": "0", "station": 23, "indicator": 48}]
        """.trimIndent()
        val client = answering(200, body)
        val service = KtorPollenApiService(client)

        val rows = service.getPollenData(indicators = "48", range = "01.10.2026,01.10.2026")

        assertEquals(
            listOf(
                PollenMeasurementDto(id = 812, measured = "2026-10-01 01:00:00", value = "3", station = 23, indicator = 48),
                PollenMeasurementDto(id = null, measured = "2026-10-01 02:00:00", value = "0", station = 23, indicator = 48)
            ),
            rows
        )
        assertEquals("/api/monitoring/et", requests.single().url.encodedPath)
        client.close()
    }

    @Test
    fun `an error status reaches the caller as an http status exception - not a decoding error`() = runTest {
        val client = answering(502, """{"error": "bad gateway"}""")
        val service = KtorPollenApiService(client)

        val thrown = assertFailsWith<HttpStatusException> {
            service.getPollenData(indicators = "48", range = "01.10.2026,01.10.2026")
        }

        assertEquals(502, thrown.code)
        client.close()
    }

    @Test
    fun `a body that does not decode stays a serialization error - never an io error that would read as offline`() = runTest {
        val client = answering(200, """[{"measured": "2026-10-01 01:00:00"}]""")
        val service = KtorPollenApiService(client)

        assertFailsWith<SerializationException> {
            service.getPollenData(indicators = "48", range = "01.10.2026,01.10.2026")
        }
        client.close()
    }

    @Test
    fun `neither request carries a header of the client's own - no accept - accept-charset or content-type`() = runTest {
        val ohuseire = answering(200, "[]")
        KtorPollenApiService(ohuseire).getPollenData(indicators = "48", range = "01.10.2026,01.10.2026")
        val openMeteo = answering(200, """{"hourly": {"time": []}}""")
        KtorPollenForecastApiService(openMeteo).getForecast(latitude = 59.437, longitude = 24.7536)

        assertEquals(2, requests.size)
        for (request in requests) {
            val where = "on ${request.url.host}"
            assertNull(request.headers[HttpHeaders.Accept], "Accept $where")
            assertNull(request.headers[ACCEPT_CHARSET_HEADER], "Accept-Charset $where")
            assertNull(request.headers[HttpHeaders.ContentType], "Content-Type $where")
            assertNull(request.body.contentType, "the body's Content-Type $where")
            assertEquals(emptySet<String>(), request.headers.names(), "every header $where")
        }
        ohuseire.close()
        openMeteo.close()
    }

    @Test
    fun `the ohuseire request is pollen's wire string byte for byte`() = runTest {
        val client = answering(200, "[]")

        KtorPollenApiService(client).getPollenData(
            indicators = PollenRepository.MEASURED_INDICATORS,
            range = "01.06.2026,02.06.2026",
            stations = PollenStation.TARTU.stationId
        )

        val url = requests.single().url
        assertSameBytes(wireQuery(OHUSEIRE_WIRE_URL), url.encodedQuery, "the ohuseire encodedQuery")
        assertSameBytes(OHUSEIRE_WIRE_URL, url.toString(), "the ohuseire url")
        client.close()
    }

    @Test
    fun `the open-meteo request for Tallinn is pollen's wire string byte for byte`() = runTest {
        val client = answering(200, """{"hourly": {"time": []}}""")

        KtorPollenForecastApiService(client).getForecast(
            latitude = PollenForecastLocation.TALLINN.latitude,
            longitude = PollenForecastLocation.TALLINN.longitude
        )

        val url = requests.single().url
        assertSameBytes(wireQuery(OPEN_METEO_WIRE_URL), url.encodedQuery, "the open-meteo encodedQuery")
        assertSameBytes(OPEN_METEO_WIRE_URL, url.toString(), "the open-meteo url")
        client.close()
    }
}
