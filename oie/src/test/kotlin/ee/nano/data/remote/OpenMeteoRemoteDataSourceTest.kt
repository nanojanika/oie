package ee.nano.data.remote

import kotlinx.coroutines.runBlocking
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
                        "2026-07-07T00:00",
                        "2026-07-07T01:00",
                        "2026-07-08T00:00"
                    ),
                    alderOie = listOf(null, 2.0, null),
                    birchOie = listOf(4.0, 12.0, 1.0),
                    grassOie = listOf(null, null, null),
                    mugwortOie = listOf(5.0)
                )
            )
        )
        val dataSource = OpenMeteoRemoteDataSource(service)

        val snapshot = dataSource.getLatestForecast("tallinn")

        assertEquals(59.4370, service.request?.latitude ?: 0.0, 0.0001)
        assertEquals(24.7536, service.request?.longitude ?: 0.0, 0.0001)
        assertEquals(
            "alder_pollen,birch_pollen,grass_pollen,mugwort_pollen,olive_pollen,ragweed_pollen",
            service.request?.hourly
        )
        assertEquals("cams_europe", service.request?.domains)
        assertEquals("Europe/Tallinn", service.request?.timezone)
        assertEquals(4, service.request?.forecastDays)
        assertEquals(14, service.request?.pastDays)

        requireNotNull(snapshot)
        assertEquals("Open-Meteo/CAMS", snapshot.source)
        assertEquals(listOf("2026-07-07", "2026-07-08"), snapshot.days.map { it.date })
        assertEquals(
            listOf("ALDER", "BIRCH", "GRASS", "MUGWORT"),
            snapshot.days[0].species.map { it.speciesKey }
        )
        assertEquals(12.0, snapshot.days[0].species.first { it.speciesKey == "BIRCH" }.value ?: -1.0, 0.0)
        assertEquals(5.0, snapshot.days[0].species.first { it.speciesKey == "MUGWORT" }.value ?: -1.0, 0.0)

        val secondDayMugwort = snapshot.days[1].species.first { it.speciesKey == "MUGWORT" }
        assertNull(secondDayMugwort.value)
        assertFalse(secondDayMugwort.isAvailable)
        assertEquals("UNKNOWN", secondDayMugwort.quality)
    }

    @Test
    fun `getLatestForecast returns null for unknown location without making request`() = runBlocking {
        val service = FakeOieForecastApiService(
            response = OpenMeteoResponse(hourly = OpenMeteoHourlyData(time = emptyList()))
        )
        val dataSource = OpenMeteoRemoteDataSource(service)

        val snapshot = dataSource.getLatestForecast("estonia:tallinn")

        assertNull(snapshot)
        assertNull(service.request)
    }

    private class FakeOieForecastApiService(
        private val response: OpenMeteoResponse
    ) : OieForecastApiService {
        var request: Request? = null
            private set

        override suspend fun getForecast(
            latitude: Double,
            longitude: Double,
            hourly: String,
            domains: String,
            timezone: String,
            forecastDays: Int,
            pastDays: Int
        ): OpenMeteoResponse {
            request = Request(latitude, longitude, hourly, domains, timezone, forecastDays, pastDays)
            return response
        }
    }

    private data class Request(
        val latitude: Double,
        val longitude: Double,
        val hourly: String,
        val domains: String,
        val timezone: String,
        val forecastDays: Int,
        val pastDays: Int
    )
}
