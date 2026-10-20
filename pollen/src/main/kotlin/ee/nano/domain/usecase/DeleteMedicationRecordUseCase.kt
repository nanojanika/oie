package ee.nano.domain.usecase

import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.util.fallbackOnError

class DeleteMedicationRecordUseCase(
    private val medications: IMedicationRepository,
    private val reminderScheduler: IMedicationReminderScheduler,
    private val remoteWrites: RemoteWriteRouter,
) {

    suspend operator fun invoke(record: MedicationRecord, targetUid: String?) {
        cancelRemindersReferencing(record)
        medications.deleteMedication(record)
        remoteWrites.deleteMedicationRecordRemote(record.id, record.targetUid ?: targetUid)
    }

    private suspend fun cancelRemindersReferencing(record: MedicationRecord) {
        val entries = fallbackOnError(emptyList(), "Active courses before deleting a medication") { medications.getUncompletedMedicationEntries() }
        entries.filter { it.medicationId == record.id }.forEach { entry ->
            reminderScheduler.cancelDeletedReminder(entry)
        }
    }
}
