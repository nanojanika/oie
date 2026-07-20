package ee.nano.domain.model

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.util.DateUtils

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
                val cal = java.util.Calendar.getInstance()
                val parts = dateIso.split("-")
                if (parts.size != 3) return false
                cal.set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt())
                val calDow = cal.get(java.util.Calendar.DAY_OF_WEEK)
                val isoDow = if (calDow == java.util.Calendar.SUNDAY) 7 else calDow - 1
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
