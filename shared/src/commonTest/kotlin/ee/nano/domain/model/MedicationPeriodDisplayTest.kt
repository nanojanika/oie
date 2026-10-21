package ee.nano.domain.model

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

class MedicationPeriodDisplayTest {

    private fun display(
        type: ReminderType,
        interval: Int = 1,
        weekdays: String = "",
        start: String = "2026-07-01",
        end: String? = null
    ) = MedicationPeriodDisplay(
        medicationName = "Tsetirisiin (Zyrtec)",
        category = MedicationCategory.ANTIHISTAMINE,
        startDate = start,
        endDate = end,
        status = MedicationStatus.ACTIVE,
        reminderType = type,
        reminderIntervalDays = interval,
        reminderWeekdays = weekdays,
        isCustom = false
    )

    @Test
    fun `weekly with weekdays follows the listed days`() {
        val period = display(ReminderType.WEEKLY, weekdays = "1,4")
        assertTrue(period.isActiveOnDate("2026-07-02"))
        assertTrue(period.isActiveOnDate("2026-07-06"))
        assertFalse(period.isActiveOnDate("2026-07-08"))
    }

    @Test
    fun `weekly without weekdays repeats every 7 days from the start`() {
        val period = display(ReminderType.WEEKLY)
        assertTrue(period.isActiveOnDate("2026-07-08"))
        assertFalse(period.isActiveOnDate("2026-07-09"))
    }

    @Test
    fun `monthly follows the chosen day of month`() {
        val period = display(ReminderType.MONTHLY, interval = 5, start = "2026-07-15")
        assertTrue(period.isActiveOnDate("2026-08-05"))
        assertFalse(period.isActiveOnDate("2026-08-15"))
    }

    @Test
    fun `monthly without a day uses the start date's day`() {
        val period = display(ReminderType.MONTHLY, interval = 0, start = "2026-07-15")
        assertTrue(period.isActiveOnDate("2026-08-15"))
        assertFalse(period.isActiveOnDate("2026-08-05"))
    }

    @Test
    fun `a days interval of zero counts as daily instead of crashing`() {
        val period = display(ReminderType.DAYS, interval = 0)
        assertTrue(period.isActiveOnDate("2026-07-02"))
        assertTrue(period.isActiveOnDate("2026-07-03"))
    }

    @Test
    fun `weekdays with none listed means every day - like the alarm scheduler`() {
        val period = display(ReminderType.WEEKDAYS)
        assertTrue(period.isActiveOnDate("2026-07-02"))
        assertTrue(period.isActiveOnDate("2026-07-05"))
    }

    @Test
    fun `weekday values outside 1 to 7 are ignored`() {
        val weekly = display(ReminderType.WEEKLY, weekdays = "0,8")
        assertTrue(weekly.isActiveOnDate("2026-07-08"), "falls back to every 7 days")
        assertFalse(weekly.isActiveOnDate("2026-07-09"))
        val weekdays = display(ReminderType.WEEKDAYS, weekdays = "4, 9")
        assertTrue(weekdays.isActiveOnDate("2026-07-02"))
        assertFalse(weekdays.isActiveOnDate("2026-07-03"))
    }

    @Test
    fun `a timestamped date is read as its day and the end date is inclusive`() {
        val period = display(ReminderType.WEEKLY, weekdays = "4", end = "2026-07-09")
        assertTrue(period.isActiveOnDate("2026-07-09T08:00:00"))
        assertFalse(period.isActiveOnDate("2026-07-16"))
        assertFalse(period.isActiveOnDate("2026-06-25"), "before the start")
    }

    @Test
    fun `entry and display agree on every day of a year for every schedule`() {
        val schedules = listOf(
            Triple(ReminderType.DAYS, 1, ""),
            Triple(ReminderType.DAYS, 3, ""),
            Triple(ReminderType.WEEKLY, 1, ""),
            Triple(ReminderType.WEEKLY, 1, "2,6"),
            Triple(ReminderType.WEEKDAYS, 1, "1,3,5"),
            Triple(ReminderType.WEEKDAYS, 1, ""),
            Triple(ReminderType.DAYS, 0, ""),
            Triple(ReminderType.MONTHLY, 5, ""),
            Triple(ReminderType.MONTHLY, 31, ""),
            Triple(ReminderType.MONTHLY, 0, "")
        )
        schedules.forEach { (type, interval, weekdays) ->
            val period = display(type, interval, weekdays, start = "2026-03-10", end = "2027-01-20")
            val entry = MedicationEntry(
                medicationId = 1,
                startDate = "2026-03-10",
                endDate = "2027-01-20",
                reminderType = type,
                reminderIntervalDays = interval,
                reminderWeekdays = weekdays
            )
            var day = LocalDate.parse("2026-03-01")
            while (day <= LocalDate.parse("2027-02-01")) {
                val iso = day.toString()
                assertEquals(entry.isActiveOnDate(iso), period.isActiveOnDate(iso), "$type/$interval/$weekdays on $iso")
                day = day.plus(1, DateTimeUnit.DAY)
            }
        }
    }
}
