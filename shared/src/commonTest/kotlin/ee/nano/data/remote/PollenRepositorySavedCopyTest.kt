package ee.nano.data.remote

import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.RoomMeasuredPollenCache
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.domain.model.RemoteFetchException
import ee.nano.domain.model.remoteErrorKind
import ee.nano.domain.model.savedCopyUpTo
import ee.nano.testsupport.PlatformDatabaseTest
import ee.nano.testsupport.RoomSql
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.testDatabaseBuilder
import ee.nano.testsupport.testDatabasePath
import ee.nano.testsupport.testDriver
import ee.nano.testsupport.virtualTimeAppScope
import ee.nano.util.DateUtils
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class PollenRepositorySavedCopyTest : PlatformDatabaseTest() {

    private val clock = TestClock(Instant.parse("2026-10-07T08:00:00+03:00"))
    private lateinit var db: DiaryDatabase
    private val api = SwitchableApi()

    @BeforeTest
    fun setUp() {
        testDatabasePath(DB_NAME)
        db = DiaryDatabase.buildDatabase(testDatabaseBuilder(DB_NAME), testDriver())
    }

    @AfterTest
    fun tearDown() {
        db.close()
        testDatabasePath(DB_NAME)
    }

    private fun repository() =
        PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher(), RoomMeasuredPollenCache(db.measuredPollenDao(), clock))

    @Test
    fun `every measured value of a successful fetch is saved by station - indicator and date`() = runTest {
        api.rows = listOf(row(1, "2026-10-01", 44, "12"), row(2, "2026-10-01", 47, "Ei tuvastatud"), row(3, "2026-10-02", 44, "5"))

        val rows = repository().getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN)

        assertTrue(rows.none { it.fromSavedCopy }, "a live answer is not marked as the saved copy")
        assertEquals(
            listOf(
                listOf(23L, 44L, "2026-10-01", "12", 1L, clock.nowMillis()),
                listOf(23L, 47L, "2026-10-01", "Ei tuvastatud", 2L, clock.nowMillis()),
                listOf(23L, 44L, "2026-10-02", "5", 3L, clock.nowMillis())
            ),
            RoomSql(db).rows("SELECT station, indicator, date, value, remote_id, saved_at FROM measured_pollen ORDER BY date, indicator")
        )
    }

    @Test
    fun `today's placeholder is not saved so it can never pass for a measured zero later`() = runTest {
        api.rows = listOf(row(1, "2026-10-06", 44, "4"), row(2, "2026-10-07", 44, "0"))

        repository().getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals(listOf(listOf("2026-10-06")), RoomSql(db).rows("SELECT date FROM measured_pollen"))
    }

    @Test
    fun `a 5xx from Ohuseire serves the asked period from the saved copy`() = runTest {
        api.rows = listOf(row(1, "2026-10-01", 44, "12"), row(2, "2026-10-02", 44, "5"), row(3, "2026-10-03", 47, "8"))
        repository().getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN)
        api.failure = { throw HttpStatusException(500) }

        val rows = repository().getPollenDataCustom("44", "02.10.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals(listOf("2026-10-02" to "5"), rows.map { it.date to it.value })
        assertTrue(rows.all { it.fromSavedCopy && !it.isForecast })
        assertEquals("2026-10-02", rows.savedCopyUpTo())
    }

    @Test
    fun `an offline fetch serves the saved copy - also for the archive part of a split range`() = runTest {
        api.rows = listOf(row(null, "2026-09-10", 44, "3"), row(7, "2026-10-01", 44, "9"))
        repository().getPollenData("08.09.2026,07.10.2026", PollenStation.TALLINN)
        api.failure = { throw IOException("no route to host") }

        val rows = repository().getPollenData("08.09.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals(listOf("2026-09-10", "2026-10-01"), rows.map { it.date }.distinct().sorted())
        assertEquals("2026-10-01", rows.savedCopyUpTo())
    }

    @Test
    fun `an offline fetch serves the saved older days when nothing is saved for the last two weeks`() = runTest {
        api.rows = listOf(row(null, "2026-09-10", 44, "3"))
        repository().getPollenData("08.09.2026,20.09.2026", PollenStation.TALLINN)
        api.failure = { throw IOException("no route to host") }

        val rows = repository().getPollenData("08.09.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals(listOf("2026-09-10" to "3"), rows.map { it.date to it.value })
        assertEquals("2026-09-10", rows.savedCopyUpTo())
    }

    @Test
    fun `an offline fetch serves the saved last two weeks when no older day is saved`() = runTest {
        api.rows = listOf(row(7, "2026-10-01", 44, "9"))
        repository().getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN)
        api.failure = { throw IOException("no route to host") }

        val rows = repository().getPollenData("08.09.2026,07.10.2026", PollenStation.TALLINN)

        assertEquals(listOf("2026-10-01" to "9"), rows.map { it.date to it.value })
    }

    @Test
    fun `a split range fails when one part fails and the other part is not a saved copy`() = runTest {
        api.rows = listOf(row(null, "2026-09-10", 44, "3"))
        api.failsForRangeEnding = "07.10.2026"
        api.partFailure = { throw IOException("connection reset") }

        assertFailsWith<RemoteFetchException> { repository().getPollenData("08.09.2026,07.10.2026", PollenStation.TALLINN) }
    }

    @Test
    fun `a failure with nothing saved for the period still reaches the caller`() = runTest {
        api.failure = { throw HttpStatusException(500) }

        val failure = assertFailsWith<RemoteFetchException> { repository().getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN) }

        assertEquals(RemoteErrorKind.SERVER, failure.remoteErrorKind())
    }

    @Test
    fun `the saved copy of one station is never served for another`() = runTest {
        api.rows = listOf(row(1, "2026-10-01", 44, "12"))
        repository().getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN)
        api.failure = { throw IOException("offline") }

        assertFailsWith<RemoteFetchException> { repository().getPollenData("01.10.2026,07.10.2026", PollenStation.TARTU) }
    }

    @Test
    fun `fresh data replaces the saved rows of the same station - indicator and date`() = runTest {
        api.rows = listOf(row(1, "2026-10-01", 44, "12"), row(2, "2026-10-02", 44, "5"))
        repository().getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN)
        clock.now += 1.minutes
        api.rows = listOf(row(1, "2026-10-01", 44, "14"))

        val live = repository().getPollenDataFresh("01.10.2026,07.10.2026", PollenStation.TALLINN)

        assertNull(live.savedCopyUpTo())
        assertEquals(
            listOf(listOf("2026-10-01", "14", clock.nowMillis()), listOf("2026-10-02", "5", clock.nowMillis() - 60_000)),
            RoomSql(db).rows("SELECT date, value, saved_at FROM measured_pollen ORDER BY date")
        )
        api.failure = { throw HttpStatusException(503) }
        assertEquals(
            listOf("14", "5"),
            repository().getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN).map { it.value }
        )
    }

    private fun row(id: Int?, day: String, indicator: Int, value: String) =
        PollenMeasurementDto(id = id, measured = "$day 01:00:00", value = value, station = 23, indicator = indicator)

    private class SwitchableApi : PollenApiService {
        var rows: List<PollenMeasurementDto> = emptyList()
        var failure: (() -> Nothing)? = null
        var failsForRangeEnding: String? = null
        var partFailure: (() -> Nothing)? = null

        override suspend fun getPollenData(
            indicators: String,
            range: String,
            resolution: String,
            stations: String,
            type: String
        ): List<PollenMeasurementDto> {
            failure?.invoke()
            if (failsForRangeEnding?.let(range::endsWith) == true) partFailure?.invoke()
            val ids = indicators.split(",").map { it.toInt() }.toSet()
            val (start, end) = range.split(",").map { checkNotNull(DateUtils.displayToIso(it)) }
            return rows.filter { it.station == stations.toInt() && it.indicator in ids && it.measured.take(10) in start..end }
        }
    }

    private companion object {
        const val DB_NAME = "saved-pollen-copy.db"
    }
}
