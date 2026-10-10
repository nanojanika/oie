package ee.nano.domain.usecase

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.sync.RemoteWriteRouter

class DeleteMedicationCourseUseCase(
    private val medications: IMedicationRepository,
    private val reminderScheduler: IMedicationReminderScheduler,
    private val remoteWrites: RemoteWriteRouter,
) {

    suspend operator fun invoke(entry: MedicationEntry, targetUid: String?) {
        medications.deleteMedicationEntry(entry)
        reminderScheduler.cancelDeletedReminder(entry)
        remoteWrites.deleteMedicationEntryRemote(entry.remoteId ?: entry.id, entry.targetUid ?: targetUid)
    }

    suspend fun deleteLocalCopy(id: Long) {
        val stored = medications.getMedicationEntry(id)
        medications.deleteMedicationEntryById(id)
        if (stored != null) {
            reminderScheduler.cancelDeletedReminder(stored)
        } else {
            reminderScheduler.cancelDeletedReminder(id, null)
        }
    }
}
