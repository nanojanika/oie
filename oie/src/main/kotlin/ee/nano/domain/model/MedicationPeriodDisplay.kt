package ee.nano.domain.model

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType

data class MedicationPeriodDisplay(
    val medicationName: String,
    val category:       MedicationCategory,
    val startDate:      String,
    val endDate:        String?,
    val status:         MedicationStatus,
    val reminderType:   ReminderType = ReminderType.DAYS,
    val reminderIntervalDays: Int = 1,
    val reminderWeekdays: String = "",
    val isCustom:       Boolean
) {
    fun coversDate(date: String): Boolean =
        date >= startDate && (endDate == null || date <= endDate)

    fun isActiveOnDate(dateIso: String): Boolean = isMedicationScheduledOn(
        startDate = startDate,
        endDate = endDate,
        reminderType = reminderType,
        intervalDays = reminderIntervalDays,
        weekdays = reminderWeekdays,
        dateIso = dateIso
    )
}
