package ee.nano.ui.diary

import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakeOieRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class CalendarMonthGridTest {

    private val may = ShownMonth(YearMonth.of(2026, 5), targetUid = null, station = OieStation.TALLINN)
    private var today = "2026-05-04"
    private val oie = FakeOieRepository(
        listOf(
            OieMeasurement(measured = "2026-05-04 12:00:00", value = "10", station = 23, indicator = 48),
            OieMeasurement(measured = "2026-05-05 12:00:00", value = "3", station = 23, indicator = 48),
        )
    )
    private var monthFetches = 0
    private val countingOie = object : IOieRepository by oie {
        override suspend fun getOieDataForMonth(year: Int, month: Int, station: OieStation): List<OieMeasurement> {
            monthFetches++
            return oie.getOieDataForMonth(year, month, station)
        }
    }
    private val drops = MedicationRecord(id = 3L, name = "Tilgad")
    private val syncedRecord = MedicationRecord(id = 4L, name = "Siirup")
    private var externalEntries = emptyList<MedicationEntry>()

    private val markRanges = mutableListOf<Triple<String, String, String?>>()
    private val dayMarks = FakeDayMarkRepository(
        symptomMarks = listOf(SymptomMark(id = 1L, date = "2026-04-30"), SymptomMark(id = 2L, date = "2026-04-30", targetUid = "child"))
    )
    private val recordingDayMarks = object : IDayMarkRepository by dayMarks {
        override suspend fun getSymptomMarksInRange(startDate: String, endDate: String, targetUid: String?): List<SymptomMark> {
            markRanges += Triple(startDate, endDate, targetUid)
            return dayMarks.getSymptomMarksInRange(startDate, endDate, targetUid)
        }
    }

    private fun grid(
        medications: FakeMedicationRepository = FakeMedicationRepository(records = listOf(drops)),
        oieRepo: IOieRepository = countingOie
    ) = CalendarMonthGrid(
        { today }, FakeDiaryEntryRepository(), FakeSymptomCatalogRepository(), recordingDayMarks, medications, oieRepo,
        monitoredSymptomIds = { emptySet() },
        externalMedicationEntries = { externalEntries },
        externalMedicationRecords = { listOf(syncedRecord) }
    )

    @Test
    fun `a month's pollen is fetched once and then served from the cache by day`() {
        val grid = grid()
        assertTrue("nothing is cached before the month loads", grid.oieForDay("2026-05-04", OieStation.TALLINN).isEmpty())

        runBlocking {
            grid.loadOieForMonth(may)
            grid.loadOieForMonth(may)
        }

        assertEquals(1, monthFetches)
        assertEquals(listOf("10"), grid.oieForDay("2026-05-04", OieStation.TALLINN).map { it.value })
        assertTrue(grid.oieForDay("2026-06-04", OieStation.TALLINN).isEmpty())
    }

    @Test
    fun `each city's month is fetched for that city and cached apart from the others`() {
        val requested = mutableListOf<OieStation>()
        val tartuReading = OieMeasurement(measured = "2026-05-04 12:00:00", value = "77", station = OieStation.TARTU.id, indicator = 48)
        val perCity = object : IOieRepository by oie {
            override suspend fun getOieDataForMonth(year: Int, month: Int, station: OieStation): List<OieMeasurement> {
                requested += station
                return if (station == OieStation.TARTU) listOf(tartuReading) else oie.getOieDataForMonth(year, month, station)
            }
        }
        val grid = grid(oieRepo = perCity)
        val mayInTartu = may.copy(station = OieStation.TARTU)

        val tartu = runBlocking { grid.loadOieForMonth(mayInTartu) }
        runBlocking {
            grid.loadOieForMonth(may)
            grid.loadOieForMonth(mayInTartu)
        }

        assertEquals(listOf("77"), tartu.map { it.value })
        assertEquals("one fetch per city, the second Tartu load is cached", listOf(OieStation.TARTU, OieStation.TALLINN), requested)
        assertEquals(listOf("77"), grid.oieForDay("2026-05-04", OieStation.TARTU).map { it.value })
        assertEquals(listOf("10"), grid.oieForDay("2026-05-04", OieStation.TALLINN).map { it.value })
    }

    @Test
    fun `the month's medication merges local courses with the synced ones that overlap the month`() {
        val local = MedicationEntry(id = 1L, medicationId = 3L, startDate = "2026-05-10")
        val medications = FakeMedicationRepository(records = listOf(drops), entries = listOf(local))
        externalEntries = listOf(
            MedicationEntry(id = 1L, medicationId = 3L, startDate = "2026-05-10"),
            MedicationEntry(id = 2L, medicationId = 4L, startDate = "2026-04-20", endDate = "2026-05-02"),
            MedicationEntry(id = 5L, medicationId = 4L, startDate = "2026-06-01"),
            MedicationEntry(id = 6L, medicationId = 4L, startDate = "2026-03-01", endDate = "2026-04-30"),
        )

        val data = runBlocking { grid(medications).loadMedicationDataForMonth(may) }

        assertEquals("one copy per id, outside courses left out", listOf(1L, 2L), data.entries.map { it.id })
        assertEquals(setOf(3L, 4L), data.records.keys)
    }

    @Test
    fun `the grid pads the month to whole Monday-first weeks`() {
        val days = grid().buildCalendarDays(may, emptyList(), datesWithEntries = setOf("2026-05-04"))

        assertEquals(35, days.size)
        assertEquals(4, days.takeWhile { it.isPadding }.size)
        assertEquals("2026-05-01", days[4].dateStr)
        assertEquals(31, days.count { !it.isPadding })
        assertTrue(days.single { it.dateStr == "2026-05-04" }.hasDiaryEntry)
    }

    @Test
    fun `today is the injected day, not the device clock`() {
        val days = grid().buildCalendarDays(may, emptyList(), datesWithEntries = emptySet())
        assertEquals(listOf("2026-05-04"), days.filter { it.isToday }.map { it.dateStr })

        today = "2026-06-01"
        assertTrue(grid().buildCalendarDays(may, emptyList(), datesWithEntries = emptySet()).none { it.isToday })
    }

    @Test
    fun `February and 30-day months have their real length in the grid and the queries`() {
        val grid = grid()
        val february = ShownMonth(YearMonth.of(2026, 2), targetUid = null, station = OieStation.TALLINN)
        val leapFebruary = ShownMonth(YearMonth.of(2028, 2), targetUid = null, station = OieStation.TALLINN)
        val april = ShownMonth(YearMonth.of(2026, 4), targetUid = "child", station = OieStation.TALLINN)

        assertEquals(28, grid.buildCalendarDays(february, emptyList(), emptySet()).count { !it.isPadding })
        assertEquals(29, grid.buildCalendarDays(leapFebruary, emptyList(), emptySet()).count { !it.isPadding })
        assertEquals("2026-04-30", grid.buildCalendarDays(april, emptyList(), emptySet()).last { !it.isPadding }.dateStr)

        val aprilMarks = runBlocking {
            grid.loadSymptomMarksForMonth(february)
            grid.loadSymptomMarksForMonth(leapFebruary)
            grid.loadSymptomMarksForMonth(april)
        }

        assertEquals(
            listOf(
                Triple("2026-02-01", "2026-02-28", null),
                Triple("2028-02-01", "2028-02-29", null),
                Triple("2026-04-01", "2026-04-30", "child"),
            ),
            markRanges
        )
        assertEquals("the month's last day is inside the range, for the given person only", listOf(2L), aprilMarks.marks.map { it.id })
    }

    @Test
    fun `a failed read falls back to empty, a cancelled load stops and caches nothing`() {
        var oieAnswer: suspend () -> List<OieMeasurement> = { error("offline") }
        val flakyOie = object : IOieRepository by oie {
            override suspend fun getOieDataForMonth(year: Int, month: Int, station: OieStation): List<OieMeasurement> =
                oieAnswer()
        }
        val failedOnce = grid(oieRepo = flakyOie)
        assertTrue(runBlocking { failedOnce.loadOieForMonth(may) }.isEmpty())
        oieAnswer = { oie.getOieDataForMonth(2026, 5, OieStation.DEFAULT) }
        assertEquals("a failure is not cached, so the next load tries again", 2, runBlocking { failedOnce.loadOieForMonth(may) }.size)

        val grid = grid(oieRepo = flakyOie)
        oieAnswer = { awaitCancellation() }
        var resumedAfterCancel = false
        runBlocking {
            val load = launch { grid.loadOieForMonth(may); resumedAfterCancel = true }
            yield()
            load.cancel()
            load.join()
        }
        assertFalse("the cancelled load did not carry on with the fallback", resumedAfterCancel)

        oieAnswer = { oie.getOieDataForMonth(2026, 5, OieStation.DEFAULT) }
        assertEquals("nothing was cached, so the next load fetches", 2, runBlocking { grid.loadOieForMonth(may) }.size)
    }
}
