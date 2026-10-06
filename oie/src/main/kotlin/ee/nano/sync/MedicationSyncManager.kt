package ee.nano.sync

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import ee.nano.data.remote.createdAtForUpload
import ee.nano.data.remote.updatedAtField
import ee.nano.domain.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import ee.nano.util.AppLog

class MedicationSyncManager(
    private val scope: CoroutineScope,
    private val onSent: (SentRecord) -> Unit = {},
    private val onWriteRejected: () -> Unit = {}
) {
    private val _childrenMedicationEntries = MutableStateFlow<Map<String, List<MedicationEntry>>>(emptyMap())
    val childrenMedicationEntries: StateFlow<Map<String, List<MedicationEntry>>> = _childrenMedicationEntries.asStateFlow()

    private val _childrenMedicationRecords = MutableStateFlow<Map<String, List<MedicationRecord>>>(emptyMap())
    val childrenMedicationRecords: StateFlow<Map<String, List<MedicationRecord>>> = _childrenMedicationRecords.asStateFlow()

    private val _childrenMedicationTakenLogs = MutableStateFlow<Map<String, List<MedicationTakenLog>>>(emptyMap())
    val childrenMedicationTakenLogs: StateFlow<Map<String, List<MedicationTakenLog>>> = _childrenMedicationTakenLogs.asStateFlow()

    private val _remoteOwnMedicationEntries = MutableStateFlow<List<MedicationEntry>>(emptyList())
    val remoteOwnMedicationEntries: StateFlow<List<MedicationEntry>> = _remoteOwnMedicationEntries.asStateFlow()

    private val _remoteOwnMedicationRecords = MutableStateFlow<List<MedicationRecord>>(emptyList())
    val remoteOwnMedicationRecords: StateFlow<List<MedicationRecord>> = _remoteOwnMedicationRecords.asStateFlow()

    private val _remoteOwnMedicationTakenLogs = MutableStateFlow<List<MedicationTakenLog>>(emptyList())
    val remoteOwnMedicationTakenLogs: StateFlow<List<MedicationTakenLog>> = _remoteOwnMedicationTakenLogs.asStateFlow()

    private val _dependentMedicationEntries = MutableStateFlow<Map<String, List<MedicationEntry>>>(emptyMap())
    val dependentMedicationEntries: StateFlow<Map<String, List<MedicationEntry>>> = _dependentMedicationEntries.asStateFlow()

    private val _dependentMedicationRecords = MutableStateFlow<Map<String, List<MedicationRecord>>>(emptyMap())
    val dependentMedicationRecords: StateFlow<Map<String, List<MedicationRecord>>> = _dependentMedicationRecords.asStateFlow()

    private val _dependentMedicationTakenLogs = MutableStateFlow<Map<String, List<MedicationTakenLog>>>(emptyMap())
    val dependentMedicationTakenLogs: StateFlow<Map<String, List<MedicationTakenLog>>> = _dependentMedicationTakenLogs.asStateFlow()

    fun setChildrenMedicationEntries(childUid: String, items: List<MedicationEntry>) {
        _childrenMedicationEntries.value = _childrenMedicationEntries.value + (childUid to items)
    }

    fun setChildrenMedicationRecords(childUid: String, items: List<MedicationRecord>) {
        _childrenMedicationRecords.value = _childrenMedicationRecords.value + (childUid to items)
    }

    fun setChildrenMedicationTakenLogs(childUid: String, items: List<MedicationTakenLog>) {
        _childrenMedicationTakenLogs.value = _childrenMedicationTakenLogs.value + (childUid to items)
    }

    fun setOwnMedicationEntries(items: List<MedicationEntry>) { _remoteOwnMedicationEntries.value = items }
    fun setOwnMedicationRecords(items: List<MedicationRecord>) { _remoteOwnMedicationRecords.value = items }
    fun setOwnMedicationTakenLogs(items: List<MedicationTakenLog>) { _remoteOwnMedicationTakenLogs.value = items }

    fun setDependentMedicationEntries(dependentId: String, items: List<MedicationEntry>) {
        _dependentMedicationEntries.value = _dependentMedicationEntries.value + (dependentId to items)
    }

    fun setDependentMedicationRecords(dependentId: String, items: List<MedicationRecord>) {
        _dependentMedicationRecords.value = _dependentMedicationRecords.value + (dependentId to items)
    }

    fun setDependentMedicationTakenLogs(dependentId: String, items: List<MedicationTakenLog>) {
        _dependentMedicationTakenLogs.value = _dependentMedicationTakenLogs.value + (dependentId to items)
    }

    fun clear() {
        _childrenMedicationEntries.value = emptyMap()
        _childrenMedicationRecords.value = emptyMap()
        _childrenMedicationTakenLogs.value = emptyMap()
        clearOwn()
        _dependentMedicationEntries.value = emptyMap()
        _dependentMedicationRecords.value = emptyMap()
        _dependentMedicationTakenLogs.value = emptyMap()
    }

    fun clearOwn() {
        _remoteOwnMedicationEntries.value = emptyList()
        _remoteOwnMedicationRecords.value = emptyList()
        _remoteOwnMedicationTakenLogs.value = emptyList()
    }

    fun onChildRemoved(childUid: String) {
        _childrenMedicationEntries.value = _childrenMedicationEntries.value - childUid
        _childrenMedicationRecords.value = _childrenMedicationRecords.value - childUid
        _childrenMedicationTakenLogs.value = _childrenMedicationTakenLogs.value - childUid
    }

    fun onDependentRemoved(dependentId: String) {
        _dependentMedicationEntries.value = _dependentMedicationEntries.value - dependentId
        _dependentMedicationRecords.value = _dependentMedicationRecords.value - dependentId
        _dependentMedicationTakenLogs.value = _dependentMedicationTakenLogs.value - dependentId
    }

    fun uploadMedicationRecord(db: FirebaseFirestore, currentUid: String, uid: String, record: MedicationRecord, isDependent: Boolean) {
        scope.launch {
            try {
                marksRoot(db, currentUid, uid, isDependent).collection("medicationRecords").document(record.id.toString())
                    .set(medicationRecordPayload(record))
                    .await()
                onSent(SentRecord.Record(record))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWriteFailure("MedicationRecord upload failed", e)
            }
        }
    }

    suspend fun uploadMedicationRecordAwait(db: FirebaseFirestore, currentUid: String, uid: String, record: MedicationRecord, isDependent: Boolean) {
        marksRoot(db, currentUid, uid, isDependent).collection("medicationRecords").document(record.id.toString())
            .set(medicationRecordPayload(record) + ("createdAt" to createdAtForUpload(record.createdAt)))
            .await()
    }

    fun deleteMedicationRecordRemote(db: FirebaseFirestore, currentUid: String, uid: String, recordId: Long, isDependent: Boolean) {
        val targetPath = marksRoot(db, currentUid, uid, isDependent)
        scope.launch {
            try {
                targetPath.collection("medicationRecords").document(recordId.toString())
                    .delete()
                    .await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWriteFailure("MedicationRecord delete failed", e)
            }
        }
    }

    fun uploadMedicationEntry(
        db: FirebaseFirestore,
        currentUid: String,
        uid: String,
        entry: MedicationEntry,
        record: MedicationRecord?,
        isDependent: Boolean
    ) {
        scope.launch {
            try {
                writeMedicationEntry(MedicationEntryWrite(db, currentUid, uid, isDependent), entry, record, recordedAt = false)
                onSent(SentRecord.Course(entry))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWriteFailure("MedicationEntry upload failed", e)
            }
        }
    }

    suspend fun uploadMedicationEntryAwait(
        db: FirebaseFirestore,
        currentUid: String,
        uid: String,
        entry: MedicationEntry,
        record: MedicationRecord?,
        isDependent: Boolean
    ) = writeMedicationEntry(MedicationEntryWrite(db, currentUid, uid, isDependent), entry, record, recordedAt = true)

    private class MedicationEntryWrite(val db: FirebaseFirestore, val currentUid: String, val uid: String, val isDependent: Boolean)

    private suspend fun writeMedicationEntry(to: MedicationEntryWrite, entry: MedicationEntry, record: MedicationRecord?, recordedAt: Boolean) {
        val targetPath = marksRoot(to.db, to.currentUid, to.uid, to.isDependent)
        targetPath.collection("medicationEntries").document((entry.remoteId ?: entry.id).toString())
            .set(mapOf(
                "medicationId"        to entry.medicationId,
                "startDate"           to entry.startDate,
                "endDate"             to entry.endDate,
                "status"              to entry.status.name,
                "notes"               to entry.notes,
                "createdAt"           to if (recordedAt) createdAtForUpload(entry.createdAt) else FieldValue.serverTimestamp(),
                "reminderEnabled"     to entry.reminderEnabled,
                "reminderIntervalDays" to entry.reminderIntervalDays,
                "reminderTime"        to entry.reminderTime,
                "targetUid"           to entry.targetUid,
                "reminderType"        to entry.reminderType.name,
                "reminderWeekdays"    to entry.reminderWeekdays
            ) + updatedAtField(entry.updatedAt))
            .await()
        if (record != null) {
            try {
                val recordRef = targetPath.collection("medicationRecords").document(record.id.toString())
                val existing = recordRef.get().await()
                if (!existing.exists()) {
                    recordRef.set(medicationRecordPayload(record)).await()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWriteFailure("Auto-upload medication record failed", e)
            }
        }
    }

    fun deleteMedicationEntryRemote(db: FirebaseFirestore, currentUid: String, uid: String, entryId: Long, isDependent: Boolean) {
        val targetPath = if (isDependent) {
            db.collection("marks").document(currentUid)
                .collection("dependents").document(uid)
        } else {
            db.collection("marks").document(uid)
        }
        scope.launch {
            try {
                targetPath.collection("medicationEntries").document(entryId.toString())
                    .delete()
                    .await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWriteFailure("MedicationEntry delete failed", e)
            }
        }
    }

    suspend fun uploadMedicationTakenLogAwait(
        db: FirebaseFirestore,
        currentUid: String,
        uid: String,
        log: MedicationTakenLog,
        resolveDependent: suspend (String, String) -> Boolean
    ) {
        val isDependent = resolveDependent(uid, currentUid)
        val targetPath = if (isDependent) {
            db.collection("marks").document(currentUid)
                .collection("dependents").document(uid)
        } else {
            db.collection("marks").document(uid)
        }
        val factId = medicationTakenFactId(log.medicationEntryId, log.date)
        targetPath.collection("medicationTakenLogs").document(factId.toString())
            .set(mapOf(
                "medicationEntryId" to log.medicationEntryId,
                "date"              to log.date,
                "takenAt"           to FieldValue.serverTimestamp(),
                "takenByUid"        to log.takenByUid
            ) + updatedAtField(log.updatedAt))
            .await()
    }

    fun deleteMedicationTakenLogRemote(db: FirebaseFirestore, currentUid: String, uid: String, logId: Long, isDependent: Boolean) {
        val targetPath = if (isDependent) {
            db.collection("marks").document(currentUid)
                .collection("dependents").document(uid)
        } else {
            db.collection("marks").document(uid)
        }
        scope.launch {
            try {
                targetPath.collection("medicationTakenLogs").document(logId.toString())
                    .delete()
                    .await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWriteFailure("MedicationTakenLog delete failed", e)
            }
        }
    }

    private fun marksRoot(db: FirebaseFirestore, currentUid: String, uid: String, isDependent: Boolean) =
        if (isDependent) {
            db.collection("marks").document(currentUid)
                .collection("dependents").document(uid)
        } else {
            db.collection("marks").document(uid)
        }

    private fun medicationRecordPayload(record: MedicationRecord) = mapOf(
        "name"      to record.name,
        "dosage"    to record.dosage,
        "category"  to record.category.name,
        "icon"      to record.icon,
        "isCustom"  to record.isCustom,
        "targetUid" to record.targetUid,
        "createdAt" to FieldValue.serverTimestamp()
    ) + updatedAtField(record.updatedAt)

    private fun logWriteFailure(what: String, e: Exception) {
        AppLog.w(TAG, what, e)
        if (e.isPermissionDenied()) onWriteRejected()
    }

    companion object {
        private const val TAG = "MedicationSyncManager"
    }
}
