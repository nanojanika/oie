package ee.nano.domain.usecase

import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.OieForecastRiskLevel
import ee.nano.domain.model.*
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.util.IClock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.Instant

class GetMergedOieDataUseCaseTest {

    private lateinit var useCase: GetMergedOieDataUseCase
    private lateinit var mockOieRepo: MockOieRepository
    private lateinit var mockForecastRepo: MockForecastRepository
    private lateinit var mockClock: MockClock

    @Before
    fun setup() {
        mockOieRepo = MockOieRepository()
        mockForecastRepo = MockForecastRepository()
        mockClock = MockClock()
        useCase = GetMergedOieDataUseCase(mockOieRepo, mockForecastRepo, mockClock)
    }

    @Test
    fun `precedence measured value wins over forecast for same date and indicator`() = runBlocking {
        val date = "2026-07-20"
        val indicatorId = 48
        
        mockOieRepo.data = listOf(
            OieMeasurement(measured = "$date 12:00:00", value = "10.0", station = 23, indicator = indicatorId)
        )
        
        mockForecastRepo.snapshot = createSnapshot(date, indicatorId, 20.0)

        val result = useCase(setOf(indicatorId), date, date, OieStation.TALLINN)

        assertEquals(1, result.size)
        assertEquals("10.0", result[0].value)
        assertFalse(result[0].isForecast)
    }

    @Test
    fun `fallback forecast used when measured data is missing for date up to today`() = runBlocking {
        val date = "2026-07-20"
        val indicatorId = 48
        
        mockOieRepo.data = emptyList()
        mockForecastRepo.snapshot = createSnapshot(date, indicatorId, 25.0)

        val result = useCase(setOf(indicatorId), date, date, OieStation.TALLINN)

        assertEquals(1, result.size)
        assertEquals("25.0", result[0].value)
        assertTrue(result[0].isForecast)
    }

    @Test
    fun `expired forecast is not used as fallback`() = runBlocking {
        val date = "2026-07-20"
        val indicatorId = 48
        
        mockClock.now = Instant.parse("2026-07-22T00:00:00Z")
        val snapshot = createSnapshot(date, indicatorId, 25.0).copy(
            hardExpiresAt = "2026-07-21T00:00:00Z"
        )
        mockForecastRepo.snapshot = snapshot

        val result = useCase(setOf(indicatorId), date, date, OieStation.TALLINN)

        assertTrue(result.isEmpty())
    }

    @Test
    fun `stale forecast is marked but still used`() = runBlocking {
        val date = "2026-07-20"
        val indicatorId = 48
        
        mockClock.now = Instant.parse("2026-07-21T10:00:00Z")
        val snapshot = createSnapshot(date, indicatorId, 25.0).copy(
            staleAfter = "2026-07-21T00:00:00Z",
            hardExpiresAt = "2026-07-22T00:00:00Z"
        )
        mockForecastRepo.snapshot = snapshot

        val result = useCase(setOf(indicatorId), date, date, OieStation.TALLINN)

        assertEquals(1, result.size)
        assertTrue(result[0].isForecast)
        assertTrue(result[0].isStale)
    }

    private fun createSnapshot(date: String, indicatorId: Int, value: Double): OieForecastSnapshot {
        val speciesKey = when(indicatorId) {
            48 -> "BIRCH"
            51 -> "ALDER"
            49 -> "GRASS"
            57 -> "MUGWORT"
            else -> "UNKNOWN"
        }
        return OieForecastSnapshot(
            locationId = "tallinn",
            locationName = "Tallinn",
            source = "Open-Meteo",
            runId = "1",
            modelRunAt = date,
            generatedAt = date,
            updatedAt = date,
            expectedNextUpdateAt = null,
            staleAfter = null,
            hardExpiresAt = null,
            validFrom = date,
            validTo = date,
            isStale = false,
            staleReason = null,
            aggregationMethod = "max",
            thresholdVersion = "1",
            disclaimerEt = "",
            disclaimerEn = "",
            coverageStatus = "",
            partial = false,
            speciesDispositions = emptyMap(),
            missingSpecies = emptyList(),
            failedSpecies = emptyList(),
            failedLocations = emptyList(),
            days = listOf(
                OieForecastDay(
                    date = date,
                    validFrom = null,
                    validTo = null,
                    species = listOf(
                        OieForecastSpecies(
                            speciesKey = speciesKey,
                            labelEt = "",
                            labelEn = "",
                            value = value,
                            unit = "grains/m3",
                            riskLevel = OieForecastRiskLevel.NONE,
                            trend = null,
                            quality = null,
                            isAvailable = true,
                            disposition = "available",
                            visibility = "visible",
                            forecastLabel = "forecast"
                        )
                    )
                )
            )
        )
    }

    class MockOieRepository : IOieRepository {
        var data: List<OieMeasurement> = emptyList()
        override suspend fun getOieData(range: String, station: OieStation) = data
        override suspend fun getOieDataCustom(indicators: String, range: String, station: OieStation) = data
        override suspend fun getOieDataForMonth(year: Int, month: Int, station: OieStation) = data
    }

    class MockForecastRepository : IOieForecastRepository {
        var snapshot: OieForecastSnapshot? = null
        override suspend fun getLatestForecast(locationId: String) = snapshot
    }

    class MockClock : IClock {
        var now: Instant = Instant.now()
        override fun nowInstant() = now
    }
}
