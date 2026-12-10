package ee.nano.domain.usecase

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationCourseProblem
import ee.nano.domain.model.courseProblems
import ee.nano.domain.model.newRecordId
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.util.IClock

class SaveMedicationCourseUseCase(
    private val medications: IMedicationRepository,
    private val reminderScheduler: IMedicationReminderScheduler,
    private val remoteWrites: RemoteWriteRouter,
    private val clock: IClock,
) {

    suspend operator fun invoke(
        requested: MedicationEntry,
        record: MedicationRecord?,
        targetUid: () -> String?,
        personName: () -> String,
        onSaved: (MedicationEntry) -> Unit = {}
    ): Set<MedicationCourseProblem> {
        requested.copy(medicationId = record?.id ?: requested.medicationId).courseProblems().let { if (it.isNotEmpty()) return it }
        val medicationId = record
            ?.takeIf { medications.getMedicationRecord(it.id) == null }
            ?.let { medications.adoptMedicationRecord(it, targetUid()) }
            ?: requested.medicationId
        val stamped = if (requested.id == 0L) {
            requested.copy(id = newRecordId(), createdAt = clock.nowMillis(), authorUid = remoteWrites.authorUid())
        } else {
            requested
        }
        val entryWithId = medications.insertMedicationEntryWithFreshId(stamped.copy(medicationId = medicationId))
        val medication = medications.getMedicationRecord(entryWithId.medicationId)
        remoteWrites.uploadMedicationEntry(entryWithId, entryWithId.targetUid, medication)

        if (entryWithId.reminderEnabled) {
            reminderScheduler.scheduleReminder(
                entryWithId, medication?.name ?: "", personName(), isCustom = medication?.isCustom == true
            )
        }
        onSaved(entryWithId)
        return emptySet()
    }
}
