package ee.nano.domain.model

import ee.nano.domain.enum.MedicationStatus

fun MedicationEntry.statusOn(today: String): MedicationStatus =
    medicationStatusOn(startDate, endDate, today, explicitlyCompleted = status == MedicationStatus.COMPLETED)

fun medicationStatusOn(
    startDate: String,
    endDate: String?,
    today: String,
    explicitlyCompleted: Boolean = false
): MedicationStatus = when {
    explicitlyCompleted -> MedicationStatus.COMPLETED
    endDate != null && endDate < today -> MedicationStatus.COMPLETED
    startDate > today -> MedicationStatus.PLANNED
    else -> MedicationStatus.ACTIVE
}
