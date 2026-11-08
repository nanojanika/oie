package ee.nano.sync

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

import dev.gitlive.firebase.firestore.FirebaseFirestore
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.util.AppLog
import ee.nano.util.IClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class DependentLocalCleanup(
    private val scope: CoroutineScope,
    private val profileManager: ProfileSyncManager,
    private val localDataWipe: ILocalDataWipe,
    private val hooks: Hooks,
    private val holds: RemovedDependentHolds? = null,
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
        if (cleanUpDependentLocally(depId)) holds?.release(depId) else profileManager.rememberRemovedDependent(parentUid, depId)
    }

    fun onDependentListed(depId: String) {
        val holds = holds ?: return
        if (holds.release(depId)) holds.replanReminders()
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
                if (isListed(depId)) return@launch
                val holds = holds
                if (holds != null && holds.holds(depId, profileManager.wasSeenDeleting(depId)) { hasUnsent(depId) }) {
                    if (isListed(depId)) {
                        onDependentListed(depId)
                        return@launch
                    }
                    holdLocally(depId)
                    if (isListed(depId)) {
                        holds.release(depId)
                        holds.relisten(depId)
                        holds.replanReminders()
                    }
                    return@launch
                }
                if (cleanUpDependentLocally(depId)) {
                    profileManager.forgetKnownDependent(parentUid, depId)
                    holds?.release(depId)
                }
            } finally {
                synchronized(cleanupsLock) { dependentCleanupsRunning.remove(depId) }
            }
        }
    }

    private suspend fun hasUnsent(depId: String): Boolean = try {
        localDataWipe.hasUnsentForTarget(depId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.w(TAG, "Reading a removed dependent's unsent rows failed; holding its cleanup", e)
        true
    }

    private fun isListed(depId: String) = profileManager.dependents.value.any { it.id == depId }

    private suspend fun holdLocally(depId: String) {
        hooks.removeListeners(depId)
        try {
            hooks.cancelReminders(depId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Cancelling a held dependent's reminders failed", e)
        }
        hooks.forgetSyncedData(depId)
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

internal class RemovedDependentHolds(
    private val store: IPersonCacheRepository,
    private val clock: IClock,
    val replanReminders: () -> Unit = {},
    val relisten: (String) -> Unit = {},
) {
    fun heldSince(id: String): Long? = store.removedDependentHeldSince(id)

    fun hold(id: String) = store.holdRemovedDependent(id, clock.nowMillis())

    suspend fun holds(id: String, seenDeleting: Boolean, unsent: suspend () -> Boolean): Boolean {
        val since = heldSince(id)
        return when {
            seenDeleting -> false
            since != null -> !expired(since).also { ended ->
                if (ended) AppLog.i(TAG) { "Dependent removal hold ended: still gone after $HOLD_DAYS days" }
            }
            else -> unsent().also { held ->
                if (held) {
                    hold(id)
                    AppLog.i(TAG) { "Dependent local cleanup held: unsent rows here, and it may be listed again" }
                }
            }
        }
    }

    fun release(id: String): Boolean {
        if (store.removedDependentHeldSince(id) == null) return false
        store.releaseRemovedDependent(id)
        return true
    }

    fun expired(since: Long): Boolean = clock.nowMillis() - since >= HOLD_MILLIS

    companion object {
        const val HOLD_DAYS = 30L
        const val HOLD_MILLIS = HOLD_DAYS * 24 * 60 * 60 * 1000

        private const val TAG = "SyncService"
    }
}
