package ee.nano.notification

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.repository.IMedicationRepository

internal data class ReminderCourseRef(
    val entryId: Long,
    val remoteId: Long? = null,
    val medicationId: Long? = null,
    val startDate: String? = null,
    val medicationName: String = "",
    val isCustom: Boolean = false,
) {
    val canonicalId: Long get() = remoteId ?: entryId
}
internal suspend fun IMedicationRepository.findCourseByMatch(
    ref: ReminderCourseRef,
    targetUid: String?,
): MedicationEntry? {
    val remoteId = ref.remoteId ?: return null
    val syncedMedicationId = ref.medicationId?.takeIf { it >= 0L } ?: return null
    val startDate = ref.startDate?.takeIf { it.isNotBlank() } ?: return null
    val synced = MedicationRecord(id = syncedMedicationId, name = ref.medicationName, isCustom = ref.isCustom)
    val medicationId = resolveMedicationRecordId(synced, targetUid) ?: return null
    return getMedicationEntryByMatch(medicationId, startDate, targetUid)?.copy(remoteId = remoteId)
}
