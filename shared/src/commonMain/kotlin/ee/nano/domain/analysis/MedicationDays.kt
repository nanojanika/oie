package ee.nano.domain.analysis

import ee.nano.domain.model.MedicationSchedule
import ee.nano.domain.model.dayKeyedBounds
import ee.nano.util.AppLog
import ee.nano.util.DateUtils

fun <C : MedicationSchedule> dayKeyedCourses(courses: Collection<C>): List<DayKeyedCourse<C>> = courses.mapNotNull { course ->
    val bounds = course.dayKeyedBounds()
    if (bounds == null) {
        AppLog.w(TAG, "A medication course with an unreadable start or end is left out of the medication days")
        null
    } else {
        DayKeyedCourse(course, bounds.first, bounds.second)
    }
}

fun <C : MedicationSchedule> medicationDayCourses(courses: Collection<C>, startIso: String, endIso: String): Map<String, List<C>> =
    medicationDayCourses(dayKeyedCourses(courses), startIso, endIso)

fun <C : MedicationSchedule> medicationDayCourses(
    courses: List<DayKeyedCourse<C>>,
    startIso: String,
    endIso: String
): Map<String, List<C>> {
    if (courses.isEmpty() || startIso.isEmpty() || endIso.isEmpty()) return emptyMap()
    val byDay = LinkedHashMap<String, List<C>>()
    DateUtils.generateDateSequence(startIso, endIso).forEach { date ->
        val scheduled = courses.filter { it.schedulesDoseOn(date) }.map { it.course }
        if (scheduled.isNotEmpty()) byDay[date] = scheduled
    }
    return byDay
}

private const val TAG = "MedicationDays"
