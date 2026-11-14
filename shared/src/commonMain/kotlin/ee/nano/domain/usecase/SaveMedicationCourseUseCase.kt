package ee.nano.domain.usecase

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationCourseProblem
import ee.nano.domain.model.courseProblems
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
        personName: () -> String
    ): Set<MedicationCourseProblem> {
        requested.copy(medicationId = record?.id ?: requested.medicationId).courseProblems().let { if (it.isNotEmpty()) return it }
        val medicationId = record
            ?.takeIf { medications.getMedicationRecord(it.id) == null }
            ?.let { medications.adoptMedicationRecord(it, targetUid()) }
            ?: requested.medicationId
        val stamped = if (requested.id == 0L) requested.copy(createdAt = clock.nowMillis(), authorUid = remoteWrites.authorUid()) else requested
        val saved = medications.saveMedicationEntryByMatch(stamped.copy(medicationId = medicationId))
        val entryWithId = saved.entry
        saved.replaced?.takeIf { it.reminderEnabled }?.let { reminderScheduler.cancelReminder(it) }
        val medication = medications.getMedicationRecord(entryWithId.medicationId)
        remoteWrites.uploadMedicationEntry(entryWithId, entryWithId.targetUid, medication)

        if (entryWithId.reminderEnabled) {
            reminderScheduler.scheduleReminder(
                entryWithId, medication?.name ?: "", personName(), isCustom = medication?.isCustom == true
            )
        }
        return emptySet()
    }
}
