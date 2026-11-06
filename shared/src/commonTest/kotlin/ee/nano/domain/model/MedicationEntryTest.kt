package ee.nano.domain.model

import ee.nano.domain.enum.ReminderType
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MedicationEntryTest {

    @Test
    fun `isActiveOnDate - daily DAYS with interval 1`() {
        val entry = MedicationEntry(
            medicationId = 1,
            startDate = "2026-07-01",
            reminderType = ReminderType.DAYS,
            reminderIntervalDays = 1
        )
        assertTrue(entry.isActiveOnDate("2026-07-01"))
        assertTrue(entry.isActiveOnDate("2026-07-02"))
        assertTrue(entry.isActiveOnDate("2026-07-31"))
        assertFalse(entry.isActiveOnDate("2026-06-30"))
    }

    @Test
    fun `isActiveOnDate - every 2nd day DAYS with interval 2`() {
        val entry = MedicationEntry(
            medicationId = 1,
            startDate = "2026-07-01",
            reminderType = ReminderType.DAYS,
            reminderIntervalDays = 2
        )
        assertTrue(entry.isActiveOnDate("2026-07-01"))
        assertFalse(entry.isActiveOnDate("2026-07-02"))
        assertTrue(entry.isActiveOnDate("2026-07-03"))
        assertFalse(entry.isActiveOnDate("2026-07-04"))
    }

    @Test
    fun `isActiveOnDate - weekly`() {
        val entry = MedicationEntry(
            medicationId = 1,
            startDate = "2026-07-01",
            reminderType = ReminderType.WEEKLY
        )
        assertTrue(entry.isActiveOnDate("2026-07-01"))
        assertFalse(entry.isActiveOnDate("2026-07-02"))
        assertTrue(entry.isActiveOnDate("2026-07-08"))
        assertTrue(entry.isActiveOnDate("2026-07-15"))
    }

    @Test
    fun `isActiveOnDate - weekdays Mon - Wed - Fri`() {
        val wednesday = "2026-07-01"
        val thursday = "2026-07-02"
        val friday = "2026-07-03"
        val nextMonday = "2026-07-06"
        val entry = MedicationEntry(
            medicationId = 1,
            startDate = wednesday,
            reminderType = ReminderType.WEEKDAYS,
            reminderWeekdays = "1,3,5"
        )
        assertTrue(entry.isActiveOnDate(wednesday))
        assertFalse(entry.isActiveOnDate(thursday))
        assertTrue(entry.isActiveOnDate(friday))
        assertTrue(entry.isActiveOnDate(nextMonday))
    }

    @Test
    fun `isActiveOnDate - monthly`() {
        val entry = MedicationEntry(
            medicationId = 1,
            startDate = "2026-07-15",
            reminderType = ReminderType.MONTHLY,
            reminderIntervalDays = 15
        )
        assertTrue(entry.isActiveOnDate("2026-07-15"))
        assertFalse(entry.isActiveOnDate("2026-07-16"))
        assertTrue(entry.isActiveOnDate("2026-08-15"))
        assertTrue(entry.isActiveOnDate("2026-12-15"))
    }

    @Test
    fun `isActiveOnDate - monthly on day 29 to 31 clamps to the month's last day`() {
        val day31 = MedicationEntry(
            medicationId = 1,
            startDate = "2026-01-31",
            reminderType = ReminderType.MONTHLY,
            reminderIntervalDays = 31
        )
        assertTrue(day31.isActiveOnDate("2026-02-28"))
        assertTrue(day31.isActiveOnDate("2026-04-30"))
        assertFalse(day31.isActiveOnDate("2026-04-29"))
        assertTrue(day31.isActiveOnDate("2026-05-31"))
        assertFalse(day31.isActiveOnDate("2026-05-30"))
        assertTrue(day31.isActiveOnDate("2028-02-29"))
        assertFalse(day31.isActiveOnDate("2028-02-28"))

        val day29 = day31.copy(reminderIntervalDays = 29)
        assertTrue(day29.isActiveOnDate("2027-02-28"))
        assertTrue(day29.isActiveOnDate("2027-03-29"))
        assertFalse(day29.isActiveOnDate("2027-03-31"))

        val fromStart = day31.copy(startDate = "2026-01-30", reminderIntervalDays = 0)
        assertTrue(fromStart.isActiveOnDate("2026-02-28"))
        assertTrue(fromStart.isActiveOnDate("2026-03-30"))
        assertFalse(fromStart.isActiveOnDate("2026-03-31"))
    }

    @Test
    fun `isActiveOnDate - with end date`() {
        val entry = MedicationEntry(
            medicationId = 1,
            startDate = "2026-07-01",
            endDate = "2026-07-03",
            reminderType = ReminderType.DAYS,
            reminderIntervalDays = 1
        )
        assertTrue(entry.isActiveOnDate("2026-07-01"))
        assertTrue(entry.isActiveOnDate("2026-07-03"))
        assertFalse(entry.isActiveOnDate("2026-07-04"))
    }
}
