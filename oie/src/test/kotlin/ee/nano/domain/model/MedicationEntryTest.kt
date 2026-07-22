package ee.nano.domain.model

import ee.nano.domain.enum.ReminderType
import org.junit.Assert.*
import org.junit.Test

class MedicationEntryTest {

    @Test
    fun `isActiveOnDate - daily (DAYS with interval 1)`() {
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
    fun `isActiveOnDate - every 2nd day (DAYS with interval 2)`() {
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
    fun `isActiveOnDate - weekdays (Mon, Wed, Fri)`() {
        val entry = MedicationEntry(
            medicationId = 1,
            startDate = "2026-07-01",
            reminderType = ReminderType.WEEKDAYS,
            reminderWeekdays = "1,3,5"
        )
        assertTrue(entry.isActiveOnDate("2026-07-01"))
        assertFalse(entry.isActiveOnDate("2026-07-02"))
        assertTrue(entry.isActiveOnDate("2026-07-03"))
        assertTrue(entry.isActiveOnDate("2026-07-06"))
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
