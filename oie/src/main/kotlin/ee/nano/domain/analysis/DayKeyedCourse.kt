package ee.nano.domain.analysis

import ee.nano.domain.model.MedicationSchedule
import ee.nano.domain.model.isMedicationScheduledOn

class DayKeyedCourse<C : MedicationSchedule> internal constructor(val course: C, val start: String, val end: String?) {
    fun covers(dateIso: String): Boolean = dateIso >= start && (end == null || dateIso <= end)

    fun schedulesDoseOn(dateIso: String): Boolean = covers(dateIso) && isMedicationScheduledOn(
        startDate = start,
        endDate = end,
        reminderType = course.reminderType,
        intervalDays = course.reminderIntervalDays,
        weekdays = course.reminderWeekdays,
        dateIso = dateIso
    )
}
