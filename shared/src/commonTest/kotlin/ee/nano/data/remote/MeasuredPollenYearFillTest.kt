package ee.nano.data.remote

import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.KeyValueYearFillLedger
import ee.nano.data.local.MeasuredPollenYearFillSetup
import ee.nano.data.local.RecordedPollenStations
import ee.nano.data.local.RoomMeasuredPollenCache
import ee.nano.data.local.SeededMeasuredPollenCache
import ee.nano.data.local.YearFillMark
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.RemoteFetchException
import ee.nano.domain.model.savedCopyUpTo
import ee.nano.testsupport.FakeKeyValueStore
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.PlatformDatabaseTest
import ee.nano.testsupport.RoomSql
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.testDatabaseBuilder
import ee.nano.testsupport.testDatabasePath
import ee.nano.testsupport.testDriver
import ee.nano.testsupport.virtualTimeAppScope
import ee.nano.util.DateUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class MeasuredPollenYearFillTest : PlatformDatabaseTest() {

    private val clock = TestClock(Instant.parse("2026-10-07T08:00:00+03:00"))
    private lateinit var db: DiaryDatabase
    private val api = RecordingApi(clock)
    private val prefs = FakeKeyValueStore()
    private lateinit var appScope: CoroutineScope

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

    private fun TestScope.repository(
        selected: PollenStation = PollenStation.TALLINN,
        everyStation: Boolean = false,
        seed: List<String> = emptyList()
    ): PollenRepository {
        appScope = virtualTimeAppScope(testScheduler)
        val room = RoomMeasuredPollenCache(db.measuredPollenDao(), clock)
        val savedCopy = SeededMeasuredPollenCache(room, db.measuredPollenDao(), clock, Dispatchers.Unconfined, seed)
        val setup = MeasuredPollenYearFillSetup(
            savedCopy,
            RecordedPollenStations(db.diaryDao(), FakeUserProfileRepository(selected)),
            KeyValueYearFillLedger(prefs),
            everyStation
        )
        return PollenRepository(api, clock, appScope, UnconfinedTestDispatcher(testScheduler), savedCopy, setup)
    }

    private suspend fun settle() {
        while (true) {
            val running = appScope.coroutineContext.job.children.toList()
            if (running.isEmpty()) return
            running.joinAll()
        }
    }

    private suspend fun savedSpan(station: PollenStation): List<Any?> =
        RoomSql(db).rows(
            "SELECT COUNT(*), COUNT(DISTINCT date), MIN(date), MAX(date) FROM measured_pollen WHERE station = ?", station.id
        ).single()

    @Test
    fun `an Ohuseire answer saves the year of the selected station from 1 January in one archive and one live request`() = runTest {
        val repository = repository()

        repository.getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN)
        settle()

        assertEquals(
            listOf(ASKED_BY_THE_SCREEN, setOf("01.01.2026,23.09.2026", "24.09.2026,07.10.2026")),
            listOf(api.calls.first(), api.calls.drop(1).toSet())
        )
        assertEquals(listOf(279L * INDICATORS, 279L, "2026-01-01", "2026-10-06"), savedSpan(PollenStation.TALLINN))
    }

    @Test
    fun `only the days missing from the saved copy are asked for`() = runTest {
        RoomMeasuredPollenCache(db.measuredPollenDao(), clock).save(api.rowsFor(PollenStation.TALLINN, "2026-01-01", "2026-03-31"))
        val repository = repository()

        repository.getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN)
        settle()

        assertEquals(setOf("01.04.2026,23.09.2026", "24.09.2026,07.10.2026"), api.calls.drop(1).toSet())
    }

    @Test
    fun `the next day asks only for the recent days - days Ohuseire never published are not asked again`() = runTest {
        api.published = { day -> day >= "2026-03-01" }
        val repository = repository()
        repository.getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN)
        settle()
        clock.now += 1.days
        api.calls.clear()

        repository.getPollenData("02.10.2026,08.10.2026", PollenStation.TALLINN)
        settle()

        assertEquals(listOf("02.10.2026,08.10.2026", "08.10.2026,08.10.2026"), api.calls)
    }

    @Test
    fun `an empty answer from Ohuseire settles no day - the next day asks for the whole year again`() = runTest {
        api.published = { false }
        val repository = repository()
        repository.getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN)
        settle()
        clock.now += 1.days
        api.calls.clear()
        api.published = { true }

        repository.getPollenData("02.10.2026,08.10.2026", PollenStation.TALLINN)
        settle()

        assertEquals(
            setOf("01.01.2026,24.09.2026", "25.09.2026,08.10.2026"),
            api.calls.drop(1).toSet()
        )
        assertEquals(listOf(280L * INDICATORS, 280L, "2026-01-01", "2026-10-07"), savedSpan(PollenStation.TALLINN))
    }

    @Test
    fun `the year is filled at most once a day per station`() = runTest {
        val repository = repository()
        repository.getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN)
        settle()
        clock.now += 2.hours
        api.calls.clear()

        repository.getPollenData("01.09.2026,30.09.2026", PollenStation.TALLINN)
        repository.getPollenDataFresh("01.10.2026,07.10.2026", PollenStation.TALLINN)
        settle()

        assertEquals(
            listOf("01.09.2026,23.09.2026", "01.10.2026,07.10.2026", "24.09.2026,07.10.2026"),
            api.calls.sorted(),
            "only the screen's own requests reach Ohuseire"
        )
    }

    @Test
    fun `nothing is asked while offline - and nothing is marked as done`() = runTest {
        api.failure = { throw IOException("no route to host") }
        val repository = repository()

        assertFailsWith<RemoteFetchException> { repository.getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN) }
        settle()

        assertEquals(listOf(ASKED_BY_THE_SCREEN), api.calls)
        assertTrue(prefs.all().keys.none { it.startsWith(KeyValueYearFillLedger.KEY_PREFIX) })
    }

    @Test
    fun `a failed fill is silent - is not retried in a loop - and is tried again after the pause`() = runTest {
        api.failure = { range -> if (range.startsWith("01.01.2026")) throw HttpStatusException(500) }
        val repository = repository()

        val rows = repository.getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN)
        settle()

        assertEquals(6 * INDICATORS, rows.size, "the screen still gets its answer")
        assertEquals(listOf(6L * INDICATORS, 6L, "2026-10-01", "2026-10-06"), savedSpan(PollenStation.TALLINN))
        assertTrue(prefs.all().keys.none { it.startsWith(KeyValueYearFillLedger.KEY_PREFIX) })

        clock.now += 10.minutes
        api.calls.clear()
        repository.getPollenDataFresh("01.10.2026,07.10.2026", PollenStation.TALLINN)
        settle()
        assertEquals(listOf(ASKED_BY_THE_SCREEN), api.calls, "no new attempt within the pause")

        clock.now += 1.hours
        api.failure = null
        repository.getPollenDataFresh("01.10.2026,07.10.2026", PollenStation.TALLINN)
        settle()
        assertEquals(listOf(279L * INDICATORS, 279L, "2026-01-01", "2026-10-06"), savedSpan(PollenStation.TALLINN))
    }

    @Test
    fun `every station on the records is filled besides the selected one - from the year of the oldest record`() = runTest {
        val sql = RoomSql(db)
        sql.execSQL(
            "INSERT INTO diary_entries (date, time_slot, overall_severity, notes, created_at, station_id) VALUES ('2026-05-02', 'MORNING', 2, '', 0, ?)",
            PollenStation.TARTU.id
        )
        sql.execSQL(
            "INSERT INTO symptom_marks (date, notes, created_at, station_id) VALUES ('2026-06-01', '', 0, ?)", PollenStation.PARNU.id
        )
        sql.execSQL(
            "INSERT INTO quick_marks (date, time_slot, icon, created_at, station_id) VALUES ('2026-07-15', 'EVENING', 'sneeze', 0, ?)",
            PollenStation.JOHVI.id
        )
        sql.execSQL(
            "INSERT INTO quick_marks (date, time_slot, icon, created_at, station_id) VALUES ('2025-12-30', 'EVENING', 'sneeze', 0, ?)",
            PollenStation.KURESSAARE.id
        )
        val repository = repository(selected = PollenStation.TALLINN)

        repository.getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN)
        settle()

        PollenStation.entries.forEach { station ->
            assertEquals(listOf((365L + 279L) * INDICATORS, 365L + 279L, "2025-01-01", "2026-10-06"), savedSpan(station), station.name)
        }
    }

    @Test
    fun `with every station on - all five stations are filled - the stations in use first`() = runTest {
        val repository = repository(selected = PollenStation.PARNU, everyStation = true)

        repository.getPollenData(ASKED_BY_THE_SCREEN, PollenStation.PARNU)
        settle()

        PollenStation.entries.forEach { station ->
            assertEquals(listOf(279L * INDICATORS, 279L, "2026-01-01", "2026-10-06"), savedSpan(station), station.name)
        }
        assertEquals(listOf("27", "23", "25", "29", "31"), api.asked.drop(1).map { it.first }.distinct())
    }

    @Test
    fun `with every station on - seeded days of Tallinn are not asked again and the other stations get their whole year`() = runTest {
        val seed = generateSequence("2026-01-01") { DateUtils.nextDay(it) }.takeWhile { it <= "2026-09-23" }
            .flatMap { day -> MEASURED.map { "$day,23,$it,5" } }
            .joinToString("\n")
        val repository = repository(everyStation = true, seed = listOf(seed))

        repository.getPollenData(ASKED_BY_THE_SCREEN, PollenStation.TALLINN)
        settle()

        val background = api.asked.drop(1).groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
        assertEquals(setOf("24.09.2026,07.10.2026"), background["23"])
        listOf("25", "27", "29", "31").forEach { station ->
            assertEquals(setOf("01.01.2026,23.09.2026", "24.09.2026,07.10.2026"), background[station], station)
        }
        assertEquals(listOf(279L * INDICATORS, 279L, "2026-01-01", "2026-10-06"), savedSpan(PollenStation.TALLINN))
    }

    private suspend fun recordOn(day: String, station: PollenStation = PollenStation.TALLINN) = RoomSql(db).execSQL(
        "INSERT INTO diary_entries (date, time_slot, overall_severity, notes, created_at, station_id) VALUES (?, 'MORNING', 2, '', 0, ?)",
        day,
        station.id
    )

    private fun background(): Set<String> = api.calls.drop(1).toSet()

    @Test
    fun `the fill starts on 1 January of the year of the oldest record - one request per calendar year`() = runTest {
        recordOn("2025-06-01")
        val repository = repository()

        repository.getPollenData(ASKED_BY_THE_SCREEN, PollenStation.TALLINN)
        settle()

        assertEquals(setOf("01.01.2025,31.12.2025", "01.01.2026,23.09.2026", "24.09.2026,07.10.2026"), background())
        assertEquals(listOf((365L + 279L) * INDICATORS, 365L + 279L, "2025-01-01", "2026-10-06"), savedSpan(PollenStation.TALLINN))
    }

    @Test
    fun `with no records the fill starts on 1 January of this year`() = runTest {
        val repository = repository()

        repository.getPollenData(ASKED_BY_THE_SCREEN, PollenStation.TALLINN)
        settle()

        assertEquals(setOf("01.01.2026,23.09.2026", "24.09.2026,07.10.2026"), background())
    }

    @Test
    fun `after New Year the days of last year still missing are asked for - and the next day only the recent ones`() = runTest {
        clock.now = Instant.parse("2027-01-02T08:00:00+02:00")
        recordOn("2026-05-02")
        val repository = repository()

        repository.getPollenData("02.01.2027,02.01.2027", PollenStation.TALLINN)
        settle()

        assertEquals(
            setOf("01.01.2026,19.12.2026", "20.12.2026,02.01.2027", "01.01.2027,02.01.2027"),
            background(),
            "last year in its own archive request, the live window up to today, this year in its own request"
        )
        assertEquals(listOf(366L * INDICATORS, 366L, "2026-01-01", "2027-01-01"), savedSpan(PollenStation.TALLINN))

        clock.now += 1.days
        api.calls.clear()
        repository.getPollenData("03.01.2027,03.01.2027", PollenStation.TALLINN)
        settle()

        assertTrue(background().none { it.startsWith("01.01.2026") }, "the settled days of last year are not asked again: ${background()}")
        assertEquals(listOf(367L * INDICATORS, 367L, "2026-01-01", "2027-01-02"), savedSpan(PollenStation.TALLINN))
    }

    @Test
    fun `a record added later in an earlier year fills that year too`() = runTest {
        recordOn("2026-05-02")
        val repository = repository()
        repository.getPollenData(ASKED_BY_THE_SCREEN, PollenStation.TALLINN)
        settle()
        recordOn("2025-11-20")
        clock.now += 1.days
        api.calls.clear()

        repository.getPollenData("02.10.2026,08.10.2026", PollenStation.TALLINN)
        settle()

        assertTrue("01.01.2025,31.12.2025" in background(), background().toString())
        assertEquals(listOf((365L + 280L) * INDICATORS, 365L + 280L, "2025-01-01", "2026-10-07"), savedSpan(PollenStation.TALLINN))
    }

    @Test
    fun `a ledger mark written before the start day was kept counts from 1 January of its fill year`() {
        prefs.edit { putString(KeyValueYearFillLedger.KEY_PREFIX + PollenStation.TALLINN.id, "2026-10-06|2026-09-22") }

        assertEquals(YearFillMark("2026-10-06", "2026-09-22", "2026-01-01"), KeyValueYearFillLedger(prefs).read(PollenStation.TALLINN))
    }

    @Test
    fun `during an Ohuseire outage the saved year serves a period that was never opened`() = runTest {
        val repository = repository()
        repository.getPollenData("01.10.2026,07.10.2026", PollenStation.TALLINN)
        settle()
        api.failure = { throw HttpStatusException(500) }

        val march = repository.getPollenData("01.03.2026,31.03.2026", PollenStation.TALLINN)

        assertEquals(31 * INDICATORS, march.size)
        assertTrue(march.all { it.fromSavedCopy && !it.isForecast })
        assertEquals("2026-03-31", march.savedCopyUpTo())
    }

    private class RecordingApi(private val clock: TestClock) : PollenApiService {
        val calls = mutableListOf<String>()
        val asked = mutableListOf<Pair<String, String>>()
        var failure: ((range: String) -> Unit)? = null
        var published: (day: String) -> Boolean = { true }
        private var nextId = 1

        override suspend fun getPollenData(
            indicators: String,
            range: String,
            resolution: String,
            stations: String,
            type: String
        ): List<PollenMeasurementDto> {
            calls += range
            asked += stations to range
            failure?.invoke(range)
            val (start, end) = range.split(",").map { checkNotNull(DateUtils.displayToIso(it)) }
            val ids = indicators.split(",").map { it.toInt() }
            return days(start, end).flatMap { day -> ids.map { dto(day, stations.toInt(), it) } }
        }

        fun rowsFor(station: PollenStation, start: String, end: String) =
            days(start, end).flatMap { day -> MEASURED.map { checkNotNull(dto(day, station.id, it).toDomain()) } }

        private fun days(start: String, end: String): List<String> {
            val today = DateUtils.today(clock)
            return generateSequence(start) { DateUtils.nextDay(it) }.takeWhile { it <= end }.filter { it < today && published(it) }.toList()
        }

        private fun dto(day: String, station: Int, indicator: Int): PollenMeasurementDto {
            val liveStart = DateUtils.addDays(DateUtils.today(clock), -(PollenRepository.LIVE_WINDOW_DAYS - 1))
            return PollenMeasurementDto(
                id = if (day >= liveStart) nextId++ else null,
                measured = "$day 01:00:00",
                value = "3",
                station = station,
                indicator = indicator
            )
        }
    }

    private companion object {
        const val DB_NAME = "measured-pollen-year-fill.db"
        const val ASKED_BY_THE_SCREEN = "01.10.2026,07.10.2026"
        val MEASURED = PollenRepository.MEASURED_INDICATORS.split(",").map { it.toInt() }
        val INDICATORS = MEASURED.size
    }
}
