package ee.nano.domain.model

import ee.nano.domain.enum.ReminderType
import ee.nano.domain.enum.ReminderType.DAYS
import ee.nano.domain.enum.ReminderType.MONTHLY
import ee.nano.domain.enum.ReminderType.WEEKDAYS
import ee.nano.domain.enum.ReminderType.WEEKLY
import kotlinx.datetime.LocalDate

enum class MedicationCourseProblem { MEDICATION, START_DATE, END_DATE, END_BEFORE_START, INTERVAL, MONTH_DAY, WEEKDAY }

fun isRealIsoDate(iso: String?): Boolean {
    if (iso == null || !ISO_DATE.matches(iso)) return false
    return try {
        LocalDate.parse(iso).toString() == iso
    } catch (_: IllegalArgumentException) {
        false
    }
}

private val ISO_DATE = Regex("\\d{4}-\\d{2}-\\d{2}")

data class CourseSchedule(val type: ReminderType, val intervalDays: Int?, val weekdays: Set<Int>)

fun medicationCourseProblems(
    medicationId: Long,
    startIso: String?,
    endIso: String?,
    schedule: CourseSchedule?,
): Set<MedicationCourseProblem> {
    val problems = linkedSetOf<MedicationCourseProblem>()
    if (medicationId == 0L) problems += MedicationCourseProblem.MEDICATION
    val validStart = startIso?.takeIf { isRealIsoDate(it) }
    if (validStart == null) problems += MedicationCourseProblem.START_DATE
    if (endIso != null) {
        when {
            !isRealIsoDate(endIso) -> problems += MedicationCourseProblem.END_DATE
            validStart != null && endIso < validStart -> problems += MedicationCourseProblem.END_BEFORE_START
        }
    }
    if (schedule != null) {
        val interval = schedule.intervalDays
        when (schedule.type) {
            DAYS -> if (interval == null || interval < 1) problems += MedicationCourseProblem.INTERVAL
            MONTHLY -> if (interval == null || interval !in 1..31) problems += MedicationCourseProblem.MONTH_DAY
            WEEKDAYS -> if (schedule.weekdays.none { it in 1..7 }) problems += MedicationCourseProblem.WEEKDAY
            WEEKLY -> Unit
        }
    }
    return problems
}

fun MedicationEntry.courseProblems(): Set<MedicationCourseProblem> = medicationCourseProblems(
    medicationId = medicationId,
    startIso = startDate,
    endIso = endDate,
    schedule = CourseSchedule(
        type = reminderType,
        intervalDays = reminderIntervalDays,
        weekdays = weekdaySet,
    ).takeIf { reminderEnabled && endDate != startDate },
)
