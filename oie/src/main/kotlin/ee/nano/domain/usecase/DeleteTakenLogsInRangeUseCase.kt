package ee.nano.domain.usecase

import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.sync.RemoteWriteRouter

class DeleteTakenLogsInRangeUseCase(
    private val medications: IMedicationRepository,
    private val remoteWrites: RemoteWriteRouter,
) {

    suspend operator fun invoke(entryId: Long, startDate: String, endDate: String, targetUid: String?): List<MedicationTakenLog> {
        val entry = medications.getMedicationEntry(entryId)
        val canonicalEntryId = entry?.remoteId ?: entryId
        return medications.deleteMedicationTakenLogsForEntryInRange(entryId, startDate, endDate, targetUid).onEach { log ->
            val factId = medicationTakenFactId(canonicalEntryId, log.date)
            remoteWrites.deleteMedicationTakenLogRemote(factId, targetUid)
            if (log.id != factId) remoteWrites.deleteMedicationTakenLogRemote(log.id, targetUid)
        }
    }
}
