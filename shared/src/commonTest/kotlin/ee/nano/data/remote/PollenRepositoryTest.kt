package ee.nano.data.remote

import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.domain.model.RemoteFetchException
import ee.nano.domain.model.isSourceServerFailure
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.virtualTimeAppScope
import ee.nano.util.DateUtils
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class PollenRepositoryTest {

    private val clock = TestClock(Instant.parse("2026-10-07T08:00:00+03:00"))

    @Test
    fun `default measured fetch uses ohuseire measured pollen indicators only`() = runTest {
        val api = RecordingPollenApiService()
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        repository.getPollenData("01.06.2026,02.06.2026", PollenStation.TARTU)

        assertEquals("44,47,48,49,51,57,59,62", api.lastIndicators)
        assertEquals("01.06.2026,02.06.2026", api.lastRange)
        assertEquals("*", api.lastResolution)
        assertEquals("25", api.lastStations)
        assertEquals("POLLEN", api.lastType)
    }

    @Test
    fun `custom measured fetch keeps selected indicator ids and measured pollen type`() = runTest {
        val api = RecordingPollenApiService()
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        repository.getPollenDataCustom("48,49", "01.06.2026,30.06.2026", PollenStation.PARNU)

        assertEquals("48,49", api.lastIndicators)
        assertEquals("01.06.2026,30.06.2026", api.lastRange)
        assertEquals("27", api.lastStations)
        assertEquals("POLLEN", api.lastType)
    }

    @Test
    fun `a range reaching into the live window ends on the station's last real day - not the archive padding`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-01")
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenData("08.09.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals(listOf("08.09.2026,23.09.2026", "24.09.2026,07.10.2026"), api.ranges.sorted())
        assertEquals("2026-10-01", rows.maxOf { it.measured.take(10) })
        assertEquals(24, rows.map { it.measured.take(10) }.distinct().size, "every real day is kept once")
        assertTrue(rows.filter { it.measured >= "2026-09-24" }.all { it.id != null }, "live rows carry their ids")
    }

    @Test
    fun `a range inside the live window is fetched once as asked`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-01")
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenData("25.09.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals(listOf("25.09.2026,07.10.2026"), api.ranges)
        assertEquals("2026-10-01", rows.maxOf { it.measured.take(10) })
    }

    @Test
    fun `a historical range is fetched once as asked`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-01")
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenDataForMonth(2026, 8, PollenStation.TALLINN)

        assertEquals(listOf("01.08.2026,31.08.2026"), api.ranges)
        assertEquals(31, rows.map { it.measured.take(10) }.distinct().size)
    }

    @Test
    fun `a month after today is never asked for`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-01")
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenDataForMonth(2027, 1, PollenStation.TALLINN) + repository.getPollenData("08.10.2026,31.10.2026", PollenStation.TALLINN)

        assertEquals(emptyList<String>(), api.ranges)
        assertTrue(rows.isEmpty())
    }

    @Test
    fun `the current month is asked only up to today`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-06")
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenDataForMonth(2026, 10, PollenStation.TALLINN)

        assertEquals(listOf("01.10.2026,07.10.2026"), api.ranges)
        assertEquals("2026-10-06", rows.maxOf { it.measured.take(10) })
    }

    @Test
    fun `a range across the live boundary that ends after today asks its live piece only up to today`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-06")
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        repository.getPollenData("01.09.2026,31.12.2026", PollenStation.TALLINN)

        assertEquals(listOf("01.09.2026,23.09.2026", "24.09.2026,07.10.2026"), api.ranges.sorted())
    }

    @Test
    fun `a month after today is empty and no failure even when ohuseire is unreachable`() = runTest {
        val repository = PollenRepository(
            FailingPollenApiService {
                throw IOException("ohuseire unreachable")
            },
            clock,
            virtualTimeAppScope(),
            UnconfinedTestDispatcher()
        )

        assertEquals(emptyList<Any>(), repository.getPollenDataForMonth(2026, 11, PollenStation.TALLINN))
    }

    @Test
    fun `a station silent through the live window loses only the archive's trailing zero days`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-09-10")
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenData("01.09.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals("2026-09-10", rows.maxOf { it.measured.take(10) })
    }

    @Test
    fun `a measured zero day inside the live window is the latest measured day`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-01", zeroDays = setOf("2026-10-01"))
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenData("08.09.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals("2026-10-01", rows.maxOf { it.measured.take(10) })
    }

    @Test
    fun `a historical range loses the archive padding after the station's last real day`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-09-10")
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenData("01.09.2026,20.09.2026", PollenStation.TALLINN)

        assertEquals(listOf("01.09.2026,20.09.2026"), api.ranges)
        assertEquals("2026-09-10", rows.maxOf { it.measured.take(10) })
    }

    @Test
    fun `a decimal comma reading is never taken for padding`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-09-10", lastDayValue = "1,5")
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenData("01.09.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals("2026-09-10", rows.maxOf { it.measured.take(10) })
    }

    @Test
    fun `a live call answered in archive form is still cleared of padding`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-01", today = "2026-10-09")
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenData("08.09.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals("2026-10-01", rows.maxOf { it.measured.take(10) })
    }

    @Test
    fun `an api failure in either part reaches the caller`() = runTest {
        val repository = PollenRepository(
            FailingPollenApiService {
                throw IOException("ohuseire unreachable")
            },
            clock,
            virtualTimeAppScope(),
            UnconfinedTestDispatcher()
        )

        val failure = runCatching { repository.getPollenData("08.09.2026,07.10.2026", PollenStation.TALLINN) }

        assertEquals(RemoteErrorKind.OFFLINE, kindOf(failure.exceptionOrNull()))
    }

    @Test
    fun `an http error status reaches the caller as a server fault`() = runTest {
        val repository = PollenRepository(FailingPollenApiService { throw HttpStatusException(503) }, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val failure = runCatching { repository.getPollenData("25.09.2026,07.10.2026", PollenStation.TALLINN) }

        assertEquals(RemoteErrorKind.SERVER, kindOf(failure.exceptionOrNull()))
        assertTrue(failure.exceptionOrNull()!!.isSourceServerFailure(), "a 5xx stays readable as the source being down")
    }

    @Test
    fun `an http 4xx status reaches the caller as a server fault that is not the source being down`() = runTest {
        val repository = PollenRepository(FailingPollenApiService { throw HttpStatusException(404) }, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val failure = runCatching { repository.getPollenData("25.09.2026,07.10.2026", PollenStation.TALLINN) }.exceptionOrNull()

        assertEquals(RemoteErrorKind.SERVER, kindOf(failure))
        assertFalse(failure!!.isSourceServerFailure())
    }

    @Test
    fun `a malformed body in a split fetch reads as a server fault with the parse error as its cause`() = runTest {
        val malformed = SerializationException("not a list")
        val repository = PollenRepository(FailingPollenApiService { throw malformed }, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val failure = runCatching { repository.getPollenData("08.09.2026,07.10.2026", PollenStation.TALLINN) }.exceptionOrNull()

        assertTrue(failure?.cause is SerializationException, "got ${failure?.cause}")
        assertEquals(RemoteErrorKind.SERVER, kindOf(failure))
    }

    @Test
    fun `wire rows become measured domain rows`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-01")

        val rows = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher()).getPollenData("25.09.2026,07.10.2026", PollenStation.TALLINN)

        assertTrue(rows.isNotEmpty())
        assertTrue(rows.none { it.isForecast })
    }

    @Test
    fun `a row with no iso day never leaves the repository - a row with no number does`() = runTest {
        val api = FixedRowsApi(
            listOf(
                PollenMeasurementDto(id = 1, measured = "2026-10-01 01:00:00", value = "4", station = 23, indicator = 44),
                PollenMeasurementDto(id = 2, measured = "01.10.2026 01:00:00", value = "9", station = 23, indicator = 47),
                PollenMeasurementDto(id = 3, measured = "2026-10-02 01:00:00", value = "Ei tuvastatud", station = 23, indicator = 44)
            )
        )

        val rows = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher()).getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals(listOf(1, 3), rows.map { it.id })
        assertEquals(listOf(4f, null), rows.map { it.concentration })
        assertEquals(listOf("2026-10-01", "2026-10-02"), rows.map { it.date })
    }

    private class FixedRowsApi(private val rows: List<PollenMeasurementDto>) : PollenApiService {
        override suspend fun getPollenData(
            indicators: String,
            range: String,
            resolution: String,
            stations: String,
            type: String
        ): List<PollenMeasurementDto> = rows
    }

    private class OhuseireLikeApi(
        private val lastRealDay: String,
        private val zeroDays: Set<String> = emptySet(),
        private val lastDayValue: String = "3",
        private val today: String = "2026-10-07"
    ) : PollenApiService {
        val ranges = mutableListOf<String>()
        private val lock = SynchronizedObject()

        override suspend fun getPollenData(
            indicators: String,
            range: String,
            resolution: String,
            stations: String,
            type: String
        ): List<PollenMeasurementDto> {
            synchronized(lock) { ranges += range }
            val (start, end) = range.split(",").map { checkNotNull(DateUtils.displayToIso(it)) { "range bound not dd.MM.yyyy: $it" } }
            val archive = start < DateUtils.addDays(today, -14)
            val ids = indicators.split(",").map { it.toInt() }
            return DateUtils.generateDateSequence(start, end).toList().flatMap { day ->
                val real = day <= lastRealDay
                if (!real && !archive) return@flatMap emptyList()
                ids.mapIndexed { i, indicator ->
                    val value = when {
                        !real || day in zeroDays || indicator != 44 -> "0"
                        day == lastRealDay -> lastDayValue
                        else -> "3"
                    }
                    PollenMeasurementDto(
                        id = if (archive) null else day.hashCode() + i,
                        measured = if (archive) "$day 0${i + 1}:00:00" else "$day 01:00:00",
                        value = value,
                        station = stations.toInt(),
                        indicator = indicator
                    )
                }
            }
        }
    }

    private class FailingPollenApiService(private val failure: () -> Nothing) : PollenApiService {
        override suspend fun getPollenData(
            indicators: String,
            range: String,
            resolution: String,
            stations: String,
            type: String
        ): List<PollenMeasurementDto> = failure()
    }

    private class RecordingPollenApiService : PollenApiService {
        var lastIndicators: String? = null
        var lastRange: String? = null
        var lastResolution: String? = null
        var lastStations: String? = null
        var lastType: String? = null

        override suspend fun getPollenData(
            indicators: String,
            range: String,
            resolution: String,
            stations: String,
            type: String
        ): List<PollenMeasurementDto> {
            lastIndicators = indicators
            lastRange = range
            lastResolution = resolution
            lastStations = stations
            lastType = type
            return emptyList()
        }
    }

    private fun kindOf(thrown: Throwable?): RemoteErrorKind =
        assertIs<RemoteFetchException>(thrown, "expected RemoteFetchException, got $thrown").kind
}
