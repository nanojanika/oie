package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.model.newRecordId
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.util.IClock

class MarkMedicationTakenUseCase(
    private val medications: IMedicationRepository,
    private val remoteWrites: RemoteWriteRouter,
    private val clock: IClock,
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
        val fact = stampedFact(entry?.remoteId ?: entryId, date, takenByUid())

        medications.insertMedicationTakenLog(fact.copy(id = 0, medicationEntryId = entryId))

        remoteWrites.uploadOwnTakenFact(fact, targetUid)

        if (entry != null && entry.startDate == entry.endDate) {
            medications.updateMedicationStatus(entryId, MedicationStatus.COMPLETED)
            onCourseCompleted(entry)
        }
    }

    fun stampedFact(canonicalEntryId: Long, date: String, takenByUid: String?): MedicationTakenLog =
        takenFact(canonicalEntryId, date, takenByUid).copy(takenAt = clock.nowMillis())

    fun personLog(canonicalEntryId: Long, date: String, takenByUid: String?): MedicationTakenLog = MedicationTakenLog(
        id                = newRecordId(),
        medicationEntryId = canonicalEntryId,
        date              = date,
        takenAt           = clock.nowMillis(),
        takenByUid        = takenByUid
    )

    companion object {
        fun takenFact(canonicalEntryId: Long, date: String, takenByUid: String?) = MedicationTakenLog(
            id                = medicationTakenFactId(canonicalEntryId, date),
            medicationEntryId = canonicalEntryId,
            date              = date,
            takenByUid        = takenByUid
        )
    }
}
