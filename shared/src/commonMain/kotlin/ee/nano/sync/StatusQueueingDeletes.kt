package ee.nano.sync

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class StatusQueueingDeletes(
    private val deletes: RemoteDeleteOutbox,
    private val pendingCleanups: IPendingCleanupRepository,
    private val onQueued: () -> Unit
) : RemoteDeleteQueue {

    private val statusLock = Mutex()

    override fun queueRemoteDelete(kind: String, remoteId: Long, targetUid: String?, sendTo: String?) =
        deletes.queueRemoteDelete(kind, remoteId, targetUid, sendTo)

    override suspend fun deleteRowsAndQueue(kind: String, targetUid: String?, sendTo: () -> String?, deleteRows: suspend () -> List<Long>) =
        deletes.deleteRowsAndQueue(kind, targetUid, sendTo, deleteRows)

    override fun forgetRemoteDelete(kind: String, remoteId: Long, targetUid: String?, upload: () -> Unit) =
        deletes.forgetRemoteDelete(kind, remoteId, targetUid, upload)

    override suspend fun dropRemoteDelete(kind: String, remoteId: Long, targetUid: String?) =
        deletes.dropRemoteDelete(kind, remoteId, targetUid)

    override fun forgetRemoteDeleteUnlessKept(kind: String, remoteId: Long, targetUid: String?, keptBeside: List<Long>, upload: () -> Unit) =
        deletes.forgetRemoteDeleteUnlessKept(kind, remoteId, targetUid, keptBeside, upload)

    override suspend fun queueStatusChange(courseId: Long, status: MedicationStatus, derivedFrom: Long, targetUid: String?) {
        val row = PendingRemoteCleanup.statusChange(courseId, status, derivedFrom, targetUid) ?: return
        statusLock.withLock {
            try {
                PendingRemoteCleanup.STATUS_KINDS.keys.forEach { pendingCleanups.deletePendingRemoteCleanups(it, courseId, targetUid) }
                pendingCleanups.insertPendingRemoteCleanup(row)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(SYNC_VIEW_MODEL_LOG_TAG, "status change ${row.kind} not queued", e) { "course $courseId" }
                return
            }
        }
        onQueued()
    }
}
