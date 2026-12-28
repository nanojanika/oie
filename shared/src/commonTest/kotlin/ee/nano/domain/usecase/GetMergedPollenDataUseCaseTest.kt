package ee.nano.domain.usecase

import kotlin.test.assertNull
import ee.nano.domain.model.MeasuredPollenFailure
import ee.nano.domain.model.RemoteFetchException
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.domain.enum.ForecastDisposition
import ee.nano.util.DateUtils
import ee.nano.util.DefaultClock
import ee.nano.testsupport.today
import ee.nano.domain.enum.PollenForecastLocation
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.*
import ee.nano.domain.repository.IPollenForecastRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.testsupport.TestClock
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalAtomicApi::class)
class GetMergedPollenDataUseCaseTest {

    private lateinit var useCase: GetMergedPollenDataUseCase
    private lateinit var mockPollenRepo: MockPollenRepository
    private lateinit var mockForecastRepo: MockForecastRepository

    @BeforeTest
    fun setup() {
        mockPollenRepo = MockPollenRepository()
        mockForecastRepo = MockForecastRepository()
        useCase = GetMergedPollenDataUseCase(mockPollenRepo, mockForecastRepo, clock = DefaultClock())
    }

    @Test
    fun `precedence measured value wins over forecast for same date and indicator`() = runTest {
        val date = "2026-07-20"
        val birchIndicatorId = 48

        mockPollenRepo.data = listOf(
            PollenMeasurement(measured = "$date 12:00:00", value = "10.0", station = 23, indicator = birchIndicatorId)
        )

        mockForecastRepo.snapshot = createSnapshot(date, birchIndicatorId, 20.0)

        val result = useCase(setOf(birchIndicatorId), date, date, PollenStation.TALLINN)

        assertEquals(1, result.size)
        assertEquals("10.0", result[0].value)
        assertFalse(result[0].isForecast)
    }

    @Test
    fun `fallback forecast used when measured data is missing for date up to today`() = runTest {
        val date = "2026-07-20"
        val indicatorId = 48

        mockPollenRepo.data = emptyList()
        mockForecastRepo.snapshot = createSnapshot(date, indicatorId, 25.0)

        val result = useCase(setOf(indicatorId), date, date, PollenStation.TALLINN)

        assertEquals(1, result.size)
        assertEquals("25.0", result[0].value)
        assertTrue(result[0].isForecast)
    }

    private val birch = 48
    private fun day(offset: Int) = DateUtils.addDays(DateUtils.today(), offset)
    private fun measured(date: String, value: String = "10.0") =
        PollenMeasurement(measured = "$date 12:00:00", value = value, station = 23, indicator = birch)
    private fun forecastFor(vararg dates: String) = createSnapshot(dates.first(), birch, 99.0).let { base ->
        base.copy(days = dates.map { date -> base.days.single().copy(date = date) })
    }
    private fun List<PollenMeasurement>.byDate() = associate { it.measured.take(10) to it.isForecast }

    @Test
    fun `a publishing lag is filled from the model after the city's last measurement`() = runTest {
        mockPollenRepo.data = listOf(measured(day(-8)))
        mockForecastRepo.snapshot = forecastFor(*(-8..0).map(::day).toTypedArray())

        val result = useCase(setOf(birch), day(-8), day(0), PollenStation.PARNU).byDate()

        assertEquals(false, result[day(-8)])
        (-7..0).forEach { assertEquals(true, result[day(it)], "day $it is a lag day") }
    }

    @Test
    fun `a missing day before the last measurement stays empty`() = runTest {
        mockPollenRepo.data = listOf(measured(day(-5)), measured(day(-3)))
        mockForecastRepo.snapshot = forecastFor(*(-5..0).map(::day).toTypedArray())

        val result = useCase(setOf(birch), day(-5), day(0), PollenStation.TARTU).byDate()

        assertFalse(day(-4) in result, "mid-period gap must not be model-filled")
        assertEquals(true, result[day(-2)])
    }

    @Test
    fun `a period that ends before a later measurement is not a lag`() = runTest {
        mockPollenRepo.data = listOf(measured(day(-6)), measured(day(-1)))
        mockForecastRepo.snapshot = forecastFor(*(-6..0).map(::day).toTypedArray())

        val result = useCase(setOf(birch), day(-6), day(-3), PollenStation.TARTU).byDate()

        assertEquals(mapOf(day(-6) to false), result)
        assertTrue(
            mockPollenRepo.lastRange.endsWith(
                DateUtils.isoToApiFormat(day(0))
            ),
            "the lookup must run on to today"
        )
    }

