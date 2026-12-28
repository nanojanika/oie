package ee.nano.domain.usecase

import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.SyncState
import ee.nano.testsupport.FakePollenRepository
import ee.nano.testsupport.LocalRecordsHarness
import ee.nano.testsupport.PlatformDatabaseTest
import ee.nano.ui.diary.CalendarDay
import ee.nano.ui.diary.CalendarMonthGrid
import ee.nano.ui.diary.ShownMonth
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.YearMonth
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OwnRecordsWithoutCloudTest : PlatformDatabaseTest() {

    private val records = LocalRecordsHarness(name = "pollen_diary_no_cloud.db")
    private val june = ShownMonth(YearMonth(2026, 6), targetUid = null, station = PollenStation.DEFAULT)

    @BeforeTest
    fun setUp() = records.open()

    @AfterTest
    fun tearDown() = records.close()

    private fun grid() = CalendarMonthGrid(
        today = { DAY },
        records.diaryEntries,
        records.symptomCatalog,
        records.dayMarks,
        records.medications,
        FakePollenRepository(emptyList()),
        externalMedicationEntries = { emptyList() },
        externalMedicationRecords = { emptyList() }
    )

    private suspend fun calendarDay(date: String): CalendarDay {
        val grid = grid()
        val medication = grid.loadMedicationDataForMonth(june)
        return grid.buildCalendarDays(
            june,
            emptyList(),
            records.diaryEntries.getDatesWithEntries(june.key, null).toSet(),
            medicationEntries = medication.entries,
            medicationRecords = medication.records
        ).single { it.dateStr == date }
    }

    private suspend fun markedDates(): Set<String> = grid().loadSymptomMarksForMonth(june).dates

    @Test
    fun `firebase is off in this test - no user and nothing is sent`() = runTest {
        records.markDay(DAY)
        records.saveEntry(DAY, notes = "nohu")
        val course = records.saveCourse(DAY)
        records.markTaken(course.id, DAY, null, takenByUid = { null }, onCourseCompleted = {})

        assertFalse(records.sync.isAvailable.value)
        assertNull(records.sync.currentUid.value)
        assertEquals(emptyList(), records.sync.calls.filter { it.name.startsWith("upload") || it.name.startsWith("delete") })
    }

    @Test
    fun `a day mark is added - shown in the calendar - kept after a restart and removed again`() = runTest {
        records.markDay(DAY)

        assertEquals(setOf(DAY), markedDates())
        records.reopen()
        assertEquals(setOf(DAY), markedDates())
        assertEquals(SyncState.PENDING, records.dayMarks.getSymptomMarkForDate(DAY, null)?.syncState)

        val removed = records.markDay(DAY)

        assertEquals(DAY, removed?.date)
        assertEquals(emptySet(), markedDates())
        records.reopen()
        assertNull(records.dayMarks.getSymptomMarkForDate(DAY, null))
    }

    @Test
    fun `a diary entry is added - shown in the calendar - edited and kept after a restart`() = runTest {
        records.saveEntry(DAY, notes = "nohu")

        assertTrue(calendarDay(DAY).hasDiaryEntry)
        val first = assertNotNull(records.diaryEntries.getEntryWithRowsForDate(DAY, null)).entry
        assertEquals("nohu", first.notes)

        records.saveEntry(DAY, notes = "nohu ja köha", existing = first)
        records.reopen()

        val stored = records.diaryEntries.getEntriesInRange(june.start, june.end, null)
        assertEquals(listOf(first.id to "nohu ja köha"), stored.map { it.id to it.notes })
        assertEquals(SyncState.PENDING, stored.single().syncState)
        assertTrue(calendarDay(DAY).hasDiaryEntry)
        assertFalse(calendarDay(OTHER_DAY).hasDiaryEntry)
    }

    @Test
    fun `a medication course is added - shown on its days in the calendar and kept after a restart`() = runTest {
        val course = records.saveCourse(DAY, endDate = LAST_DAY)
        records.reopen()

        assertEquals(listOf(course.id), records.medications.getAllMedicationEntriesOwn().map { it.id })
        assertEquals(SyncState.PENDING, records.medications.getMedicationEntry(course.id)?.syncState)
        assertEquals(listOf(course.id), calendarDay(DAY).activeMedications.map { it.entryId })
        assertEquals(listOf(course.id), calendarDay(LAST_DAY).activeMedications.map { it.entryId })
        assertEquals(emptyList(), calendarDay(OTHER_DAY).activeMedications)
    }

    @Test
    fun `a dose marked as taken is stored for its course and day and kept after a restart`() = runTest {
        val course = records.saveCourse(DAY, endDate = LAST_DAY)

        records.markTaken(course.id, DAY, null, takenByUid = { null }, onCourseCompleted = {})
        records.reopen()

        val log = assertNotNull(records.medications.getMedicationTakenLogForDate(course.id, DAY, null))
        assertEquals(SyncState.PENDING, log.syncState)
        assertEquals(listOf(DAY), records.medications.getMedicationTakenLogsInRange(june.start, june.end, null).map { it.date })
        assertNull(records.medications.getMedicationTakenLogForDate(course.id, LAST_DAY, null))
    }

    private companion object {
        const val DAY = "2026-06-15"
        const val LAST_DAY = "2026-06-18"
        const val OTHER_DAY = "2026-06-25"
    }
}
