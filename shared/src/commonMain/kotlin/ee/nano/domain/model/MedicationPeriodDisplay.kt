package ee.nano.domain.model

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType

data class MedicationPeriodDisplay(
    val medicationName: String,
    val category:       MedicationCategory,
    override val startDate:      String,
    override val endDate:        String?,
    val status:         MedicationStatus,
    override val reminderType:   ReminderType = ReminderType.DAYS,
    override val reminderIntervalDays: Int = 1,
    override val reminderWeekdays: String = "",
    val isCustom:       Boolean,
    val courseId:       Long = 0L
) : MedicationSchedule {
    fun coversDate(date: String): Boolean =
        date >= startDate && (endDate == null || date <= endDate)
}

fun medicationPeriodsOf(courses: List<MedicationEntry>, records: Map<Long, MedicationRecord>, today: String): List<MedicationPeriodDisplay> =
    courses.mapNotNull { entry ->
        val record = records[entry.medicationId] ?: return@mapNotNull null
        MedicationPeriodDisplay(
            medicationName = record.name,
            isCustom = record.isCustom,
            category = record.category,
            startDate = entry.startDate,
            endDate = entry.endDate,
            status = entry.statusOn(today),
            reminderType = entry.reminderType,
            reminderIntervalDays = entry.reminderIntervalDays,
            reminderWeekdays = entry.reminderWeekdays,
            courseId = entry.courseKey
        )
    }
