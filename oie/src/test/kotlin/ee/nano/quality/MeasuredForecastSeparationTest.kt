package ee.nano.quality

import ee.nano.domain.enum.ForecastDisposition
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.model.OieForecastSpecies
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.usecase.GetMergedOieDataUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MeasuredForecastSeparationTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `no forecast row is emitted for a location whose measured fetch failed`() = runBlocking {
        val date = "2026-07-20"
        val repo = CountingOieRepository()
        repo.dataByStation[OieStation.TALLINN] = listOf(
            OieMeasurement(
                measured = "$date 12:00:00",
                value = "10.0",
                station = OieStation.TALLINN.id,
                indicator = OieIndicator.BIRCH.id
            )
        )
        repo.failingStations += OieStation.TARTU

        val forecast = KeyedForecastRepository()
        forecast.byLocation[OieForecastLocation.TARTU.locationId] = snapshot(date, OieIndicator.BIRCH.id, 99.0)
        forecast.byLocation[OieForecastLocation.TALLINN.locationId] = snapshot(date, OieIndicator.BIRCH.id, 77.0)

        val result = useCase(repo, forecast).forStations(
            setOf(OieIndicator.BIRCH.id), date, date,
            listOf(OieStation.TALLINN, OieStation.TARTU)
        )

        assertEquals(setOf(OieStation.TARTU), result.failedStations)

        val allRows = result.perStation.values.flatten()
        assertTrue("no rows at all - the assertion would be vacuous", allRows.isNotEmpty())
        assertTrue(
            "a failed location must contribute no row of any kind",
            allRows.none { it.station == OieStation.TARTU.id }
        )
        assertTrue(
            "specifically: no forecast row may stand in for the failed location",
            allRows.none { it.isForecast && it.station == OieStation.TARTU.id }
        )
        assertTrue(
            "the failed location's forecast value must appear nowhere",
            allRows.none { it.value == "99.0" }
        )
    }

    @Test
    fun `each location's rows carry its own station and none is a forecast`() = runBlocking {
        val date = "2026-07-20"
        val repo = CountingOieRepository()
        repo.dataByStation[OieStation.TALLINN] = listOf(
            OieMeasurement(
                measured = "$date 12:00:00",
                value = "10.0",
                station = OieStation.TALLINN.id,
                indicator = OieIndicator.BIRCH.id
            )
        )
        repo.dataByStation[OieStation.TARTU] = listOf(
            OieMeasurement(
                measured = "$date 12:00:00",
                value = "20.0",
                station = OieStation.TARTU.id,
                indicator = OieIndicator.BIRCH.id
            )
        )

        val forecast = KeyedForecastRepository()
        forecast.byLocation[OieForecastLocation.TALLINN.locationId] = snapshot(date, OieIndicator.BIRCH.id, 77.0)
        forecast.byLocation[OieForecastLocation.TARTU.locationId] = snapshot(date, OieIndicator.BIRCH.id, 33.0)

        val result = useCase(repo, forecast).forStations(
            setOf(OieIndicator.BIRCH.id), date, date,
            listOf(OieStation.TALLINN, OieStation.TARTU)
        )

        assertTrue(result.failedStations.isEmpty())

        val tallinn = result.perStation[OieStation.TALLINN].orEmpty()
        val tartu = result.perStation[OieStation.TARTU].orEmpty()
        assertTrue("Tallinn produced no rows - the assertion would be vacuous", tallinn.isNotEmpty())
        assertTrue("Tartu produced no rows - the assertion would be vacuous", tartu.isNotEmpty())

        assertTrue(tallinn.all { it.station == OieStation.TALLINN.id })
        assertTrue(tallinn.all { !it.isForecast })
        assertEquals(listOf("10.0"), tallinn.map { it.value })

        assertTrue(tartu.all { it.station == OieStation.TARTU.id })
        assertTrue(tartu.all { !it.isForecast })
        assertEquals(listOf("20.0"), tartu.map { it.value })

        assertTrue(tartu.none { it.value == "10.0" })
        assertTrue(tallinn.none { it.value == "20.0" })
        assertTrue((tallinn + tartu).none { it.value == "33.0" || it.value == "77.0" })
    }

    @Test
    fun `a location that succeeds with nothing stays empty rather than taking any forecast`() = runBlocking {
        val date = "2026-07-20"
        val repo = CountingOieRepository()
        repo.dataByStation[OieStation.PARNU] = emptyList()
        repo.dataByStation[OieStation.TALLINN] = emptyList()

        val forecast = KeyedForecastRepository()
        forecast.byLocation[OieForecastLocation.PARNU.locationId] = snapshot(date, OieIndicator.BIRCH.id, 55.0)
        forecast.byLocation[OieForecastLocation.TALLINN.locationId] = snapshot(date, OieIndicator.BIRCH.id, 77.0)

        val result = useCase(repo, forecast).forStations(
            setOf(OieIndicator.BIRCH.id), date, date, listOf(OieStation.PARNU, OieStation.TALLINN)
        )

        assertTrue("an empty success is not a failure", result.failedStations.isEmpty())
        assertEquals(emptyList<OieMeasurement>(), result.perStation[OieStation.PARNU])
        assertEquals(emptyList<OieMeasurement>(), result.perStation[OieStation.TALLINN])
        val merged = useCase(repo, forecast)(setOf(OieIndicator.BIRCH.id), date, date, OieStation.PARNU)
        assertEquals(listOf("55.0"), merged.map { it.value })
    }

    @Test
    fun `a single location's measured value still wins over its own forecast`() = runBlocking {
        val date = "2026-07-20"
        val repo = CountingOieRepository()
        repo.dataByStation[OieStation.TALLINN] = listOf(
            OieMeasurement(
                measured = "$date 12:00:00",
                value = "10.0",
                station = OieStation.TALLINN.id,
                indicator = OieIndicator.BIRCH.id
            )
        )
        val forecast = KeyedForecastRepository()
        forecast.byLocation[OieForecastLocation.TALLINN.locationId] = snapshot(date, OieIndicator.BIRCH.id, 99.0)

        val rows = useCase(repo, forecast)(setOf(OieIndicator.BIRCH.id), date, date, OieStation.TALLINN)

        assertEquals(1, rows.size)
        assertEquals("10.0", rows[0].value)
        assertFalse("a measured row must never be flagged as forecast", rows[0].isForecast)
    }

    @Test
    fun `every station maps to its own forecast location so no city reads another's forecast`() {
        val stations = OieStation.entries
        val locations = stations.map { OieForecastLocation.fromStation(it) }

        assertEquals(
            "every station must map to a distinct forecast location",
            stations.size, locations.toSet().size
        )
        stations.forEach { station ->
            assertEquals(
                "station ${station.nameEt} must map to its own forecast location",
                station.id,
                OieForecastLocation.fromStation(station).mappedStationId
            )
        }
        assertEquals(OieStation.DEFAULT, OieStation.fromIdOrDefault(9999))
    }

    private fun useCase(
        repo: IOieRepository,
        forecast: IOieForecastRepository
    ) = GetMergedOieDataUseCase(repo, forecast)

    private class CountingOieRepository : IOieRepository {
        val dataByStation = mutableMapOf<OieStation, List<OieMeasurement>>()
        val failingStations = mutableSetOf<OieStation>()

        private fun serve(station: OieStation): List<OieMeasurement> {
            if (station in failingStations) throw IllegalStateException("network down for ${station.nameEt}")
            return dataByStation[station] ?: emptyList()
        }

        override suspend fun getOieData(range: String, station: OieStation) = serve(station)
        override suspend fun getOieDataCustom(indicators: String, range: String, station: OieStation) = serve(station)
        override suspend fun getOieDataForMonth(year: Int, month: Int, station: OieStation) = serve(station)
    }

    private class KeyedForecastRepository : IOieForecastRepository {
        val byLocation = mutableMapOf<String, OieForecastSnapshot>()
        override suspend fun getLatestForecast(locationId: String) = byLocation[locationId]
    }

    private fun snapshot(date: String, indicatorId: Int, value: Double): OieForecastSnapshot {
        val speciesKey = when (indicatorId) {
            OieIndicator.BIRCH.id -> "BIRCH"
            OieIndicator.ALDER.id -> "ALDER"
            OieIndicator.GRASS.id -> "GRASS"
            else -> "UNKNOWN"
        }
        return OieForecastSnapshot(
            locationId = "any",
            locationName = "Any",
            source = "Open-Meteo",
            runId = "1",
            modelRunAt = date,
            validFrom = date,
            validTo = date,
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
                            trend = null,
                            quality = null,
                            isAvailable = true,
                            disposition = ForecastDisposition.AVAILABLE,
                            visibility = "visible",
                            forecastLabel = "forecast"
                        )
                    )
                )
            )
        )
    }
}
