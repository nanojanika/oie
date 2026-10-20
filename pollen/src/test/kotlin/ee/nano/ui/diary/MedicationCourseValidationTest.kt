package ee.nano.ui.diary

import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationCourseProblem
import ee.nano.domain.model.MedicationReminderTime
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MedicationCourseValidationTest {

    @Test
    fun `every course problem has exactly one editor error`() {
        assertEquals(
            MedicationCourseProblem.entries.map { it.name },
            MedicationCourseError.entries.map { it.name },
        )
        MedicationCourseProblem.entries.forEach { assertEquals(it.name, it.toEditorError().name) }
    }

    private fun validate(
        medicationId: Long = 5L,
        start: String = "01.10.2026",
        end: String? = null,
        isSingleDay: Boolean = false,
        scheduleShown: Boolean = true,
        type: ReminderType = ReminderType.DAYS,
        interval: String = "2",
        weekdays: Set<Int> = emptySet()
    ) = validateMedicationCourse(medicationId, start, end, isSingleDay, scheduleShown, type, interval, weekdays)

    @Test
    fun `a complete course has no errors`() {
        assertTrue(validate().isEmpty())
        assertTrue(validate(end = "31.10.2026").isEmpty())
        assertTrue(validate(end = "01.10.2026").isEmpty())
    }

    @Test
    fun `no medication is named`() {
        assertEquals(setOf(MedicationCourseError.MEDICATION), validate(medicationId = 0L))
    }

    @Test
    fun `a missing or malformed start date is named`() {
        listOf("", "1.10.26", "01.10.26", "31.13.2026", "abc").forEach {
            assertEquals(it, setOf(MedicationCourseError.START_DATE), validate(start = it))
        }
    }

    @Test
    fun `a day the month does not have is rejected, not moved to the month's last day`() {
        assertEquals(setOf(MedicationCourseError.START_DATE), validate(start = "31.04.2026"))
        assertEquals(setOf(MedicationCourseError.START_DATE), validate(start = "29.02.2026"))
        assertEquals(setOf(MedicationCourseError.END_DATE), validate(end = "30.02.2027"))
        assertTrue("leap day is real", validate(start = "29.02.2028").isEmpty())
    }

    @Test
    fun `a malformed end date is rejected instead of saving an open-ended course`() {
        assertEquals(setOf(MedicationCourseError.END_DATE), validate(end = "31.13.2026"))
        assertEquals(setOf(MedicationCourseError.END_DATE), validate(end = "1.11.2026"))
        assertTrue("blank end means ongoing", validate(end = "").isEmpty())
    }

    @Test
    fun `an end before the start is rejected`() {
        assertEquals(
            setOf(MedicationCourseError.END_BEFORE_START),
            validate(start = "10.10.2026", end = "01.10.2026")
        )
    }

    @Test
    fun `a single-day course ignores the end field`() {
        assertTrue(validate(isSingleDay = true, end = "junk", scheduleShown = false).isEmpty())
    }

    @Test
    fun `a DAYS interval below one or not a number is rejected`() {
        listOf("0", "-3", "", "abc").forEach {
            assertEquals(it, setOf(MedicationCourseError.INTERVAL), validate(interval = it))
        }
        assertTrue(validate(interval = "15").isEmpty())
    }

    @Test
    fun `a MONTHLY day outside 1 to 31 is rejected`() {
        listOf("0", "32", "40", "").forEach {
            assertEquals(it, setOf(MedicationCourseError.MONTH_DAY), validate(type = ReminderType.MONTHLY, interval = it))
        }
        assertTrue(validate(type = ReminderType.MONTHLY, interval = "31").isEmpty())
    }

    @Test
    fun `weekday schedules do not use the interval`() {
        assertTrue(validate(type = ReminderType.WEEKLY, interval = "0").isEmpty())
        assertTrue(validate(type = ReminderType.WEEKDAYS, interval = "", weekdays = setOf(1, 3)).isEmpty())
    }

    @Test
    fun `Valitud paevadel needs at least one weekday`() {
        assertEquals(setOf(MedicationCourseError.WEEKDAY), validate(type = ReminderType.WEEKDAYS))
        assertEquals(setOf(MedicationCourseError.WEEKDAY), validate(type = ReminderType.WEEKDAYS, weekdays = setOf(0, 8)))
        assertTrue(validate(type = ReminderType.WEEKDAYS, weekdays = setOf(7)).isEmpty())
    }

    @Test
    fun `Iga nadal without a weekday keeps its every-7-days fallback`() {
        assertTrue(validate(type = ReminderType.WEEKLY).isEmpty())
    }

    @Test
    fun `a hidden weekday schedule is not validated`() {
        assertTrue(validate(type = ReminderType.WEEKDAYS, scheduleShown = false).isEmpty())
    }

    @Test
    fun `a hidden schedule is not validated`() {
        assertTrue(validate(scheduleShown = false, interval = "0").isEmpty())
    }

    @Test
    fun `every problem is reported together in form order`() {
        assertEquals(
            listOf(MedicationCourseError.MEDICATION, MedicationCourseError.START_DATE, MedicationCourseError.INTERVAL),
            validate(medicationId = 0L, start = "", interval = "0").toList()
        )
    }

    @Test
    fun `the picker writes HH mm the reminder contract accepts`() {
        assertEquals("08:05", formatReminderTime(8, 5))
        assertEquals("21:30", formatReminderTime(21, 30))
        assertEquals("00:00", formatReminderTime(0, 0))
        assertTrue(MedicationReminderTime.isValid(formatReminderTime(23, 59)))
    }

    @Test
    fun `the first error area is the topmost one on screen`() {
        assertEquals(null, firstErrorArea(emptySet()))
        assertEquals(
            MedicationEditorArea.END_DATE,
            firstErrorArea(setOf(MedicationCourseError.WEEKDAY, MedicationCourseError.END_BEFORE_START))
        )
        assertEquals(
            MedicationEditorArea.MEDICATION,
            firstErrorArea(setOf(MedicationCourseError.INTERVAL, MedicationCourseError.MEDICATION))
        )
        assertEquals(MedicationEditorArea.SCHEDULE, firstErrorArea(setOf(MedicationCourseError.MONTH_DAY)))
    }

    @Test
    fun `the error line lists every error in screen order`() {
        val errors = linkedSetOf(MedicationCourseError.WEEKDAY, MedicationCourseError.MEDICATION)
        assertEquals(
            "${AppStrings.get("med.picker.error.medication", AppLanguage.EN)} · " +
                AppStrings.get("med.picker.error.weekday", AppLanguage.EN),
            medicationErrorLine(errors, AppLanguage.EN)
        )
        assertEquals("", medicationErrorLine(emptySet(), AppLanguage.ET))
    }
}
