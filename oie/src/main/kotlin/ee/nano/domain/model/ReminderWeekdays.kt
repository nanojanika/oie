package ee.nano.domain.model

import java.time.DayOfWeek

object ReminderWeekdays {

    private val ISO_WEEKDAYS = DayOfWeek.MONDAY.value..DayOfWeek.SUNDAY.value

    fun parse(stored: String): Set<Int> =
        stored.split(",").mapNotNull { it.trim().toIntOrNull() }.filter { it in ISO_WEEKDAYS }.toSortedSet()

    fun format(days: Set<Int>): String = days.filter { it in ISO_WEEKDAYS }.sorted().joinToString(",")
}

val MedicationEntry.weekdaySet: Set<Int> get() = ReminderWeekdays.parse(reminderWeekdays)
