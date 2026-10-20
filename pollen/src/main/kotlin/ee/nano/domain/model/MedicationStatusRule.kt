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

fun uploadsStatusChange(course: MedicationEntry, status: MedicationStatus): Boolean =
    course.syncState != SyncState.PENDING && status.lifecycleStep() > course.status.lifecycleStep()

private fun MedicationStatus.lifecycleStep(): Int = when (this) {
    MedicationStatus.PLANNED -> 0
    MedicationStatus.ACTIVE -> 1
    MedicationStatus.COMPLETED -> 2
}
