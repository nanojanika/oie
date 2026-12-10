package ee.nano.domain.usecase

import ee.nano.domain.model.RemovedMedicationCourse
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.sync.RemoteWriteRouter
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class RestoreMedicationCourseUseCase(
    private val medications: IMedicationRepository,
    private val reminderScheduler: IMedicationReminderScheduler,
    private val remoteWrites: RemoteWriteRouter,
) {

    suspend operator fun invoke(removed: RemovedMedicationCourse, personName: () -> String): Boolean {
        val course = removed.course
        val record = medications.getMedicationRecord(course.medicationId)
        if (record == null || medications.getMedicationEntry(course.id) != null) return false
        val person = course.targetUid ?: removed.targetUid
        return withContext(NonCancellable) {
            remoteWrites.dropMedicationEntryDelete(course.remoteId ?: course.id, person)
            val restored = medications.insertMedicationEntryWithFreshId(course)
            removed.takenLogs.forEach { medications.insertMedicationTakenLog(it.copy(medicationEntryId = restored.id)) }
            remoteWrites.uploadMedicationEntry(restored, person, record)
            val canonicalId = restored.remoteId ?: restored.id
            removed.takenLogs.forEach { log ->
                val fact = MarkMedicationTakenUseCase.takenFact(canonicalId, log.date, log.takenByUid).copy(takenAt = log.takenAt)
                remoteWrites.uploadMedicationTakenLog(fact, person)
            }
            if (restored.reminderEnabled) {
                reminderScheduler.scheduleReminder(restored, record.name, personName(), isCustom = record.isCustom)
            }
            true
        }
    }
}
