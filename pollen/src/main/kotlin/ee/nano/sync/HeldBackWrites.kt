package ee.nano.sync

import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

internal class HeldBackWrites(
    private val scope: CoroutineScope,
    private val target: DependentTargetResolver,
    private val order: RemoteWriteOrder,
    private val pendingCleanups: IPendingCleanupRepository,
    private val onNotSent: () -> Unit = {}
) {
    class Write(
        val uid: String,
        val currentUid: String,
        val record: Tombstone,
        val stillWanted: () -> Boolean,
        val send: (isDependent: Boolean) -> Unit
    ) {
        internal var calledAt = 0L
    }

    private val queue = Channel<Write>(Channel.UNLIMITED)
    private val started = AtomicBoolean(false)

    private val held = HashMap<Tombstone, Int>()

    fun isHolding(record: Tombstone): Boolean = synchronized(held) { record in held }

    fun route(write: Write, remoteOnly: Boolean) {
        write.calledAt = order.now()
        val known = target.known(write.uid, write.currentUid)
        val holding = isHolding(write.record)
        when {
            known != null && !holding -> write.send(known)
            remoteOnly || holding -> hold(write)
            else -> AppLog.d(TAG) { "Write left to the outbox: the person's namespace is not known yet" }
        }
    }

    private fun hold(write: Write) {
        synchronized(held) { held.merge(write.record, 1, Int::plus) }
        if (started.compareAndSet(false, true)) scope.launch { for (next in queue) send(next) }
        queue.trySend(write)
    }

    private suspend fun send(write: Write) {
        try {
            if (!write.stillWanted()) return
            val isDependent = target.resolve(write.uid, write.currentUid)
            order.lock.withLock {
                if (write.stillWanted() && !deletedSince(write)) write.send(isDependent)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is DependentTargetResolver.UserChangedException) {
                AppLog.d(TAG) { "Held write dropped: the user changed" }
            } else {
                val what = if (e is DependentTargetResolver.DependentsNotLoadedException) "Held write not sent: the dependents list has not loaded"
                else "Held write not sent"
                AppLog.w(TAG, what, e)
                onNotSent()
            }
        } finally {
            synchronized(held) { held.computeIfPresent(write.record) { _, n -> (n - 1).takeIf { it > 0 } } }
        }
    }

    private suspend fun deletedSince(write: Write): Boolean {
        val record = write.record
        return order.deleteIssuedSince(record, write.calledAt) ||
            pendingCleanups.getPendingRemoteCleanups().any { it.kind == record.kind && it.loserId == record.id && it.targetUid == record.targetUid }
    }

    private companion object {
        const val TAG = "HeldBackWrites"
    }
}
