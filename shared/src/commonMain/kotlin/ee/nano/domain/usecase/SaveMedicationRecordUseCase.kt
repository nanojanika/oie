package ee.nano.domain.usecase

import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.newRecordId
import ee.nano.domain.repository.IMedicationCatalog
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.util.IClock

class SaveMedicationRecordUseCase(
    private val catalog: IMedicationCatalog,
    private val remoteWrites: RemoteWriteRouter,
    private val clock: IClock,
) {

    suspend operator fun invoke(medication: MedicationRecord, targetUid: String?): MedicationRecord {
        val tagged = medication.copy(targetUid = targetUid)
        val existing = catalog.getMedicationByName(tagged.name, tagged.targetUid)
        val stored = if (existing != null) {
            tagged.copy(id = existing.id, updatedAt = maxOf(tagged.updatedAt, existing.updatedAt)).also { catalog.updateMedication(it) }
        } else {
            catalog.insertMedicationWithFreshId(if (tagged.id == 0L) tagged.copy(id = newRecordId(), createdAt = clock.nowMillis()) else tagged)
        }
        remoteWrites.uploadMedicationRecord(stored, targetUid)
        return stored
    }

    suspend fun update(record: MedicationRecord, targetUid: String?) {
        val tagged = record.copy(targetUid = targetUid)
        catalog.updateMedication(tagged)
        remoteWrites.uploadMedicationRecord(tagged, targetUid)
    }
}
