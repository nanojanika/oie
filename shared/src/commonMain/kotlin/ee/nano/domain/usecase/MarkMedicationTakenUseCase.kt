package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.canMarkTakenOn
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.util.AppLog
import ee.nano.util.DateUtils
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
        if (!canMarkOn(date)) {
            AppLog.w(TAG, "Taken mark refused: the day is after today") { "entry $entryId" }
            return
        }
        if (medications.getMedicationTakenLogForDate(entryId, date, targetUid) != null) return
        val entry = medications.getMedicationEntry(entryId) ?: run {
            AppLog.w(TAG, "Taken mark skipped: no stored course") { "entry $entryId" }
            return
        }
        val fact = stampedFact(entry.remoteId ?: entryId, date, takenByUid())

        medications.insertMedicationTakenLog(fact.copy(id = 0, medicationEntryId = entryId))

        remoteWrites.uploadOwnTakenFact(fact, targetUid)

        if (entry.startDate == entry.endDate) {
            remoteWrites.queueMedicationStatus(entry, MedicationStatus.COMPLETED)
            medications.updateMedicationStatus(entryId, MedicationStatus.COMPLETED)
            onCourseCompleted(entry)
        }
    }

    fun canMarkOn(date: String): Boolean = canMarkTakenOn(date, DateUtils.today(clock))

    fun stampedFact(canonicalEntryId: Long, date: String, takenByUid: String?): MedicationTakenLog =
        takenFact(canonicalEntryId, date, takenByUid).copy(takenAt = clock.nowMillis())

    companion object {
        private const val TAG = "MarkMedicationTaken"

        fun takenFact(canonicalEntryId: Long, date: String, takenByUid: String?) = MedicationTakenLog(
            id                = medicationTakenFactId(canonicalEntryId, date),
            medicationEntryId = canonicalEntryId,
            date              = date,
            takenByUid        = takenByUid
        )
    }
}
