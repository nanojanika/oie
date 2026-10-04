package ee.nano.ui.diary

import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.repository.IOieRepository
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakeOieRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarMonthGridTest {

    private val session = CalendarSession(reloadCalendar = {}).apply { navigateToMonth(2026, 5) }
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

    private fun grid(medications: FakeMedicationRepository = FakeMedicationRepository(records = listOf(drops))) = CalendarMonthGrid(
        session, FakeDiaryEntryRepository(), FakeSymptomCatalogRepository(), FakeDayMarkRepository(), medications, countingOie,
        monitoredSymptomIds = { emptySet() },
        externalMedicationEntries = { externalEntries },
        externalMedicationRecords = { listOf(syncedRecord) }
    )

    @Test
    fun `a month's pollen is fetched once and then served from the cache by day`() {
        val grid = grid()
        assertTrue("nothing is cached before the month loads", grid.oieForDay("2026-05-04").isEmpty())

        runBlocking {
            grid.loadOieForMonth("2026-05")
            grid.loadOieForMonth("2026-05")
        }

        assertEquals(1, monthFetches)
        assertEquals(listOf("10"), grid.oieForDay("2026-05-04").map { it.value })
        assertTrue(grid.oieForDay("2026-06-04").isEmpty())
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

        val data = runBlocking { grid(medications).loadMedicationDataForMonth("2026-05") }

        assertEquals("one copy per id, outside courses left out", listOf(1L, 2L), data.entries.map { it.id })
        assertEquals(setOf(3L, 4L), data.records.keys)
    }

    @Test
    fun `the grid pads the month to whole Monday-first weeks`() {
        val days = grid().buildCalendarDays(emptyList(), datesWithEntries = setOf("2026-05-04"))

        assertEquals(35, days.size)
        assertEquals(4, days.takeWhile { it.isPadding }.size)
        assertEquals("2026-05-01", days[4].dateStr)
        assertEquals(31, days.count { !it.isPadding })
        assertTrue(days.single { it.dateStr == "2026-05-04" }.hasDiaryEntry)
    }
}
