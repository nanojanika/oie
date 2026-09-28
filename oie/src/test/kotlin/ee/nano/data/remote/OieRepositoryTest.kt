package ee.nano.data.remote

import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.OieMeasurement
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class OieRepositoryTest {

    @Test
    fun `default measured fetch uses ohuseire measured pollen indicators only`() = runBlocking {
        val api = RecordingOieApiService()
        val repository = OieRepository(api)

        repository.getOieData("01.06.2026,02.06.2026", OieStation.TARTU)

        assertEquals("44,47,48,49,51,57,59,62", api.lastIndicators)
        assertEquals("01.06.2026,02.06.2026", api.lastRange)
        assertEquals("*", api.lastResolution)
        assertEquals("25", api.lastStations)
        assertEquals("OIE", api.lastType)
    }

    @Test
    fun `custom measured fetch keeps selected indicator ids and measured pollen type`() = runBlocking {
        val api = RecordingOieApiService()
        val repository = OieRepository(api)

        repository.getOieDataCustom("48,49", "01.06.2026,30.06.2026", OieStation.PARNU)

        assertEquals("48,49", api.lastIndicators)
        assertEquals("01.06.2026,30.06.2026", api.lastRange)
        assertEquals("27", api.lastStations)
        assertEquals("OIE", api.lastType)
    }

    private class RecordingOieApiService : OieApiService {
        var lastIndicators: String? = null
        var lastRange: String? = null
        var lastResolution: String? = null
        var lastStations: String? = null
        var lastType: String? = null

        override suspend fun getOieData(
            indicators: String,
            range: String,
            resolution: String,
            stations: String,
            type: String
        ): List<OieMeasurement> {
            lastIndicators = indicators
            lastRange = range
            lastResolution = resolution
            lastStations = stations
            lastType = type
            return emptyList()
        }
    }
}
