package ee.nano.domain.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.isoDayNumber

object ReminderWeekdays {

    private val ISO_WEEKDAYS = DayOfWeek.MONDAY.isoDayNumber..DayOfWeek.SUNDAY.isoDayNumber

    fun parse(stored: String): Set<Int> =
        stored.split(",").mapNotNull { it.trim().toIntOrNull() }.filter { it in ISO_WEEKDAYS }.sorted().toSet()

    fun format(days: Set<Int>): String = days.filter { it in ISO_WEEKDAYS }.sorted().joinToString(",")
}

val MedicationEntry.weekdaySet: Set<Int> get() = ReminderWeekdays.parse(reminderWeekdays)