    @Test
    fun `a city with no measurement in the window is filled throughout`() = runTest {
        mockPollenRepo.data = emptyList()
        mockForecastRepo.snapshot = forecastFor(*(-3..0).map(::day).toTypedArray())

        val result = useCase(setOf(birch), day(-3), day(0), PollenStation.JOHVI).byDate()

        assertEquals((-3..0).associate { day(it) to true }, result)
    }

    @Test
    fun `a failed measured fetch still model-fills the past days - kept by decision`() = runTest {
        mockPollenRepo.failingStations += PollenStation.TARTU
        mockForecastRepo.snapshot = forecastFor(*(-14..0).map(::day).toTypedArray())

        val result = useCase(setOf(birch), day(-14), day(0), PollenStation.TARTU).byDate()

        assertEquals((-14..0).associate { day(it) to true }, result)
    }

    @Test
    fun `an ohuseire 500 is reported as a source-side failure next to the model-filled rows`() = runTest {
        mockPollenRepo.failingStations += PollenStation.TARTU
        mockPollenRepo.failWith = ohuseire500()
        mockForecastRepo.snapshot = forecastFor(*(-14..0).map(::day).toTypedArray())

        val result = useCase.withMeasuredStatus(setOf(birch), day(-14), day(0), PollenStation.TARTU)

        assertEquals(MeasuredPollenFailure(RemoteErrorKind.SERVER, sourceServer = true), result.measuredFailure)
        assertTrue(result.measurements.isNotEmpty())
        assertTrue(result.measurements.all { it.isForecast })
    }

    @Test
    fun `a measured failure that is not a 5xx is reported without the source-side flag`() = runTest {
        mockPollenRepo.failingStations += PollenStation.TARTU

        val result = useCase.withMeasuredStatus(setOf(birch), day(-1), day(0), PollenStation.TARTU)

        assertEquals(MeasuredPollenFailure(RemoteErrorKind.SERVER, sourceServer = false), result.measuredFailure)
    }

    @Test
    fun `a measured fetch that answers reports no failure`() = runTest {
        val result = useCase.withMeasuredStatus(setOf(birch), day(-1), day(0), PollenStation.TARTU)

        assertNull(result.measuredFailure)
    }

    @Test
    fun `forStations says when a city failed because of an ohuseire 500`() = runTest {
        mockPollenRepo.failingStations += PollenStation.TARTU
        mockPollenRepo.failWith = ohuseire500()

        val failed = useCase.forStations(setOf(birch), day(-1), day(0), listOf(PollenStation.TARTU, PollenStation.TALLINN))

        assertEquals(setOf(PollenStation.TARTU), failed.failedStations)
        assertTrue(failed.sourceServerFailure)

        mockPollenRepo.failWith = null
        assertFalse(useCase.forStations(setOf(birch), day(-1), day(0), listOf(PollenStation.TARTU)).sourceServerFailure)
    }

    private fun ohuseire500() = RemoteFetchException(
        RemoteErrorKind.SERVER,
        "Ohuseire fetch failed",
        RemoteFetchException(RemoteErrorKind.SERVER, "HTTP 500", httpStatus = 500)
    )

    @Test
    fun `the last measurement is the city's - whichever species are selected`() = runTest {
        val grass = 49
        mockPollenRepo.data = listOf(measured(day(-4)), measured(day(-1)))
        mockForecastRepo.snapshot = forecastFor(*(-4..0).map(::day).toTypedArray()).let { snap ->
            snap.copy(days = snap.days.map { d -> d.copy(species = d.species.map { it.copy(speciesKey = "GRASS") }) })
        }

        val result = useCase(setOf(grass), day(-4), day(0), PollenStation.TARTU).byDate()

        assertEquals(mapOf(day(0) to true), result, "only the day after the city's last measurement is model-filled")
        assertTrue(mockPollenRepo.lastIndicators.split(",").size > 1, "every species is looked up")
    }

    @Test
    fun `blank rows and future dates are not measurements`() = runTest {
        mockPollenRepo.data = listOf(measured(day(-4)), measured(day(-2), value = ""), measured(day(2), value = "40"))
        mockForecastRepo.snapshot = forecastFor(*(-4..0).map(::day).toTypedArray())

        val result = useCase(setOf(birch), day(-4), day(0), PollenStation.TALLINN).byDate()

        assertEquals(true, result[day(-3)])
        assertEquals(true, result[day(0)])
    }

