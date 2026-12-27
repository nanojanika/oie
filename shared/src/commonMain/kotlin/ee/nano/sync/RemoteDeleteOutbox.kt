package ee.nano.sync

import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.sync.DiaryRemoteWrites
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.SyncedCollection
import ee.nano.domain.sync.SyncedCollection.DIARY_ENTRIES
import ee.nano.domain.sync.SyncedCollection.MEDICATION_ENTRIES
import ee.nano.domain.sync.SyncedCollection.MEDICATION_RECORDS
import ee.nano.domain.sync.SyncedCollection.MEDICATION_TAKEN_LOGS
import ee.nano.domain.sync.SyncedCollection.QUICK_MARKS
import ee.nano.domain.sync.SyncedCollection.SYMPTOM_MARKS
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock

internal class RemoteDeleteOutbox(
    private val scope: CoroutineScope,
    private val pendingCleanups: IPendingCleanupRepository,
    private val writes: RemoteDeletes,
    private val mirror: SyncedMirror,
    private val clock: () -> Long,
    private val onSent: (Exception?) -> Unit
) {

    private val order = writes.order.lock

    private val liveSends = HashMap<Long, Deferred<Exception?>>()

    fun queueRemoteDelete(kind: String, remoteId: Long, targetUid: String?, sendTo: String?) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val tombstone = PendingRemoteCleanup.tombstone(kind, remoteId, targetUid, clock())
            var rowId: Long? = null
            val sending = order.withLock {
                rowId = attempt("tombstone $kind not queued") { insertPendingRemoteCleanup(tombstone) }
                sendTo?.let { issue(kind, it, remoteId, targetUid) }?.also { send -> rowId?.let { liveSends[it] = send } }
            } ?: return@launch
            settle(tombstone, rowId, sending)
        }
    }

    suspend fun deleteRowsAndQueue(kind: String, targetUid: String?, sendTo: () -> String?, deleteRows: suspend () -> List<Long>) {
        val sends = order.withLock {
            val tombstones = mutableListOf<PendingRemoteCleanup>()
            val rowIds = pendingCleanups.insertPendingRemoteCleanupsAfter {
                tombstones += deleteRows().map { PendingRemoteCleanup.tombstone(kind, it, targetUid, clock()) }
                tombstones
            }
            val uid = if (rowIds.isEmpty()) null else sendTo()
            if (uid == null) {
                emptyList()
            } else {
                tombstones.zip(rowIds) { tombstone, rowId ->
                    LiveSend(tombstone, rowId, issue(kind, uid, tombstone.loserId, targetUid)).also { liveSends[rowId] = it.sending }
                }
            }
        }
        sends.forEach { scope.launch(start = CoroutineStart.UNDISPATCHED) { settle(it.tombstone, it.rowId, it.sending) } }
    }

    private class LiveSend(val tombstone: PendingRemoteCleanup, val rowId: Long, val sending: Deferred<Exception?>)

    private suspend fun settle(tombstone: PendingRemoteCleanup, rowId: Long?, sending: Deferred<Exception?>) {
        val failure = try {
            sending.await()
        } finally {
            withContext(NonCancellable) { rowId?.let { order.withLock { liveSends.remove(it) } } }
        }
        when (failure) {
            null -> {
                rowId?.let { attempt("tombstone not removed") { deletePendingRemoteCleanup(it) } }
                onSent(null)
            }
            else -> {
                log("remote delete ${tombstone.kind} failed", failure) { "id ${tombstone.loserId}" }
                if (rowId == null) order.withLock { attempt("tombstone ${tombstone.kind} not queued") { insertPendingRemoteCleanup(tombstone) } }
                onSent(failure)
            }
        }
    }

    fun forgetRemoteDelete(kind: String, remoteId: Long, targetUid: String?, upload: () -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                dropRemoteDelete(kind, remoteId, targetUid)
            } finally {
                upload()
            }
        }
    }

    suspend fun dropRemoteDelete(kind: String, remoteId: Long, targetUid: String?) {
        val _ = order.withLock {
            attempt("tombstone $kind not dropped", { "id $remoteId" }) { deletePendingRemoteCleanups(kind, remoteId, targetUid) }
        }
    }

    fun forgetRemoteDeleteUnlessKept(kind: String, remoteId: Long, targetUid: String?, keptBeside: List<Long>, upload: () -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            order.withLock {
                val kept = keptBeside.isNotEmpty() && try {
                    val queued = pendingCleanups.getPendingRemoteCleanups()
                    keptBeside.any { id -> queued.none { it.kind == kind && it.loserId == id && it.targetUid == targetUid } }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log("tombstones not read", e)
                    false
                }
                if (kept) return@withLock
                val _ = attempt("tombstone $kind not dropped", { "id $remoteId" }) { deletePendingRemoteCleanups(kind, remoteId, targetUid) }
                upload()
            }
        }
    }

    suspend fun sendQueued(tombstone: PendingRemoteCleanup, uid: String): Boolean {
        val serverStamp = mirror.restoredCopyStamp(tombstone, uid)
        if (serverStamp != null && serverStamp > tombstone.survivorId) {
            AppLog.i(SYNC_VIEW_MODEL_LOG_TAG) { "restored ${tombstone.kind} ${tombstone.loserId} dropped: the server holds a newer copy" }
            return true
        }
        val sending = order.withLock {
            if (!pendingCleanups.pendingRemoteCleanupExists(tombstone.id)) return false
            liveSends[tombstone.id]?.let { return@withLock it }
            val copyStamp = mirror.updatedAtOf(tombstone.kind, tombstone.targetUid, tombstone.loserId)
            if (copyStamp != null && copyStamp > tombstone.survivorId) return true
            issue(tombstone.kind, uid, tombstone.loserId, tombstone.targetUid)
        }
        sending.await()?.let { throw it }
        onSent(null)
        return true
    }

    private fun issue(kind: String, uid: String, remoteId: Long, targetUid: String?): Deferred<Exception?> {
        writes.order.noteDeleteIssued(Tombstone(kind, targetUid, remoteId))
        return scope.async(start = CoroutineStart.UNDISPATCHED) {
            try {
                writes.send(kind, uid, remoteId)
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e
            }
        }
    }

    private suspend fun <T> attempt(what: String, detail: (() -> String)? = null, action: suspend IPendingCleanupRepository.() -> T): T? = try {
        pendingCleanups.action()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log(what, e, detail)
        null
    }

    private fun log(what: String, e: Exception, detail: (() -> String)? = null) {
        AppLog.w(SYNC_VIEW_MODEL_LOG_TAG, what, e, detail)
    }
}

