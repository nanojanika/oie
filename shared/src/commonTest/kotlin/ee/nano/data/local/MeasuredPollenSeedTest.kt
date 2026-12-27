package ee.nano.data.local

import ee.nano.data.remote.HttpStatusException
import ee.nano.data.remote.PollenApiService
import ee.nano.data.remote.PollenMeasurementDto
import ee.nano.data.remote.PollenRepository
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.SavedPollenMeasurement
import ee.nano.domain.model.savedCopyUpTo
import ee.nano.testsupport.PlatformDatabaseTest
import ee.nano.testsupport.RoomSql
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.testDatabaseBuilder
import ee.nano.testsupport.testDatabasePath
import ee.nano.testsupport.testDriver
import ee.nano.testsupport.virtualTimeAppScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class MeasuredPollenSeedTest : PlatformDatabaseTest() {

    private val clock = TestClock(Instant.parse("2026-12-02T08:00:00+02:00"))
    private lateinit var db: DiaryDatabase
    private lateinit var dao: CountingDao

    @BeforeTest
    fun setUp() {
        testDatabasePath(DB_NAME)
        db = DiaryDatabase.buildDatabase(testDatabaseBuilder(DB_NAME), testDriver())
        dao = CountingDao(db.measuredPollenDao())
    }

    @AfterTest
    fun tearDown() {
        db.close()
        testDatabasePath(DB_NAME)
    }

    private fun room() = RoomMeasuredPollenCache(db.measuredPollenDao(), clock)

    private fun seeded(vararg chunks: String) = SeededMeasuredPollenCache(room(), dao, clock, Dispatchers.Unconfined, chunks.toList())

    private suspend fun saved(): List<List<Any?>> =
        RoomSql(db).rows("SELECT station, indicator, date, value, remote_id FROM measured_pollen ORDER BY station, date, indicator")

    @Test
    fun `the seed lines become saved measured values without an Ohuseire id`() = runTest {
        val seed = "2026-05-01,23,48,120\n2026-05-01,23,51,0.3\n2026-05-02,25,48,0"

        seeded(seed).read(PollenStation.TALLINN, listOf(48), "2026-05-01", "2026-05-01")

        assertEquals(
            listOf(
                listOf(23L, 48L, "2026-05-01", "120", null),
                listOf(23L, 51L, "2026-05-01", "0.3", null),
                listOf(25L, 48L, "2026-05-02", "0", null)
            ),
            saved()
        )
    }

    @Test
    fun `a value Ohuseire already returned is never overwritten by the seed`() = runTest {
        room().save(listOf(PollenMeasurement(id = 7, measured = "2026-05-01 01:00:00", value = "118.4", station = 23, indicator = 48)))

        seeded("2026-05-01,23,48,118\n2026-05-02,23,48,40").read(PollenStation.TALLINN, listOf(48), "2026-05-01", "2026-05-02")

        assertEquals(listOf(listOf(23L, 48L, "2026-05-01", "118.4", 7L), listOf(23L, 48L, "2026-05-02", "40", null)), saved())
    }

    @Test
    fun `a later Ohuseire answer replaces a seed value`() = runTest {
        val cache = seeded("2026-05-01,23,48,118")
        cache.read(PollenStation.TALLINN, listOf(48), "2026-05-01", "2026-05-01")

        cache.save(listOf(PollenMeasurement(id = 9, measured = "2026-05-01 01:00:00", value = "118.4", station = 23, indicator = 48)))

        assertEquals(listOf(listOf(23L, 48L, "2026-05-01", "118.4", 9L)), saved())
    }

    @Test
    fun `the seed is added once per app start - whether the saved copy is read or written first`() = runTest {
        val cache = seeded("2026-05-01,23,48,1")

        cache.save(emptyList())
        cache.read(PollenStation.TALLINN, listOf(48), "2026-05-01", "2026-05-01")
        cache.read(PollenStation.TARTU, listOf(48), "2026-05-01", "2026-05-01")

        assertEquals(1, dao.added)
    }

    @Test
    fun `an empty seed - as in every build without measured pollen seed - touches nothing`() = runTest {
        seeded().read(PollenStation.TALLINN, listOf(48), "2026-01-01", "2026-12-31")

        assertEquals(0, dao.added)
        assertEquals(emptyList(), saved())
    }

    @Test
    fun `a line that is not a known station - indicator - day and number is left out`() {
        val rows = MeasuredPollenSeed.parse(
            listOf(
                "2026-05-01,23,48,12\n2026-05-01,24,48,1\n2026-05-01,23,50,1\n2026-02-30,23,48,1",
                "2026-05-01,23,49,-1\n2026-05-01,23,51,abc\n2026-05-01,23,57\n\n 2026-05-02,31,62,7 \n2026-05-01,23,48,13"
            ),
            savedAt = 5L
        )

        assertEquals(
            listOf(
                SavedPollenMeasurement(23, 48, "2026-05-01", "2026-05-01 00:00:00", "12", null, 5L),
                SavedPollenMeasurement(31, 62, "2026-05-02", "2026-05-02 00:00:00", "7", null, 5L)
            ),
            rows
        )
    }

    @Test
    fun `during an Ohuseire outage the seeded days are served as the saved copy of Ohuseire`() = runTest {
        val api = object : PollenApiService {
            override suspend fun getPollenData(
                indicators: String,
                range: String,
                resolution: String,
                stations: String,
                type: String
            ): List<PollenMeasurementDto> = throw HttpStatusException(500)
        }
        val seed = PollenRepository.MEASURED_INDICATORS.split(",").joinToString("\n") { "2026-05-01,23,$it,2" } +
            "\n2026-05-02,23,48,140"
        val repository = PollenRepository(api, clock, virtualTimeAppScope(), UnconfinedTestDispatcher(), seeded(seed))

        val rows = repository.getPollenData("01.05.2026,31.05.2026", PollenStation.TALLINN)

        assertEquals(9, rows.size)
        assertTrue(rows.all { it.fromSavedCopy && !it.isForecast })
        assertEquals("2026-05-02", rows.savedCopyUpTo())
    }

    private class CountingDao(private val dao: MeasuredPollenDao) : MeasuredPollenDao by dao {
        var added = 0
            private set

        override suspend fun addMissingMeasuredPollen(rows: List<SavedPollenMeasurement>): List<Long> {
            added++
            return dao.addMissingMeasuredPollen(rows)
        }
    }

    private companion object {
        const val DB_NAME = "measured-pollen-seed.db"
    }
}