    @Test
    fun `a measured zero counts as a measurement`() = runTest {
        mockPollenRepo.data = listOf(measured(day(-5)), measured(day(-2), value = "0"))
        mockForecastRepo.snapshot = forecastFor(*(-5..0).map(::day).toTypedArray())

        val result = useCase(setOf(birch), day(-5), day(0), PollenStation.TALLINN).byDate()

        assertFalse(day(-4) in result)
        assertEquals(false, result[day(-2)])
        assertEquals(true, result[day(-1)])
    }

    @Test
    fun `single station in the set performs exactly one retrieval`() = runTest {
        val date = "2026-07-20"
        mockPollenRepo.dataByStation[PollenStation.TARTU] = listOf(
            PollenMeasurement(measured = "$date 12:00:00", value = "10.0", station = 25, indicator = 48)
        )

        val result = useCase.forStations(setOf(48), date, date, listOf(PollenStation.TARTU))

        assertEquals(1, mockPollenRepo.totalCalls)
        assertEquals(1, mockPollenRepo.callsByStation[PollenStation.TARTU])
        assertEquals(setOf(PollenStation.TARTU), result.perStation.keys)
        assertTrue(result.failedStations.isEmpty())
    }

    @Test
    fun `a station repeated in the input is retrieved once`() = runTest {
        val date = "2026-07-20"
        mockPollenRepo.dataByStation[PollenStation.TARTU] = emptyList()

        val result = useCase.forStations(
            setOf(48),
            date,
            date,
            listOf(PollenStation.TARTU, PollenStation.TARTU, PollenStation.TARTU)
        )

        assertEquals(1, mockPollenRepo.totalCalls)
        assertEquals(setOf(PollenStation.TARTU), result.perStation.keys)
    }

    @Test
    fun `three cities are each retrieved once`() = runTest {
        val date = "2026-07-20"
        val stations = listOf(PollenStation.TALLINN, PollenStation.TARTU, PollenStation.PARNU)
        stations.forEach { station ->
            mockPollenRepo.dataByStation[station] = listOf(
                PollenMeasurement(measured = "$date 12:00:00", value = "${station.id}.0", station = station.id, indicator = 48)
            )
        }

        val result = useCase.forStations(setOf(48), date, date, stations)

        assertEquals(3, mockPollenRepo.totalCalls)
        stations.forEach { assertEquals(1, mockPollenRepo.callsByStation[it]) }
        assertEquals(stations.toSet(), result.perStation.keys)
        assertEquals("23.0", result.perStation[PollenStation.TALLINN]!!.single().value)
        assertEquals("25.0", result.perStation[PollenStation.TARTU]!!.single().value)
    }

    @Test
    fun `one failing station does not prevent the others from completing`() = runTest {
        val date = "2026-07-20"
        mockPollenRepo.dataByStation[PollenStation.TALLINN] = listOf(
            PollenMeasurement(measured = "$date 12:00:00", value = "10.0", station = 23, indicator = 48)
        )
        mockPollenRepo.failingStations += PollenStation.TARTU

        val result = useCase.forStations(
            setOf(48),
            date,
            date,
            listOf(PollenStation.TALLINN, PollenStation.TARTU)
        )

        assertEquals(listOf("10.0"), result.perStation[PollenStation.TALLINN]!!.map { it.value })
        assertEquals(setOf(PollenStation.TARTU), result.failedStations)
        assertFalse(result.perStation.containsKey(PollenStation.TARTU))
    }

    @Test
    fun `the cities are fetched concurrently - not one after another`() = runTest {
        val stations = listOf(PollenStation.TALLINN, PollenStation.TARTU, PollenStation.PARNU)
        val allStarted = CompletableDeferred<Unit>()
        val started = AtomicInt(0)
        val gated = object : IPollenRepository {
            private suspend fun serve(): List<PollenMeasurement> {
                if (started.incrementAndFetch() == stations.size) allStarted.complete(Unit)
                allStarted.await()
                return emptyList()
            }
            override suspend fun getPollenData(range: String, station: PollenStation) = serve()
            override suspend fun getPollenDataCustom(indicators: String, range: String, station: PollenStation) = serve()
            override suspend fun getPollenDataForMonth(year: Int, month: Int, station: PollenStation) = serve()
        }

        val result = withTimeout(5.seconds) {
            GetMergedPollenDataUseCase(gated, mockForecastRepo, clock = DefaultClock()).forStations(setOf(48), "2026-07-20", "2026-07-20", stations)
        }

        assertEquals(stations.toSet(), result.perStation.keys)
        assertTrue(result.failedStations.isEmpty())
    }

