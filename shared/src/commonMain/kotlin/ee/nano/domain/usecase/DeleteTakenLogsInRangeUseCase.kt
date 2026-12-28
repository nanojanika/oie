package ee.nano.domain.usecase

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.model.reopenedAfterUndo
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.util.DateUtils
import ee.nano.util.IClock

class DeleteTakenLogsInRangeUseCase(
    private val medications: IMedicationRepository,
    private val remoteWrites: RemoteWriteRouter,
    private val clock: IClock,
    private val editCourse: UpdateMedicationEntryUseCase,
) {

    suspend operator fun invoke(
        entryId: Long,
        startDate: String,
        endDate: String,
        targetUid: String?,
        personName: () -> String = { "" }
    ): List<MedicationTakenLog> {
        val entry = medications.getMedicationEntry(entryId)
        val canonicalEntryId = entry?.remoteId ?: entryId
        val deleted = mutableListOf<MedicationTakenLog>()
        remoteWrites.deleteMedicationTakenLogs(targetUid) {
            deleted += medications.deleteMedicationTakenLogsForEntryInRange(entryId, startDate, endDate, targetUid)
            deleted.flatMap { log -> setOf(medicationTakenFactId(canonicalEntryId, log.date), log.id) }
        }
        if (entry != null && deleted.any { it.date == entry.startDate }) reopen(entry, entry.startDate, targetUid, personName)
        return deleted
    }

    suspend fun reopenAfterSyncedUndo(entryId: Long, date: String, targetUid: String?, personName: () -> String) {
        medications.getMedicationEntry(entryId)?.let { reopen(it, date, targetUid, personName) }
    }

    private suspend fun reopen(entry: MedicationEntry, undoneDate: String, targetUid: String?, personName: () -> String) {
        entry.reopenedAfterUndo(undoneDate, DateUtils.today(clock))?.let { editCourse(it, targetUid, personName) }
    }
}
