package ee.nano.domain.model

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.MedicationStatus.ACTIVE
import ee.nano.domain.enum.MedicationStatus.COMPLETED
import ee.nano.domain.enum.MedicationStatus.PLANNED

fun MedicationEntry.statusOn(today: String): MedicationStatus =
    medicationStatusOn(startDate, endDate, today, explicitlyCompleted = status == COMPLETED)

fun medicationStatusOn(
    startDate: String,
    endDate: String?,
    today: String,
    explicitlyCompleted: Boolean = false
): MedicationStatus = when {
    explicitlyCompleted -> COMPLETED
    endDate != null && endDate < today -> COMPLETED
    startDate > today -> PLANNED
    else -> ACTIVE
}

fun MedicationEntry.isCompletedOneDayCourse(): Boolean = startDate == endDate && status == COMPLETED

fun MedicationEntry.reopenedAfterUndo(undoneDate: String, today: String): MedicationEntry? {
    if (!isCompletedOneDayCourse() || undoneDate != startDate) return null
    return copy(status = medicationStatusOn(startDate, endDate, today)).takeIf { it.status != COMPLETED }
}

fun uploadsStatusChange(course: MedicationEntry, status: MedicationStatus): Boolean =
    course.syncState != SyncState.PENDING && status.lifecycleStep() > course.status.lifecycleStep()

private fun MedicationStatus.lifecycleStep(): Int = when (this) {
    PLANNED -> 0
    ACTIVE -> 1
    COMPLETED -> 2
}
