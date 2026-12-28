package ee.nano.ui.diary

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.canMarkTakenOn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TakenLogFollowsScheduleTest {

    @Test
    fun `select all marks only every third day`() {
        val course = course("2026-10-01", null, ReminderType.DAYS, interval = 3)
        assertEquals(
            (1..31 step 3).map(::oct),
            selectAllDates(course, october(), range("2026-10-01", "2026-10-31"), emptySet(), AFTER_OCTOBER)
        )
    }

    @Test
    fun `select all marks only the listed weekdays inside the course`() {
        val course = course("2026-10-05", "2026-10-18", ReminderType.WEEKLY, weekdays = "1,4")
        assertEquals(
            listOf(5, 8, 12, 15).map(::oct),
            selectAllDates(course, october(), range("2026-10-05", "2026-10-18"), emptySet(), AFTER_OCTOBER)
        )
    }

    @Test
    fun `select all skips days already taken and padding cells`() {
        val course = course("2026-10-01", null, ReminderType.DAYS, interval = 3)
        val days = listOf(CalendarDay(isPadding = true), CalendarDay(isPadding = true)) + october()
        assertEquals(
            listOf(1, 7).map(::oct),
            selectAllDates(course, days, range("2026-10-01", "2026-10-09"), setOf(oct(4)), AFTER_OCTOBER)
        )
    }

    @Test
    fun `chosen weekdays mark only those weekdays`() {
        val course = course("2026-10-01", null, ReminderType.WEEKDAYS, weekdays = "6,7")
        assertEquals(
            listOf(3, 4, 10, 11, 17, 18, 24, 25, 31).map(::oct),
            selectAllDates(course, october(), range("2026-10-01", "2026-10-31"), emptySet(), AFTER_OCTOBER)
        )
    }

    @Test
    fun `the interval counts from the course start, not the month start`() {
        val course = course("2026-09-29", "2026-10-10", ReminderType.DAYS, interval = 3)
        assertEquals(
            listOf(2, 5, 8).map(::oct),
            selectAllDates(course, october(), range("2026-10-01", "2026-10-10"), emptySet(), AFTER_OCTOBER)
        )
    }

    @Test
    fun `a daily course still marks every day of the range`() {
        val course = course("2026-10-10", "2026-10-12", ReminderType.DAYS, interval = 1)
        assertEquals(
            listOf(10, 11, 12).map(::oct),
            selectAllDates(course, october(), range("2026-10-10", "2026-10-12"), emptySet(), AFTER_OCTOBER)
        )
    }

    @Test
    fun `a course whose start is not a day marks nothing`() {
        val course = course("8.10.2026", null, ReminderType.DAYS, interval = 1)
        assertEquals(emptyList<String>(), selectAllDates(course, october(), range("2026-10-01", "2026-10-31"), emptySet(), AFTER_OCTOBER))
    }

    @Test
    fun `mark is offered only on a scheduled day, a taken off day keeps its line`() {
        assertTrue(showsTakenRow(MedicationStatus.ACTIVE, isTaken = false, readOnly = false, scheduled = true))
        assertFalse(showsTakenRow(MedicationStatus.ACTIVE, isTaken = false, readOnly = false, scheduled = false))
        assertTrue(showsTakenRow(MedicationStatus.ACTIVE, isTaken = true, readOnly = false, scheduled = false))
        assertTrue(showsTakenRow(MedicationStatus.ACTIVE, isTaken = true, readOnly = true, scheduled = false))
        assertFalse(showsTakenRow(MedicationStatus.ACTIVE, isTaken = false, readOnly = true, scheduled = true))
        assertFalse(showsTakenRow(MedicationStatus.PLANNED, isTaken = false, readOnly = false, scheduled = true))
        assertFalse(showsTakenRow(MedicationStatus.PLANNED, isTaken = true, readOnly = false, scheduled = true))
        assertTrue(showsTakenRow(MedicationStatus.COMPLETED, isTaken = true, readOnly = false, scheduled = true))
        assertTrue(showsTakenRow(MedicationStatus.COMPLETED, isTaken = true, readOnly = true, scheduled = true))
        assertFalse(showsTakenRow(MedicationStatus.COMPLETED, isTaken = false, readOnly = false, scheduled = true))
    }

    @Test
    fun `the scheduled flag comes from the shared rule`() {
        val course = course("2026-10-01", null, ReminderType.DAYS, interval = 3)
        assertTrue(course.isActiveOnDate(oct(4)))
        assertFalse(course.isActiveOnDate(oct(5)))
    }

    private fun course(start: String, end: String?, type: ReminderType, interval: Int = 1, weekdays: String = "") =
        MedicationEntry(
            id = 1,
            medicationId = 1,
            startDate = start,
            endDate = end,
            reminderType = type,
            reminderIntervalDays = interval,
            reminderWeekdays = weekdays
        )

    private fun range(start: String, end: String) = InclusiveDateRange(start, end)

    private fun oct(day: Int) = "2026-10-${day.toString().padStart(2, '0')}"

    private fun october() = (1..31).map { CalendarDay(dateStr = oct(it), dayNum = it) }

    @Test
    fun `select all never marks a day after today`() {
        val course = course("2026-10-01", null, ReminderType.DAYS, interval = 1)
        assertEquals(
            (1..15).map(::oct),
            selectAllDates(course, october(), range("2026-10-01", "2026-10-31"), emptySet(), today = oct(15))
        )
    }

    @Test
    fun `a dose can be marked taken up to today only`() {
        assertTrue(canMarkTakenOn(oct(14), today = oct(15)))
        assertTrue(canMarkTakenOn(oct(15), today = oct(15)))
        assertFalse(canMarkTakenOn(oct(16), today = oct(15)))
        assertFalse(canMarkTakenOn("2026-12-31", today = oct(15)))
    }

    private companion object {
        const val AFTER_OCTOBER = "2026-11-01"
    }
}
