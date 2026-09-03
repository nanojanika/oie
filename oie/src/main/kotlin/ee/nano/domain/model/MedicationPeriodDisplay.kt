package ee.nano.domain.model

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.util.DateUtils
import java.time.LocalDate

data class MedicationPeriodDisplay(
    val medicationName: String,
    val category:       MedicationCategory,
    val startDate:      String,
    val endDate:        String?,
    val status:         MedicationStatus,
    val reminderType:   ReminderType = ReminderType.DAYS,
    val reminderIntervalDays: Int = 1,
    val reminderWeekdays: String = ""
) {
    fun coversDate(date: String): Boolean =
        date >= startDate && (endDate == null || date <= endDate)

    fun isActiveOnDate(dateIso: String): Boolean {
        if (!coversDate(dateIso)) return false

        return when (reminderType) {
            ReminderType.DAYS -> {
                val diffDays = DateUtils.daysBetween(startDate, dateIso)
                diffDays % reminderIntervalDays == 0
            }
            ReminderType.WEEKLY -> {
                val diffDays = DateUtils.daysBetween(startDate, dateIso)
                diffDays % 7 == 0
            }
            ReminderType.WEEKDAYS -> {
                val date = LocalDate.parse(dateIso)
                val isoDow = date.dayOfWeek.value
                reminderWeekdays.split(",")
                    .mapNotNull { it.trim().toIntOrNull() }
                    .contains(isoDow)
            }
            ReminderType.MONTHLY -> {
                startDate.takeLast(2) == dateIso.takeLast(2)
            }
        }
    }
}
