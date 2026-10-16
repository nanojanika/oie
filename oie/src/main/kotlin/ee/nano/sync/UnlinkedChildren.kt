package ee.nano.sync

import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_CHILD
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

internal class UnlinkedChildren(
    private val localDataWipe: ILocalDataWipe,
    private val personCache: ISyncProfileStore,
) {
    private val inSession: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val generations = ConcurrentHashMap<String, Long>()
    private val sweepStarted = AtomicBoolean(false)

    operator fun contains(uid: String): Boolean = uid in inSession

    fun generation(uid: String): Long = generations[uid] ?: 0L

    fun onUnlinked(uid: String): Long {
        val generation = generations.merge(uid, 1L, Long::plus) ?: 1L
        inSession.add(uid)
        personCache.addUnlinkedChildId(uid)
        return generation
    }

    fun onListed(uid: String) {
        inSession.remove(uid)
        personCache.removeUnlinkedChildIds(setOf(uid))
    }

    fun reset() {
        inSession.clear()
        sweepStarted.set(false)
    }

    suspend fun wipeUnlinked(uid: String, generation: Long, cancelReminders: suspend () -> Unit): Boolean =
        wipe(uid, { uid in inSession && generation(uid) == generation }, cancelReminders)

    private suspend fun wipe(uid: String, stillGone: () -> Boolean, cancelReminders: suspend () -> Unit): Boolean = try {
        if (stillGone()) cancelReminders()
        if (stillGone()) localDataWipe.deleteUnlinkedChildData(uid)
        if (stillGone()) personCache.clearPerson(uid)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.w(TAG, "Unlinked child local cleanup failed", e)
        false
    }

    fun startSweep(): Boolean = sweepStarted.compareAndSet(false, true)

    suspend fun sweep(ownUid: String, isListed: (String) -> Boolean, dependents: Set<String>, cancelReminders: suspend (String) -> Unit) {
        try {
            val remembered = personCache.unlinkedChildIds()
            fun isLeftover(uid: String) = uid != ownUid && !isListed(uid) && uid !in dependents &&
                (uid in personCache.unlinkedChildIds() || personCache.getPersonType(uid) == TYPE_CHILD)
            val leftovers = localDataWipe.rowTargets().filter(::isLeftover)
            val failed = leftovers.filterNot { uid -> wipe(uid, { isLeftover(uid) }) { cancelReminders(uid) } }.toSet()
            personCache.removeUnlinkedChildIds(remembered - failed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Unlinked children sweep failed", e)
        }
    }

    private companion object {
        const val TAG = "SyncService"
    }
}
