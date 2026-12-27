package ee.nano.sync

import dev.gitlive.firebase.firestore.DocumentReference
import ee.nano.util.IClock
import dev.gitlive.firebase.firestore.FirebaseFirestore
import ee.nano.data.remote.FirestoreFields
import ee.nano.data.remote.medicationEntryToFirestore
import ee.nano.data.remote.medicationRecordToFirestore
import ee.nano.data.remote.medicationTakenLogToFirestore
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ee.nano.util.AppLog
import ee.nano.util.DateUtils

class MedicationSyncManager(
    private val scope: CoroutineScope,
    private val clock: IClock,
    private val onSent: (SentRecord) -> Unit = {},
    private val onSuperseded: () -> Unit = {},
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
        _childrenMedicationEntries.update { it + (childUid to items) }
    }

    fun setChildrenMedicationRecords(childUid: String, items: List<MedicationRecord>) {
        _childrenMedicationRecords.update { it + (childUid to items) }
    }

    fun setChildrenMedicationTakenLogs(childUid: String, items: List<MedicationTakenLog>) {
        _childrenMedicationTakenLogs.update { it + (childUid to items) }
    }

    fun setOwnMedicationEntries(items: List<MedicationEntry>) { _remoteOwnMedicationEntries.value = items }
    fun setOwnMedicationRecords(items: List<MedicationRecord>) { _remoteOwnMedicationRecords.value = items }
    fun setOwnMedicationTakenLogs(items: List<MedicationTakenLog>) { _remoteOwnMedicationTakenLogs.value = items }

    fun setDependentMedicationEntries(dependentId: String, items: List<MedicationEntry>) {
        _dependentMedicationEntries.update { it + (dependentId to items) }
    }

    fun setDependentMedicationRecords(dependentId: String, items: List<MedicationRecord>) {
        _dependentMedicationRecords.update { it + (dependentId to items) }
    }

    fun setDependentMedicationTakenLogs(dependentId: String, items: List<MedicationTakenLog>) {
        _dependentMedicationTakenLogs.update { it + (dependentId to items) }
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
        _childrenMedicationEntries.update { it - childUid }
        _childrenMedicationRecords.update { it - childUid }
        _childrenMedicationTakenLogs.update { it - childUid }
    }

    fun onDependentRemoved(dependentId: String) {
        _dependentMedicationEntries.update { it - dependentId }
        _dependentMedicationRecords.update { it - dependentId }
        _dependentMedicationTakenLogs.update { it - dependentId }
    }

    fun uploadMedicationRecord(db: FirebaseFirestore, currentUid: String, uid: String, record: MedicationRecord, isDependent: Boolean) {
        val doc = db.marksRoot(currentUid, uid, isDependent).collection("medicationRecords").document(record.id.toString())
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                doc.set(medicationRecordToFirestore(record)).await()
                onSent(SentRecord.Record(record))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWriteFailure("MedicationRecord upload failed", e, doc, record.updatedAt)
            }
        }
    }

    suspend fun uploadMedicationRecordAwait(db: FirebaseFirestore, currentUid: String, uid: String, record: MedicationRecord, isDependent: Boolean) {
        db.marksRoot(currentUid, uid, isDependent).collection("medicationRecords").document(record.id.toString())
            .set(medicationRecordToFirestore(record))
            .await()
    }

    suspend fun deleteMedicationRecordRemoteAwait(db: FirebaseFirestore, currentUid: String, uid: String, recordId: Long, isDependent: Boolean) {
        db.marksRoot(currentUid, uid, isDependent).collection("medicationRecords").document(recordId.toString()).delete().await()
    }

    fun uploadMedicationEntry(
        db: FirebaseFirestore,
        currentUid: String,
        uid: String,
        entry: MedicationEntry,
        record: MedicationRecord?,
        isDependent: Boolean
    ) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                writeMedicationEntry(MedicationEntryWrite(db, currentUid, uid, isDependent), entry, record)
                onSent(SentRecord.Course(entry))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val doc = db.marksRoot(currentUid, uid, isDependent).collection("medicationEntries").document((entry.remoteId ?: entry.id).toString())
                logWriteFailure("MedicationEntry upload failed", e, doc, entry.updatedAt)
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
    ) = writeMedicationEntry(MedicationEntryWrite(db, currentUid, uid, isDependent), entry, record)

    private class MedicationEntryWrite(val db: FirebaseFirestore, val currentUid: String, val uid: String, val isDependent: Boolean)

    private suspend fun writeMedicationEntry(to: MedicationEntryWrite, entry: MedicationEntry, record: MedicationRecord?) {
        val targetPath = to.db.marksRoot(to.currentUid, to.uid, to.isDependent)
        targetPath.collection("medicationEntries").document((entry.remoteId ?: entry.id).toString())
            .setKeepingForeignAuthor(medicationEntryToFirestore(entry, DateUtils.today(clock)), to.currentUid)
        if (record != null) {
            try {
                val recordRef = targetPath.collection("medicationRecords").document(record.id.toString())
                val existing = recordRef.get().await()
                if (!existing.exists) {
                    recordRef.set(medicationRecordToFirestore(record)).await()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWriteFailure("Auto-upload medication record failed", e)
            }
        }
    }

    suspend fun updateCourseStatusAwait(marksRoot: DocumentReference, courseId: Long, status: MedicationStatus, derivedFrom: Long) {
        marksRoot.collection("medicationEntries").document(courseId.toString())
            .update(mapOf(FirestoreFields.STATUS to status.name, FirestoreFields.STATUS_BASE to derivedFrom))
            .await()
    }

    suspend fun deleteMedicationEntryRemoteAwait(db: FirebaseFirestore, currentUid: String, uid: String, entryId: Long, isDependent: Boolean) {
        db.marksRoot(currentUid, uid, isDependent).collection("medicationEntries").document(entryId.toString()).delete().await()
    }

    suspend fun uploadMedicationTakenLogAwait(db: FirebaseFirestore, currentUid: String, uid: String, log: MedicationTakenLog, isDependent: Boolean) {
        val targetPath = db.marksRoot(currentUid, uid, isDependent)
        val factId = medicationTakenFactId(log.medicationEntryId, log.date)
        targetPath.collection("medicationTakenLogs").document(factId.toString())
            .set(medicationTakenLogToFirestore(log))
            .await()
    }

    suspend fun deleteMedicationTakenLogRemoteAwait(db: FirebaseFirestore, currentUid: String, uid: String, logId: Long, isDependent: Boolean) {
        db.marksRoot(currentUid, uid, isDependent).collection("medicationTakenLogs").document(logId.toString()).delete().await()
    }

    private suspend fun logWriteFailure(what: String, e: Exception, doc: DocumentReference, stamp: Long) {
        if (e.isPermissionDenied() && doc.holdsNewerThan(stamp)) {
            AppLog.i(TAG) { "$what: the server holds a newer edit" }
            onSuperseded()
        } else {
            logWriteFailure(what, e)
        }
    }

    private fun logWriteFailure(what: String, e: Exception) {
        AppLog.w(TAG, what, e)
        if (e.isPermissionDenied()) onWriteRejected()
    }

    companion object {
        private const val TAG = "MedicationSyncManager"
    }
}
