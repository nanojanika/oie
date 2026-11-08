package ee.nano.sync

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

import dev.gitlive.firebase.firestore.FirebaseFirestore
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class DependentLocalCleanup(
    private val scope: CoroutineScope,
    private val profileManager: ProfileSyncManager,
    private val localDataWipe: ILocalDataWipe,
    private val hooks: Hooks
) {

    class Hooks(
        val removeListeners: (String) -> Unit,
        val cancelReminders: suspend (String) -> Unit,
        val forgetSyncedData: (String) -> Unit,
        val db: () -> FirebaseFirestore,
        val setLastError: (String) -> Unit,
        val toListAgain: (String) -> Boolean = { false },
    )

    private val resumedDependentDeletions = mutableSetOf<String>()
    private val dependentCleanupsRunning = mutableSetOf<String>()
    private val resumedLock = SynchronizedObject()
    private val cleanupsLock = SynchronizedObject()

    fun onSignedIn() {
        synchronized(resumedLock) { resumedDependentDeletions.clear() }
    }

    suspend fun cleanUpOrRememberRemoved(parentUid: String, depId: String) {
        if (!cleanUpDependentLocally(depId)) profileManager.rememberRemovedDependent(parentUid, depId)
    }

    fun skipDeletingDependent(uid: String): Boolean {
        if (uid !in profileManager.deletingDependentIds.value) return false
        AppLog.i(TAG) { "Write skipped: the dependent is being deleted" }
        return true
    }

    private suspend fun cleanUpDependentLocally(depId: String): Boolean {
        hooks.removeListeners(depId)
        var cleaned = true
        try {
            hooks.cancelReminders(depId)
            localDataWipe.deleteAllForTarget(depId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Dependent local cleanup failed", e)
            hooks.setLastError("sync.error.dependent_local_delete_failed")
            cleaned = false
        }
        hooks.forgetSyncedData(depId)
        return cleaned
    }

    fun onDependentRemovedRemotely(parentUid: String, depId: String) {
        if (hooks.toListAgain(depId)) {
            AppLog.i(TAG) { "Dependent local cleanup held: it is listed again after a failed account deletion" }
            return
        }
        if (!synchronized(cleanupsLock) { dependentCleanupsRunning.add(depId) }) return
        scope.launch {
            try {
                if (cleanUpDependentLocally(depId)) profileManager.forgetKnownDependent(parentUid, depId)
            } finally {
                synchronized(cleanupsLock) { dependentCleanupsRunning.remove(depId) }
            }
        }
    }

    fun resumeDependentDeletion(parentUid: String, depId: String) {
        if (profileManager.isDeletingHere(depId)) return
        if (!synchronized(resumedLock) { resumedDependentDeletions.add(depId) }) return
        val db = hooks.db()
        scope.launch {
            profileManager.resumeDependentDeletion(db, parentUid, depId) {
                cleanUpOrRememberRemoved(parentUid, it)
            }
        }
    }

    private companion object {
        const val TAG = "SyncService"
    }
}
