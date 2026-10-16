package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.medicationStatusOn
import ee.nano.domain.model.medicationTakenFactId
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
        val deleted = medications.deleteMedicationTakenLogsForEntryInRange(entryId, startDate, endDate, targetUid).onEach { log ->
            val factId = medicationTakenFactId(canonicalEntryId, log.date)
            remoteWrites.deleteMedicationTakenLogRemote(factId, targetUid)
            if (log.id != factId) remoteWrites.deleteMedicationTakenLogRemote(log.id, targetUid)
        }
        if (entry != null && deleted.any { it.date == entry.startDate }) uncompleteOneDayCourse(entry, targetUid, personName)
        return deleted
    }

    private suspend fun uncompleteOneDayCourse(entry: MedicationEntry, targetUid: String?, personName: () -> String) {
        if (entry.startDate != entry.endDate || entry.status != MedicationStatus.COMPLETED) return
        val reset = entry.copy(status = medicationStatusOn(entry.startDate, entry.endDate, DateUtils.today(clock)))
        if (reset.status == MedicationStatus.COMPLETED) return
        editCourse(reset, targetUid, personName)
    }
}
