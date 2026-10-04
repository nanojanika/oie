package ee.nano.domain.usecase

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.newRecordId
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository

class SaveMedicationCourseUseCase(
    private val medications: IMedicationRepository,
    private val reminderScheduler: IMedicationReminderScheduler,
) {

    suspend operator fun invoke(
        requested: MedicationEntry,
        record: MedicationRecord?,
        targetUid: () -> String?,
        personName: () -> String,
        onUpdated: (MedicationEntry) -> Unit,
        onInserted: (MedicationEntry) -> Unit
    ) {
        val medicationId = record
            ?.takeIf { medications.getMedicationRecord(it.id) == null }
            ?.let { medications.adoptMedicationRecord(it, targetUid()) }
            ?: requested.medicationId
        val entry = requested.copy(medicationId = medicationId)
        val existing = medications.getMedicationEntryByMatch(entry.medicationId, entry.startDate, entry.targetUid)
        val entryWithId: MedicationEntry
        if (existing != null) {
            entryWithId = entry.copy(id = existing.id, remoteId = existing.remoteId)
            medications.updateMedicationEntry(entryWithId)
            if (existing.reminderEnabled) reminderScheduler.cancelReminder(existing)
            onUpdated(entryWithId)
        } else {
            val newEntry = if (entry.id == 0L) entry.copy(id = newRecordId()) else entry
            entryWithId = medications.insertMedicationEntryWithFreshId(newEntry)
            onInserted(entryWithId)
        }

        if (entryWithId.reminderEnabled) {
            val medication = medications.getAllMedicationsOnce(targetUid()).find { it.id == entryWithId.medicationId }
            reminderScheduler.scheduleReminder(
                entryWithId, medication?.name ?: "", personName(), isCustom = medication?.isCustom == true
            )
        }
    }
}
