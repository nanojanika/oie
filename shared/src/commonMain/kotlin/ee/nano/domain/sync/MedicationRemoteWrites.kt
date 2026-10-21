package ee.nano.domain.sync

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.SentRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface MedicationRemoteWrites {
    val writeRejected: StateFlow<Boolean>

    val uploaded: Flow<SentRecord>

    fun uploadMedicationRecord(uid: String, record: MedicationRecord)
    suspend fun uploadMedicationRecordAwait(uid: String, record: MedicationRecord)
    suspend fun deleteMedicationRecordRemoteAwait(uid: String, recordId: Long)
    fun uploadMedicationEntry(uid: String, entry: MedicationEntry, record: MedicationRecord? = null, remoteOnly: Boolean = false)

    suspend fun uploadMedicationEntryAwait(uid: String, entry: MedicationEntry, record: MedicationRecord?)
    suspend fun deleteMedicationEntryRemoteAwait(uid: String, entryId: Long)

    suspend fun uploadMedicationStatusAwait(uid: String, courseId: Long, status: MedicationStatus, derivedFrom: Long)
    fun uploadMedicationTakenLog(uid: String, log: MedicationTakenLog, remoteOnly: Boolean = false)
    suspend fun uploadMedicationTakenLogAwait(uid: String, log: MedicationTakenLog)
    suspend fun deleteMedicationTakenLogRemoteAwait(uid: String, logId: Long)

    fun reportWriteRejected()
    fun dismissWriteRejected()
}
