package ee.nano.data.remote

import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.domain.model.RemoteFetchException
import ee.nano.domain.model.remoteErrorKind
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.virtualTimeAppScope
import ee.nano.util.DateUtils
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class PollenRepositoryTest {

    private val clock = TestClock(Instant.parse("2026-10-07T05:00:00Z"))

    @Test
    fun `default measured fetch uses ohuseire measured pollen indicators only`() = runBlocking {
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
    fun `custom measured fetch keeps selected indicator ids and measured pollen type`() = runBlocking {
        val api = RecordingPollenApiService()
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        repository.getPollenDataCustom("48,49", "01.06.2026,30.06.2026", PollenStation.PARNU)

        assertEquals("48,49", api.lastIndicators)
        assertEquals("01.06.2026,30.06.2026", api.lastRange)
        assertEquals("27", api.lastStations)
        assertEquals("POLLEN", api.lastType)
    }

    @Test
    fun `a range reaching into the live window ends on the station's last real day, not the archive padding`() = runBlocking {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-01")
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenData("08.09.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals(listOf("08.09.2026,23.09.2026", "24.09.2026,07.10.2026"), api.ranges.sorted())
        assertEquals("2026-10-01", rows.maxOf { it.measured.take(10) })
        assertEquals("every real day is kept once", 24, rows.map { it.measured.take(10) }.distinct().size)
        assertTrue("live rows carry their ids", rows.filter { it.measured >= "2026-09-24" }.all { it.id != null })
    }

    @Test
    fun `a range inside the live window is fetched once as asked`() = runBlocking {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-01")
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenData("25.09.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals(listOf("25.09.2026,07.10.2026"), api.ranges)
        assertEquals("2026-10-01", rows.maxOf { it.measured.take(10) })
    }

    @Test
    fun `a historical range is fetched once as asked`() = runBlocking {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-01")
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenDataForMonth(2026, 8, PollenStation.TALLINN)

        assertEquals(listOf("01.08.2026,31.08.2026"), api.ranges)
        assertEquals(31, rows.map { it.measured.take(10) }.distinct().size)
    }

    @Test
    fun `a station silent through the live window loses only the archive's trailing zero days`() = runBlocking {
        val api = OhuseireLikeApi(lastRealDay = "2026-09-10")
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenData("01.09.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals("2026-09-10", rows.maxOf { it.measured.take(10) })
    }

    @Test
    fun `a measured zero day inside the live window is the latest measured day`() = runBlocking {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-01", zeroDays = setOf("2026-10-01"))
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenData("08.09.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals("2026-10-01", rows.maxOf { it.measured.take(10) })
    }

    @Test
    fun `a historical range loses the archive padding after the station's last real day`() = runBlocking {
        val api = OhuseireLikeApi(lastRealDay = "2026-09-10")
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenData("01.09.2026,20.09.2026", PollenStation.TALLINN)

        assertEquals(listOf("01.09.2026,20.09.2026"), api.ranges)
        assertEquals("2026-09-10", rows.maxOf { it.measured.take(10) })
    }

    @Test
    fun `a decimal comma reading is never taken for padding`() = runBlocking {
        val api = OhuseireLikeApi(lastRealDay = "2026-09-10", lastDayValue = "1,5")
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenData("01.09.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals("2026-09-10", rows.maxOf { it.measured.take(10) })
    }

    @Test
    fun `a live call answered in archive form is still cleared of padding`() = runBlocking {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-01", today = "2026-10-09")
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val rows = repository.getPollenData("08.09.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals("2026-10-01", rows.maxOf { it.measured.take(10) })
    }

    @Test
    fun `an api failure in either part reaches the caller`() = runBlocking {
        val repository = PollenRepository(FailingPollenApiService { throw java.io.IOException("ohuseire unreachable") }, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val failure = runCatching { repository.getPollenData("08.09.2026,07.10.2026", PollenStation.TALLINN) }

        assertEquals(RemoteErrorKind.OFFLINE, kindOf(failure.exceptionOrNull()))
    }

    @Test
    fun `an http error status reaches the caller as a server fault`() = runBlocking {
        val repository = PollenRepository(FailingPollenApiService { throw httpError(503) }, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val failure = runCatching { repository.getPollenData("25.09.2026,07.10.2026", PollenStation.TALLINN) }

        assertEquals(RemoteErrorKind.SERVER, kindOf(failure.exceptionOrNull()))
    }

    @Test
    fun `a malformed body in a split fetch reads as a server fault with the parse error as its cause`() = runBlocking {
        val malformed = kotlinx.serialization.SerializationException("not a list")
        val repository = PollenRepository(FailingPollenApiService { throw malformed }, clock, virtualTimeAppScope(), UnconfinedTestDispatcher())

        val failure = runCatching { repository.getPollenData("08.09.2026,07.10.2026", PollenStation.TALLINN) }.exceptionOrNull()

        assertTrue("got ${failure?.cause}", failure?.cause is kotlinx.serialization.SerializationException)
        assertEquals(RemoteErrorKind.SERVER, kindOf(failure))
    }

    @Test
    fun `wire rows become measured domain rows`() = runBlocking {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-01")

        val rows = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher()).getPollenData("25.09.2026,07.10.2026", PollenStation.TALLINN)

        assertTrue(rows.isNotEmpty())
        assertTrue(rows.none { it.isForecast })
    }

    @Test
    fun `a row with no iso day never leaves the repository, a row with no number does`() = runBlocking {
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

        override suspend fun getPollenData(
            indicators: String,
            range: String,
            resolution: String,
            stations: String,
            type: String
        ): List<PollenMeasurementDto> {
            synchronized(ranges) { ranges += range }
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

    private fun httpError(code: Int) = retrofit2.HttpException(
        retrofit2.Response.error<Any>(code, "".toResponseBody(null))
    )

    private fun kindOf(thrown: Throwable?): RemoteErrorKind {
        assertTrue("expected RemoteFetchException, got $thrown", thrown is RemoteFetchException)
        return (thrown as RemoteFetchException).kind
    }
}
