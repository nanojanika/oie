package ee.nano.domain.usecase

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationCourseProblem
import ee.nano.domain.model.courseProblems
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.sync.RemoteWriteRouter

class SaveMedicationCourseUseCase(
    private val medications: IMedicationRepository,
    private val reminderScheduler: IMedicationReminderScheduler,
    private val remoteWrites: RemoteWriteRouter,
) {

    suspend operator fun invoke(
        requested: MedicationEntry,
        record: MedicationRecord?,
        targetUid: () -> String?,
        personName: () -> String
    ): Set<MedicationCourseProblem> {
        requested.copy(medicationId = record?.id ?: requested.medicationId).courseProblems().let { if (it.isNotEmpty()) return it }
        val medicationId = record
            ?.takeIf { medications.getMedicationRecord(it.id) == null }
            ?.let { medications.adoptMedicationRecord(it, targetUid()) }
            ?: requested.medicationId
        val saved = medications.saveMedicationEntryByMatch(requested.copy(medicationId = medicationId))
        val entryWithId = saved.entry
        saved.replaced?.takeIf { it.reminderEnabled }?.let { reminderScheduler.cancelReminder(it) }
        remoteWrites.uploadMedicationEntry(entryWithId, entryWithId.targetUid, medications.getMedicationRecord(entryWithId.medicationId))

        if (entryWithId.reminderEnabled) {
            val medication = medications.getAllMedicationsOnce(targetUid()).find { it.id == entryWithId.medicationId }
            reminderScheduler.scheduleReminder(
                entryWithId, medication?.name ?: "", personName(), isCustom = medication?.isCustom == true
            )
        }
        return emptySet()
    }
}
