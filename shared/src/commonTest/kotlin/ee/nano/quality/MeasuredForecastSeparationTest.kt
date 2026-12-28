package ee.nano.quality

import ee.nano.domain.enum.ForecastDisposition
import ee.nano.util.DefaultClock
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenForecastLocation
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.PollenForecastDay
import ee.nano.domain.model.PollenForecastSnapshot
import ee.nano.domain.model.PollenForecastSpecies
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.repository.IPollenForecastRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.usecase.GetMergedPollenDataUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MeasuredForecastSeparationTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `no forecast row is emitted for a location whose measured fetch failed`() = runTest {
        val date = "2026-07-20"
        val repo = CountingPollenRepository()
        repo.dataByStation[PollenStation.TALLINN] = listOf(
            PollenMeasurement(
                measured = "$date 12:00:00",
                value = "10.0",
                station = PollenStation.TALLINN.id,
                indicator = PollenIndicator.BIRCH.id
            )
        )
        repo.failingStations += PollenStation.TARTU

        val forecast = KeyedForecastRepository()
        forecast.byLocation[PollenForecastLocation.TARTU.locationId] = snapshot(date, PollenIndicator.BIRCH.id, 99.0)
        forecast.byLocation[PollenForecastLocation.TALLINN.locationId] = snapshot(date, PollenIndicator.BIRCH.id, 77.0)

        val result = useCase(repo, forecast).forStations(
            setOf(PollenIndicator.BIRCH.id),
            date,
            date,
            listOf(PollenStation.TALLINN, PollenStation.TARTU)
        )

        assertEquals(setOf(PollenStation.TARTU), result.failedStations)

        val allRows = result.perStation.values.flatten()
        assertTrue(allRows.isNotEmpty(), "no rows at all - the assertion would be vacuous")
        assertTrue(
            allRows.none { it.station == PollenStation.TARTU.id },
            "a failed location must contribute no row of any kind"
        )
        assertTrue(
            allRows.none { it.isForecast && it.station == PollenStation.TARTU.id },
            "specifically: no forecast row may stand in for the failed location"
        )
        assertTrue(
            allRows.none { it.value == "99.0" },
            "the failed location's forecast value must appear nowhere"
        )
    }

    @Test
    fun `each location's rows carry its own station and none is a forecast`() = runTest {
        val date = "2026-07-20"
        val repo = CountingPollenRepository()
        repo.dataByStation[PollenStation.TALLINN] = listOf(
            PollenMeasurement(
                measured = "$date 12:00:00",
                value = "10.0",
                station = PollenStation.TALLINN.id,
                indicator = PollenIndicator.BIRCH.id
            )
        )
        repo.dataByStation[PollenStation.TARTU] = listOf(
            PollenMeasurement(
                measured = "$date 12:00:00",
                value = "20.0",
                station = PollenStation.TARTU.id,
                indicator = PollenIndicator.BIRCH.id
            )
        )

        val forecast = KeyedForecastRepository()
        forecast.byLocation[PollenForecastLocation.TALLINN.locationId] = snapshot(date, PollenIndicator.BIRCH.id, 77.0)
        forecast.byLocation[PollenForecastLocation.TARTU.locationId] = snapshot(date, PollenIndicator.BIRCH.id, 33.0)

        val result = useCase(repo, forecast).forStations(
            setOf(PollenIndicator.BIRCH.id),
            date,
            date,
            listOf(PollenStation.TALLINN, PollenStation.TARTU)
        )

        assertTrue(result.failedStations.isEmpty())

        val tallinn = result.perStation[PollenStation.TALLINN].orEmpty()
        val tartu = result.perStation[PollenStation.TARTU].orEmpty()
        assertTrue(tallinn.isNotEmpty(), "Tallinn produced no rows - the assertion would be vacuous")
        assertTrue(tartu.isNotEmpty(), "Tartu produced no rows - the assertion would be vacuous")

        assertTrue(tallinn.all { it.station == PollenStation.TALLINN.id })
        assertTrue(tallinn.all { !it.isForecast })
        assertEquals(listOf("10.0"), tallinn.map { it.value })

        assertTrue(tartu.all { it.station == PollenStation.TARTU.id })
        assertTrue(tartu.all { !it.isForecast })
        assertEquals(listOf("20.0"), tartu.map { it.value })

        assertTrue(tartu.none { it.value == "10.0" })
        assertTrue(tallinn.none { it.value == "20.0" })
        assertTrue((tallinn + tartu).none { it.value == "33.0" || it.value == "77.0" })
    }

    @Test
    fun `a location that succeeds with nothing stays empty rather than taking any forecast`() = runTest {
        val date = "2026-07-20"
        val repo = CountingPollenRepository()
        repo.dataByStation[PollenStation.PARNU] = emptyList()
        repo.dataByStation[PollenStation.TALLINN] = emptyList()

        val forecast = KeyedForecastRepository()
        forecast.byLocation[PollenForecastLocation.PARNU.locationId] = snapshot(date, PollenIndicator.BIRCH.id, 55.0)
        forecast.byLocation[PollenForecastLocation.TALLINN.locationId] = snapshot(date, PollenIndicator.BIRCH.id, 77.0)

        val result = useCase(repo, forecast).forStations(
            setOf(PollenIndicator.BIRCH.id),
            date,
            date,
            listOf(PollenStation.PARNU, PollenStation.TALLINN)
        )

        assertTrue(result.failedStations.isEmpty(), "an empty success is not a failure")
        assertEquals(emptyList<PollenMeasurement>(), result.perStation[PollenStation.PARNU])
        assertEquals(emptyList<PollenMeasurement>(), result.perStation[PollenStation.TALLINN])
        val merged = useCase(repo, forecast)(setOf(PollenIndicator.BIRCH.id), date, date, PollenStation.PARNU)
        assertEquals(listOf("55.0"), merged.map { it.value })
    }

    @Test
    fun `a single location's measured value still wins over its own forecast`() = runTest {
        val date = "2026-07-20"
        val repo = CountingPollenRepository()
        repo.dataByStation[PollenStation.TALLINN] = listOf(
            PollenMeasurement(
                measured = "$date 12:00:00",
                value = "10.0",
                station = PollenStation.TALLINN.id,
                indicator = PollenIndicator.BIRCH.id
            )
        )
        val forecast = KeyedForecastRepository()
        forecast.byLocation[PollenForecastLocation.TALLINN.locationId] = snapshot(date, PollenIndicator.BIRCH.id, 99.0)

        val rows = useCase(repo, forecast)(setOf(PollenIndicator.BIRCH.id), date, date, PollenStation.TALLINN)

        assertEquals(1, rows.size)
        assertEquals("10.0", rows[0].value)
        assertFalse(rows[0].isForecast, "a measured row must never be flagged as forecast")
    }

    @Test
    fun `every station maps to its own forecast location so no city reads another's forecast`() {
        val stations = PollenStation.entries
        val locations = stations.map { PollenForecastLocation.fromStation(it) }

        assertEquals(
            stations.size,
            locations.toSet().size,
            "every station must map to a distinct forecast location"
        )
        stations.forEach { station ->
            assertEquals(
                station.id,
                PollenForecastLocation.fromStation(station).mappedStationId,
                "station ${station.nameEt} must map to its own forecast location"
            )
        }
        assertEquals(PollenStation.DEFAULT, PollenStation.fromIdOrDefault(9999))
    }

    private fun useCase(
        repo: IPollenRepository,
        forecast: IPollenForecastRepository
    ) = GetMergedPollenDataUseCase(repo, forecast, DefaultClock())

    private class CountingPollenRepository : IPollenRepository {
        val dataByStation = mutableMapOf<PollenStation, List<PollenMeasurement>>()
        val failingStations = mutableSetOf<PollenStation>()

        private fun serve(station: PollenStation): List<PollenMeasurement> {
            if (station in failingStations) throw IllegalStateException("network down for ${station.nameEt}")
            return dataByStation[station] ?: emptyList()
        }

        override suspend fun getPollenData(range: String, station: PollenStation) = serve(station)
        override suspend fun getPollenDataCustom(indicators: String, range: String, station: PollenStation) = serve(station)
        override suspend fun getPollenDataForMonth(year: Int, month: Int, station: PollenStation) = serve(station)
    }

    private class KeyedForecastRepository : IPollenForecastRepository {
        val byLocation = mutableMapOf<String, PollenForecastSnapshot>()
        override suspend fun getLatestForecast(locationId: String) = byLocation[locationId]
    }

    private fun snapshot(date: String, indicatorId: Int, value: Double): PollenForecastSnapshot {
        val speciesKey = when (indicatorId) {
            PollenIndicator.BIRCH.id -> "BIRCH"
            PollenIndicator.ALDER.id -> "ALDER"
            PollenIndicator.GRASS.id -> "GRASS"
            else -> "UNKNOWN"
        }
        return PollenForecastSnapshot(
            locationId = "any",
            locationName = "Any",
            source = "Open-Meteo",
            runId = "1",
            modelRunAt = date,
            validFrom = date,
            validTo = date,
            aggregationMethod = "max",
            thresholdVersion = "1",
            coverageStatus = "",
            partial = false,
            speciesDispositions = emptyMap(),
            missingSpecies = emptyList(),
            failedSpecies = emptyList(),
            failedLocations = emptyList(),
            days = listOf(
                PollenForecastDay(
                    date = date,
                    validFrom = null,
                    validTo = null,
                    species = listOf(
                        PollenForecastSpecies(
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
