package ee.nano.domain.usecase

import ee.nano.domain.enum.OieForecastLocation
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

    @Test
    fun `single station in the set performs exactly one retrieval`() = runBlocking {
        val date = "2026-07-20"
        mockOieRepo.dataByStation[OieStation.TARTU] = listOf(
            OieMeasurement(measured = "$date 12:00:00", value = "10.0", station = 25, indicator = 48)
        )

        val result = useCase.forStations(setOf(48), date, date, listOf(OieStation.TARTU))

        assertEquals(1, mockOieRepo.totalCalls)
        assertEquals(1, mockOieRepo.callsByStation[OieStation.TARTU])
        assertEquals(setOf(OieStation.TARTU), result.perStation.keys)
        assertTrue(result.failedStations.isEmpty())
    }

    @Test
    fun `a station repeated in the input is retrieved once`() = runBlocking {
        val date = "2026-07-20"
        mockOieRepo.dataByStation[OieStation.TARTU] = emptyList()

        val result = useCase.forStations(
            setOf(48), date, date,
            listOf(OieStation.TARTU, OieStation.TARTU, OieStation.TARTU)
        )

        assertEquals(1, mockOieRepo.totalCalls)
        assertEquals(setOf(OieStation.TARTU), result.perStation.keys)
    }

    @Test
    fun `three cities are each retrieved once`() = runBlocking {
        val date = "2026-07-20"
        val stations = listOf(OieStation.TALLINN, OieStation.TARTU, OieStation.PARNU)
        stations.forEach { station ->
            mockOieRepo.dataByStation[station] = listOf(
                OieMeasurement(measured = "$date 12:00:00", value = "${station.id}.0", station = station.id, indicator = 48)
            )
        }

        val result = useCase.forStations(setOf(48), date, date, stations)

        assertEquals(3, mockOieRepo.totalCalls)
        stations.forEach { assertEquals(1, mockOieRepo.callsByStation[it]) }
        assertEquals(stations.toSet(), result.perStation.keys)
        assertEquals("23.0", result.perStation[OieStation.TALLINN]!!.single().value)
        assertEquals("25.0", result.perStation[OieStation.TARTU]!!.single().value)
    }

    @Test
    fun `one failing station does not prevent the others from completing`() = runBlocking {
        val date = "2026-07-20"
        mockOieRepo.dataByStation[OieStation.TALLINN] = listOf(
            OieMeasurement(measured = "$date 12:00:00", value = "10.0", station = 23, indicator = 48)
        )
        mockOieRepo.failingStations += OieStation.TARTU

        val result = useCase.forStations(
            setOf(48), date, date,
            listOf(OieStation.TALLINN, OieStation.TARTU)
        )

        assertEquals(listOf("10.0"), result.perStation[OieStation.TALLINN]!!.map { it.value })
        assertEquals(setOf(OieStation.TARTU), result.failedStations)
        assertFalse(result.perStation.containsKey(OieStation.TARTU))
    }

    @Test
    fun `a station that returns no readings is empty not failed`() = runBlocking {
        val date = "2026-07-20"
        mockOieRepo.dataByStation[OieStation.PARNU] = emptyList()

        val result = useCase.forStations(setOf(48), date, date, listOf(OieStation.PARNU))

        assertTrue(result.failedStations.isEmpty())
        assertTrue(result.perStation.containsKey(OieStation.PARNU))
        assertTrue(result.perStation[OieStation.PARNU]!!.isEmpty())
    }

    @Test
    fun `no forecast value is substituted for a failed station`() = runBlocking {
        val date = "2026-07-20"
        mockOieRepo.dataByStation[OieStation.TALLINN] = listOf(
            OieMeasurement(measured = "$date 12:00:00", value = "10.0", station = 23, indicator = 48)
        )
        mockOieRepo.failingStations += OieStation.TARTU
        mockForecastRepo.snapshotsByLocation["tartu"] = createSnapshot(date, 48, 99.0)

        val result = useCase.forStations(
            setOf(48), date, date,
            listOf(OieStation.TALLINN, OieStation.TARTU)
        )

        val everyRow = result.perStation.values.flatten()
        assertTrue(
            "no forecast row may be synthesized for a failed station",
            everyRow.none { it.isForecast && it.station == OieStation.TARTU.id }
        )
        assertTrue(everyRow.none { it.value == "99.0" })
        assertEquals(setOf(OieStation.TARTU), result.failedStations)
    }

    @Test
    fun `a successful station still falls back to its own forecast`() = runBlocking {
        val date = "2026-07-20"
        mockOieRepo.dataByStation[OieStation.TARTU] = emptyList()
        mockForecastRepo.snapshotsByLocation["tartu"] = createSnapshot(date, 48, 25.0)

        val result = useCase.forStations(setOf(48), date, date, listOf(OieStation.TARTU))

        val rows = result.perStation[OieStation.TARTU]!!
        assertEquals(1, rows.size)
        assertTrue(rows[0].isForecast)
        assertEquals(OieStation.TARTU.id, rows[0].station)
        assertTrue(result.failedStations.isEmpty())
    }

    @Test
    fun `an empty station set performs no retrieval`() = runBlocking {
        val result = useCase.forStations(setOf(48), "2026-07-20", "2026-07-20", emptyList())

        assertEquals(0, mockOieRepo.totalCalls)
        assertTrue(result.perStation.isEmpty())
        assertTrue(result.failedStations.isEmpty())
    }

    @Test
    fun `every oie station maps to a distinct forecast location`() {
        val locations = OieStation.entries.map { OieForecastLocation.fromStation(it) }
        assertEquals(OieStation.entries.size, locations.toSet().size)
        OieStation.entries.forEach { station ->
            assertEquals(station.id, OieForecastLocation.fromStation(station).mappedStationId)
        }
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
        val dataByStation: MutableMap<OieStation, List<OieMeasurement>> = mutableMapOf()
        val failingStations: MutableSet<OieStation> = mutableSetOf()
        val callsByStation: MutableMap<OieStation, Int> = mutableMapOf()

        val totalCalls: Int get() = callsByStation.values.sum()

        private fun serve(station: OieStation): List<OieMeasurement> {
            callsByStation[station] = (callsByStation[station] ?: 0) + 1
            if (station in failingStations) throw IllegalStateException("network down for ${station.nameEt}")
            return dataByStation[station] ?: data
        }

        override suspend fun getOieData(range: String, station: OieStation) = serve(station)
        override suspend fun getOieDataCustom(indicators: String, range: String, station: OieStation) = serve(station)
        override suspend fun getOieDataForMonth(year: Int, month: Int, station: OieStation) = serve(station)
    }

    class MockForecastRepository : IOieForecastRepository {
        var snapshot: OieForecastSnapshot? = null
        val snapshotsByLocation: MutableMap<String, OieForecastSnapshot> = mutableMapOf()

        override suspend fun getLatestForecast(locationId: String) =
            snapshotsByLocation[locationId] ?: snapshot
    }

    class MockClock : IClock {
        var now: Instant = Instant.now()
        override fun nowInstant() = now
    }
}
