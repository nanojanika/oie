package ee.nano.domain.usecase

import ee.nano.domain.model.MedicationCourseProblem
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.courseProblems
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.sync.RemoteWriteRouter

class UpdateMedicationEntryUseCase(
    private val medications: IMedicationRepository,
    private val reminderScheduler: IMedicationReminderScheduler,
    private val remoteWrites: RemoteWriteRouter,
) {

    suspend operator fun invoke(
        edited: MedicationEntry,
        targetUid: String?,
        personName: () -> String
    ): Set<MedicationCourseProblem> {
        edited.courseProblems().let { if (it.isNotEmpty()) return it }
        val stored = medications.getMedicationEntry(edited.id)
        val entry = edited.copy(
            remoteId = edited.remoteId ?: stored?.remoteId,
            createdAt = stored?.createdAt?.takeIf { it > 0L } ?: edited.createdAt,
            updatedAt = maxOf(edited.updatedAt, stored?.updatedAt ?: 0L)
        )
        medications.updateMedicationEntry(entry)
        reminderScheduler.cancelReminder(stored ?: entry)
        val record = medications.getMedicationRecord(entry.medicationId)
        if (entry.reminderEnabled) {
            reminderScheduler.scheduleReminder(entry, record?.name ?: "", personName(), isCustom = record?.isCustom == true)
        }
        remoteWrites.uploadMedicationEntry(entry, entry.targetUid ?: targetUid, record)
        return emptySet()
    }
}
