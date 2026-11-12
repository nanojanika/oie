package ee.nano.sync

import dev.gitlive.firebase.firestore.FirebaseFirestore
import ee.nano.data.remote.toAccountDeletionRequest
import ee.nano.data.remote.toRoleChangeRequest
import ee.nano.util.AppLog

internal class ChildRequestListeners(
    private val listenerManager: FirestoreListenerManager,
    private val relationManager: RelationSyncManager,
    private val systemNotifier: SystemMessageNotifier,
    private val db: () -> FirebaseFirestore,
    newRetry: (register: (String) -> Unit) -> ChildRecordListenersRetry
) {
    private val retry = newRetry { listen(it) }

    fun listen(childUid: String) {
        listenToAccountDeletionRequest(childUid)
        listenToRoleChangeRequest(childUid)
    }

    fun remove(childUid: String) {
        retry.forget(childUid)
        listenerManager.removeAccountDeletionListener(childUid)
        listenerManager.removeRoleChangeRequestListener(childUid)
        relationManager.updateRoleChangeRequests { list -> list.filter { it.uid != childUid } }
        relationManager.updateAccountDeletionRequests { list -> list.filter { it.uid != childUid } }
    }

    fun retry(givenUpOnly: Boolean) = retry.retry(givenUpOnly)

    fun reset() = retry.reset()

    private fun listenToRoleChangeRequest(childUid: String) {
        listenerManager.listenToRoleChangeRequest(db(), childUid) { doc, err ->
            if (err != null) {
                AppLog.w(TAG, "roleChangeRequests listener failed", err) { childUid }
                retry.failed(SyncTarget.Child(childUid))
                return@listenToRoleChangeRequest
            }
            if (doc == null) return@listenToRoleChangeRequest
            retry.delivered(SyncTarget.Child(childUid))
            val req = if (doc.exists) doc.toRoleChangeRequest() else null
            relationManager.updateRoleChangeRequests { upsertRoleChangeRequest(it, childUid, req) }
        }
    }

    private fun listenToAccountDeletionRequest(childUid: String) {
        listenerManager.listenToAccountDeletionRequest(db(), childUid) { doc, err ->
            if (err != null) {
                AppLog.w(TAG, "accountDeletionRequests listener failed", err) { childUid }
                retry.failed(SyncTarget.Child(childUid))
                return@listenToAccountDeletionRequest
            }
            if (doc == null) return@listenToAccountDeletionRequest
            retry.delivered(SyncTarget.Child(childUid))
            val req = if (doc.exists) doc.toAccountDeletionRequest() else null
            val before = relationManager.updateAccountDeletionRequests { upsertAccountDeletionRequest(it, childUid, req) }
            if (req != null && before.none { it.uid == childUid }) systemNotifier.showSystemNotification("delete_request", req.nickname, childUid)
        }
    }

    private companion object {
        const val TAG = "SyncService"
    }
}