    @Test
    fun `cancelling the caller cancels every city fetch and returns no partial result`() = runTest {
        val stations = listOf(PollenStation.TALLINN, PollenStation.TARTU)
        val allSuspended = CompletableDeferred<Unit>()
        val started = AtomicInt(0)
        val cancelledLock = SynchronizedObject()
        val cancelled = mutableSetOf<PollenStation>()
        val hanging = object : IPollenRepository {
            private suspend fun serve(station: PollenStation): List<PollenMeasurement> {
                if (started.incrementAndFetch() == stations.size) allSuspended.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    synchronized(cancelledLock) { cancelled += station }
                }
            }
            override suspend fun getPollenData(range: String, station: PollenStation) = serve(station)
            override suspend fun getPollenDataCustom(indicators: String, range: String, station: PollenStation) = serve(station)
            override suspend fun getPollenDataForMonth(year: Int, month: Int, station: PollenStation) = serve(station)
        }
        var returned = false

        val caller = launch(Dispatchers.Default) {
            GetMergedPollenDataUseCase(hanging, mockForecastRepo, clock = DefaultClock()).forStations(setOf(48), "2026-07-20", "2026-07-20", stations)
            returned = true
        }
        withContext(Dispatchers.Default) { withTimeout(5.seconds) { allSuspended.await() } }
        caller.cancelAndJoin()

