package ee.nano.data.remote

import ee.nano.domain.enum.ForecastDisposition
import ee.nano.util.DefaultClock
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.FORECAST_INDICATORS
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.domain.model.RemoteFetchException
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenMeteoRemoteDataSourceTest {

    @Test
    fun `getLatestForecast requests canonical location with past-day buffer and aggregates daily maximums`() = runBlocking {
        val service = FakeOieForecastApiService(
            response = OpenMeteoResponse(
                hourly = OpenMeteoHourlyData(
                    time = listOf(
                        epoch("2026-07-06T21:00:00Z"),
                        epoch("2026-07-06T22:00:00Z"),
                        epoch("2026-07-07T21:00:00Z"),
                        epoch("2026-07-07T22:00:00Z")
                    ),
                    alderOie = listOf(null, 2.0, null, null),
                    birchOie = listOf(4.0, 12.0, 1.0, null),
                    grassOie = listOf(null, null, null, null),
                    mugwortOie = listOf(5.0)
                )
            )
        )
        val dataSource = OpenMeteoRemoteDataSource(service, DefaultClock())

        val snapshot = dataSource.getLatestForecast("tallinn")

        assertEquals(59.4370, service.request?.latitude ?: 0.0, 0.0001)
        assertEquals(24.7536, service.request?.longitude ?: 0.0, 0.0001)
        assertEquals(
            "alder_pollen,birch_pollen,grass_pollen,mugwort_pollen",
            service.request?.hourly
        )
        assertEquals("cams_europe", service.request?.domains)
        assertEquals("Europe/Tallinn", service.request?.timezone)
        assertEquals("unixtime", service.request?.timeformat)
        assertEquals(4, service.request?.forecastDays)
        assertEquals(14, service.request?.pastDays)

        requireNotNull(snapshot)
        assertEquals("Open-Meteo/CAMS", snapshot.source)
        assertEquals(listOf("2026-07-07", "2026-07-08"), snapshot.days.map { it.date })
        assertEquals(
            listOf("ALDER", "BIRCH", "GRASS", "MUGWORT"),
            snapshot.days[0].species.map { it.speciesKey }
        )
        assertEquals(
            FORECAST_INDICATORS,
            snapshot.days[0].species.map { requireNotNull(OieIndicator.fromSpeciesKey(it.speciesKey)) }.toSet()
        )
        assertEquals(12.0, snapshot.days[0].species.first { it.speciesKey == "BIRCH" }.value ?: -1.0, 0.0)
        assertEquals(5.0, snapshot.days[0].species.first { it.speciesKey == "MUGWORT" }.value ?: -1.0, 0.0)

        val secondDayMugwort = snapshot.days[1].species.first { it.speciesKey == "MUGWORT" }
        assertNull(secondDayMugwort.value)
        assertFalse(secondDayMugwort.isAvailable)
        assertEquals("UNKNOWN", secondDayMugwort.quality)
        assertEquals(ForecastDisposition.UNKNOWN, secondDayMugwort.disposition)
        assertEquals(ForecastDisposition.AVAILABLE, snapshot.days[0].species.first { it.speciesKey == "BIRCH" }.disposition)
    }

    @Test
    fun `days across the spring DST switch follow the real Tallinn date of each hour`() = runBlocking {
        val start = epoch("2026-03-27T21:00:00Z")
        val time = (0 until 72).map { start + it * 3600L }
        val birch = time.indices.map { it.toDouble() }
        val alder = time.indices.map { 100.0 - it }
        val service = FakeOieForecastApiService(
            OpenMeteoResponse(hourly = OpenMeteoHourlyData(time = time, alderOie = alder, birchOie = birch))
        )

        val days = requireNotNull(OpenMeteoRemoteDataSource(service, DefaultClock()).getLatestForecast("tallinn")).days
        val birchMax = days.associate { day -> day.date to day.species.first { it.speciesKey == "BIRCH" }.value }
        val firstHour = days.associate { day -> day.date to 100.0 - (day.species.first { it.speciesKey == "ALDER" }.value ?: 0.0) }

        assertEquals(listOf("2026-03-28", "2026-03-29", "2026-03-30"), days.map { it.date })
        assertEquals(24.0, birchMax["2026-03-28"] ?: -1.0, 0.0)
        assertEquals(47.0, birchMax["2026-03-29"] ?: -1.0, 0.0)
        assertEquals(71.0, birchMax["2026-03-30"] ?: -1.0, 0.0)
        assertEquals(mapOf("2026-03-28" to 1.0, "2026-03-29" to 25.0, "2026-03-30" to 48.0), firstHour)
    }

    @Test
    fun `single-hour dates are kept when no full day is next to them`() = runBlocking {
        val service = FakeOieForecastApiService(
            OpenMeteoResponse(
                hourly = OpenMeteoHourlyData(
                    time = listOf(epoch("2026-06-21T20:00:00Z"), epoch("2026-06-21T21:00:00Z")),
                    birchOie = listOf(3.0, 4.0)
                )
            )
        )

        val days = requireNotNull(OpenMeteoRemoteDataSource(service, DefaultClock()).getLatestForecast("tallinn")).days

        assertEquals(listOf("2026-06-21", "2026-06-22"), days.map { it.date })
    }

    @Test
    fun `a single-hour day is kept when it is the whole series`() = runBlocking {
        val service = FakeOieForecastApiService(
            OpenMeteoResponse(hourly = OpenMeteoHourlyData(time = listOf(epoch("2026-07-06T21:00:00Z")), birchOie = listOf(3.0)))
        )

        val days = requireNotNull(OpenMeteoRemoteDataSource(service, DefaultClock()).getLatestForecast("tallinn")).days

        assertEquals(listOf("2026-07-07"), days.map { it.date })
    }

    @Test
    fun `getLatestForecast returns null for unknown location without making request`() = runBlocking {
        val service = FakeOieForecastApiService(
            response = OpenMeteoResponse(hourly = OpenMeteoHourlyData(time = emptyList()))
        )
        val dataSource = OpenMeteoRemoteDataSource(service, DefaultClock())

        val snapshot = dataSource.getLatestForecast("estonia:tallinn")

        assertNull(snapshot)
        assertNull(service.request)
    }

    private fun epoch(instant: String): Long = java.time.Instant.parse(instant).epochSecond

    @Test
    fun `an http error status leaves as a server fault and a lost connection as offline`() = runBlocking {
        val cases = listOf(
            retrofit2.HttpException(retrofit2.Response.error<Any>(502, "".toResponseBody(null))) to RemoteErrorKind.SERVER,
            java.net.UnknownHostException("air-quality-api.open-meteo.com") to RemoteErrorKind.OFFLINE
        )
        cases.forEach { (cause, kind) ->
            val dataSource = OpenMeteoRemoteDataSource(FakeOieForecastApiService(failure = cause), DefaultClock())

            val thrown = runCatching { dataSource.getLatestForecast("tallinn") }.exceptionOrNull()

            assertTrue("expected RemoteFetchException, got $thrown", thrown is RemoteFetchException)
            assertEquals(kind, (thrown as RemoteFetchException).kind)
        }
    }

    private class FakeOieForecastApiService(
        private val response: OpenMeteoResponse = OpenMeteoResponse(OpenMeteoHourlyData(time = emptyList())),
        private val failure: Exception? = null
    ) : OieForecastApiService {
        var request: Request? = null
            private set

        override suspend fun getForecast(
            latitude: Double,
            longitude: Double,
            hourly: String,
            domains: String,
            timezone: String,
            timeformat: String,
            forecastDays: Int,
            pastDays: Int
        ): OpenMeteoResponse {
            request = Request(latitude, longitude, hourly, domains, timezone, timeformat, forecastDays, pastDays)
            failure?.let { throw it }
            return response
        }
    }

    private data class Request(
        val latitude: Double,
        val longitude: Double,
        val hourly: String,
        val domains: String,
        val timezone: String,
        val timeformat: String,
        val forecastDays: Int,
        val pastDays: Int
    )
}
