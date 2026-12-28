package ee.nano.domain.model

import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationCourseProblem.END_BEFORE_START
import ee.nano.domain.model.MedicationCourseProblem.END_DATE
import ee.nano.domain.model.MedicationCourseProblem.INTERVAL
import ee.nano.domain.model.MedicationCourseProblem.MEDICATION
import ee.nano.domain.model.MedicationCourseProblem.MONTH_DAY
import ee.nano.domain.model.MedicationCourseProblem.START_DATE
import ee.nano.domain.model.MedicationCourseProblem.WEEKDAY
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MedicationCourseRulesTest {

    private fun course(
        medicationId: Long = 3L,
        start: String = "2026-05-04",
        end: String? = null,
        reminder: Boolean = false,
        type: ReminderType = ReminderType.DAYS,
        interval: Int = 1,
        weekdays: String = "",
    ) = MedicationEntry(
        medicationId = medicationId,
        startDate = start,
        endDate = end,
        reminderEnabled = reminder,
        reminderType = type,
        reminderIntervalDays = interval,
        reminderWeekdays = weekdays,
    )

    @Test
    fun `only real yyyy-MM-dd dates count`() {
        assertTrue(isRealIsoDate("2028-02-29"))
        listOf(null, "", "2026-04-31", "2027-02-29", "2026-5-04", "04.05.2026", "2026-05-04T00:00", "+2026-05-04").forEach {
            assertFalse(isRealIsoDate(it), it.toString())
        }
    }

    @Test
    fun `each broken part of a course is named`() {
        val cases = listOf(
            course() to emptySet(),
            course(end = "2026-05-04") to emptySet(),
            course(medicationId = 0L) to setOf(MEDICATION),
            course(start = "") to setOf(START_DATE),
            course(start = "2026-02-30", end = "2026-01-01") to setOf(START_DATE),
            course(end = "") to setOf(END_DATE),
            course(end = "2026-13-01") to setOf(END_DATE),
            course(end = "2026-05-03") to setOf(END_BEFORE_START),
            course(reminder = true, interval = 0) to setOf(INTERVAL),
            course(reminder = true, type = ReminderType.MONTHLY, interval = 32) to setOf(MONTH_DAY),
            course(reminder = true, type = ReminderType.MONTHLY, interval = 31) to emptySet(),
            course(reminder = true, type = ReminderType.WEEKDAYS, weekdays = "0,8, x") to setOf(WEEKDAY),
            course(reminder = true, type = ReminderType.WEEKDAYS, weekdays = "1, 5") to emptySet(),
            course(reminder = true, type = ReminderType.WEEKLY) to emptySet(),
            course(medicationId = 0L, end = "2026-05-01", reminder = true, interval = 0) to setOf(MEDICATION, END_BEFORE_START, INTERVAL),
        )

        cases.forEach { (entry, expected) -> assertEquals(expected, entry.courseProblems(), entry.toString()) }
    }

    @Test
    fun `the schedule is not checked while the reminder is off or on a single-day course`() {
        assertEquals(emptySet<MedicationCourseProblem>(), course(interval = 0).courseProblems())
        assertEquals(emptySet<MedicationCourseProblem>(), course(end = "2026-05-04", reminder = true, interval = 0).courseProblems())
        assertEquals(setOf(INTERVAL), course(end = "2026-05-05", reminder = true, interval = 0).courseProblems())
    }
}