        assertTrue(caller.isCancelled)
        assertFalse(returned, "forStations must not return a result after cancellation")
        assertEquals(stations.toSet(), synchronized(cancelledLock) { cancelled.toSet() })
    }

    @Test
    fun `a CancellationException thrown by one city fetch is rethrown - not reported as a failed city`() = runTest {
        val cancelling = object : IPollenRepository {
            private fun serve(station: PollenStation): List<PollenMeasurement> =
                if (station == PollenStation.TARTU) throw CancellationException("inner timeout") else emptyList()
            override suspend fun getPollenData(range: String, station: PollenStation) = serve(station)
            override suspend fun getPollenDataCustom(indicators: String, range: String, station: PollenStation) = serve(station)
            override suspend fun getPollenDataForMonth(year: Int, month: Int, station: PollenStation) = serve(station)
        }

        val thrown = runCatching {
            GetMergedPollenDataUseCase(cancelling, mockForecastRepo, clock = DefaultClock())
                .forStations(setOf(48), "2026-07-20", "2026-07-20", listOf(PollenStation.TALLINN, PollenStation.TARTU))
        }.exceptionOrNull()

        assertTrue(thrown is CancellationException, "expected the cancellation to propagate, got $thrown")
    }

    @Test
    fun `a station that returns no readings is empty not failed`() = runTest {
        val date = "2026-07-20"
        mockPollenRepo.dataByStation[PollenStation.PARNU] = emptyList()

        val result = useCase.forStations(setOf(48), date, date, listOf(PollenStation.PARNU))

        assertTrue(result.failedStations.isEmpty())
        assertTrue(result.perStation.containsKey(PollenStation.PARNU))
        assertTrue(result.perStation[PollenStation.PARNU]!!.isEmpty())
    }

    @Test
    fun `no forecast value is substituted for a failed station`() = runTest {
        val date = "2026-07-20"
        mockPollenRepo.dataByStation[PollenStation.TALLINN] = listOf(
            PollenMeasurement(measured = "$date 12:00:00", value = "10.0", station = 23, indicator = 48)
        )
        mockPollenRepo.failingStations += PollenStation.TARTU
        mockForecastRepo.snapshotsByLocation["tartu"] = createSnapshot(date, 48, 99.0)

        val result = useCase.forStations(
            setOf(48),
            date,
            date,
            listOf(PollenStation.TALLINN, PollenStation.TARTU)
        )

        val everyRow = result.perStation.values.flatten()
        assertTrue(
            everyRow.none { it.isForecast && it.station == PollenStation.TARTU.id },
            "no forecast row may be synthesized for a failed station"
        )
        assertTrue(everyRow.none { it.value == "99.0" })
        assertEquals(setOf(PollenStation.TARTU), result.failedStations)
    }

    @Test
    fun `a successful station gets no forecast fill and the forecast is never asked for`() = runTest {
        val date = "2026-07-20"
        mockPollenRepo.dataByStation[PollenStation.TARTU] = emptyList()
        mockForecastRepo.snapshotsByLocation["tartu"] = createSnapshot(date, 48, 25.0)

        val result = useCase.forStations(setOf(48), date, date, listOf(PollenStation.TARTU))

        assertTrue(result.perStation[PollenStation.TARTU]!!.isEmpty())
        assertTrue(result.failedStations.isEmpty())
        assertEquals(0, mockForecastRepo.calls)
    }

    @Test
    fun `forStations keeps the measured rows the single-station merge keeps`() = runTest {
        val today = "2026-07-20"
        val clock = TestClock(Instant.parse("${today}T09:00:00Z"))
        mockPollenRepo.dataByStation[PollenStation.TARTU] = listOf(
            PollenMeasurement(measured = "2026-07-20 12:00:00", value = "0", station = 25, indicator = 48),
            PollenMeasurement(measured = "2026-07-19 12:00:00", value = "0", station = 25, indicator = 48),
            PollenMeasurement(measured = "2026-07-18 13:00:00", value = "6.0", station = 25, indicator = 48),
            PollenMeasurement(measured = "2026-07-18 12:00:00", value = "7.0", station = 25, indicator = 51),
            PollenMeasurement(measured = "2026-07-18 12:00:00", value = "5.0", station = 25, indicator = 48),
            PollenMeasurement(measured = "2026-07-18 12:00:00", value = "3.0", station = 25, indicator = 49),
            PollenMeasurement(measured = "2026-07-17 12:00:00", value = "1.0", station = 25, indicator = 48)
        )
        val dated = GetMergedPollenDataUseCase(mockPollenRepo, mockForecastRepo, clock)

        val rows = dated.forStations(setOf(48, 51), "2026-07-18", today, listOf(PollenStation.TARTU))
            .perStation.getValue(PollenStation.TARTU)
        val merged = dated(setOf(48, 51), "2026-07-18", today, PollenStation.TARTU)

        assertEquals(
            listOf("5.0" to 48, "7.0" to 51, "0" to 48),
            rows.map { it.value to it.indicator }
        )
        assertEquals(merged.filterNot { it.isForecast }, rows)
    }

    @Test
    fun `an empty station set performs no retrieval`() = runTest {
        val result = useCase.forStations(setOf(48), "2026-07-20", "2026-07-20", emptyList())

        assertEquals(0, mockPollenRepo.totalCalls)
        assertTrue(result.perStation.isEmpty())
        assertTrue(result.failedStations.isEmpty())
    }

    @Test
    fun `every pollen station maps to a distinct forecast location`() {
        val locations = PollenStation.entries.map { PollenForecastLocation.fromStation(it) }
        assertEquals(PollenStation.entries.size, locations.toSet().size)
        PollenStation.entries.forEach { station ->
            assertEquals(station.id, PollenForecastLocation.fromStation(station).mappedStationId)
        }
    }

    private fun createSnapshot(date: String, indicatorId: Int, value: Double): PollenForecastSnapshot {
        val speciesKey = when (indicatorId) {
            48 -> "BIRCH"
            51 -> "ALDER"
            49 -> "GRASS"
            57 -> "MUGWORT"
            else -> "UNKNOWN"
        }
        return PollenForecastSnapshot(
            locationId = "tallinn",
            locationName = "Tallinn",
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

    class MockPollenRepository : IPollenRepository {
        var data: List<PollenMeasurement> = emptyList()
        val dataByStation: MutableMap<PollenStation, List<PollenMeasurement>> = mutableMapOf()
        val failingStations: MutableSet<PollenStation> = mutableSetOf()
        var failWith: Exception? = null
        val callsByStation: MutableMap<PollenStation, Int> = mutableMapOf()
        var lastRange: String = ""
        var lastIndicators: String = ""

        val totalCalls: Int get() = callsByStation.values.sum()

        private fun serve(station: PollenStation): List<PollenMeasurement> {
            callsByStation[station] = (callsByStation[station] ?: 0) + 1
            if (station in failingStations) throw failWith ?: IllegalStateException("network down for ${station.nameEt}")
            return dataByStation[station] ?: data
        }

        override suspend fun getPollenData(range: String, station: PollenStation) = serve(station)
        override suspend fun getPollenDataCustom(indicators: String, range: String, station: PollenStation): List<PollenMeasurement> {
            lastRange = range
            lastIndicators = indicators
            return serve(station)
        }
        override suspend fun getPollenDataForMonth(year: Int, month: Int, station: PollenStation) = serve(station)
    }

    class MockForecastRepository : IPollenForecastRepository {
        var snapshot: PollenForecastSnapshot? = null
        val snapshotsByLocation: MutableMap<String, PollenForecastSnapshot> = mutableMapOf()

        var calls = 0

        override suspend fun getLatestForecast(locationId: String): PollenForecastSnapshot? {
            calls++
            return snapshotsByLocation[locationId] ?: snapshot
        }
    }
}
