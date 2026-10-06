package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.sync.RemoteWriteRouter

class MarkMedicationTakenUseCase(
    private val medications: IMedicationRepository,
    private val remoteWrites: RemoteWriteRouter,
) {

    suspend operator fun invoke(
        entryId: Long,
        date: String,
        targetUid: String?,
        takenByUid: () -> String?,
        onCourseCompleted: (MedicationEntry) -> Unit
    ) {
        if (medications.getMedicationTakenLogForDate(entryId, date, targetUid) != null) return
        val entry = medications.getMedicationEntry(entryId)
        val fact = takenFact(entry?.remoteId ?: entryId, date, takenByUid())

        medications.insertMedicationTakenLog(fact.copy(id = 0, medicationEntryId = entryId))

        remoteWrites.uploadOwnTakenFact(fact, targetUid)

        if (entry != null && entry.startDate == entry.endDate) {
            medications.updateMedicationStatus(entryId, MedicationStatus.COMPLETED)
            onCourseCompleted(entry)
        }
    }

    companion object {
        fun takenFact(canonicalEntryId: Long, date: String, takenByUid: String?) = MedicationTakenLog(
            id                = medicationTakenFactId(canonicalEntryId, date),
            medicationEntryId = canonicalEntryId,
            date              = date,
            takenByUid        = takenByUid
        )
    }
}