internal fun collectionOf(kind: String): SyncedCollection = when (kind) {
    PendingRemoteCleanup.KIND_DELETE_QUICK_MARK -> QUICK_MARKS
    PendingRemoteCleanup.KIND_DELETE_SYMPTOM_MARK -> SYMPTOM_MARKS
    PendingRemoteCleanup.KIND_DELETE_DIARY_ENTRY -> DIARY_ENTRIES
    PendingRemoteCleanup.KIND_DELETE_MEDICATION_ENTRY -> MEDICATION_ENTRIES
    PendingRemoteCleanup.KIND_DELETE_MEDICATION_RECORD -> MEDICATION_RECORDS
    PendingRemoteCleanup.KIND_DELETE_MEDICATION_TAKEN_LOG -> MEDICATION_TAKEN_LOGS
    else -> error("not a delete kind: $kind")
}

internal class RemoteDeletes(
    private val diaryWrites: DiaryRemoteWrites,
    private val medicationWrites: MedicationRemoteWrites,
    val order: RemoteWriteOrder = RemoteWriteOrder()
) {
    suspend fun send(kind: String, uid: String, remoteId: Long) {
        when (kind) {
            PendingRemoteCleanup.KIND_DELETE_QUICK_MARK -> diaryWrites.deleteQuickMarkRemoteAwait(uid, remoteId)
            PendingRemoteCleanup.KIND_DELETE_SYMPTOM_MARK -> diaryWrites.deleteSymptomMarkRemoteAwait(uid, remoteId)
            PendingRemoteCleanup.KIND_DELETE_DIARY_ENTRY -> diaryWrites.deleteDiaryEntryRemoteAwait(uid, remoteId)
            PendingRemoteCleanup.KIND_DELETE_MEDICATION_ENTRY -> medicationWrites.deleteMedicationEntryRemoteAwait(uid, remoteId)
            PendingRemoteCleanup.KIND_DELETE_MEDICATION_RECORD -> medicationWrites.deleteMedicationRecordRemoteAwait(uid, remoteId)
            PendingRemoteCleanup.KIND_DELETE_MEDICATION_TAKEN_LOG -> medicationWrites.deleteMedicationTakenLogRemoteAwait(uid, remoteId)
            else -> error("not a delete kind: $kind")
        }
    }
}
