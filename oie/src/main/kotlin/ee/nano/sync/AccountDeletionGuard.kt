package ee.nano.sync

import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger

class AccountDeletionGuard(
    marker: AccountDeletionMarker? = null,
    internal val deletedMarks: DeletedMarksBackup? = null,
) {
    internal val markers = DeletionMarkerRun(marker)

    internal val deletedDocuments = AccountDeletionDocuments()

    internal val lock = Mutex()
    internal val runningState = MutableStateFlow(false)
    internal val started = AtomicInteger(0)
    private val writesInFlight = AtomicInteger(0)
    internal val writeBacks = WriteBacks()
    val running: StateFlow<Boolean> = runningState.asStateFlow()

    @Volatile internal var remoteUnfinished = false

    @Volatile var accountDeleted = false
        private set

    @Volatile var localDataLeft = false
        private set

    internal inline fun <T> runIfFree(refused: T, noinline onRemoteUnfinished: () -> Unit = {}, block: () -> T): T {
        var replan = false
        try {
            return lock.runIfFree(refused) {
                remoteUnfinished = true
                markers.reset()
                runningState.value = true
                started.incrementAndGet()
                try {
                    block()
                } finally {
                    replan = remoteUnfinished
                    if (replan) markers.endedUnfinished()
                    if (!replan && markers.phase == AccountDeletionMarker.Phase.LOCAL) localWipeFailed()
                    markers.reset()
                    runningState.value = false
                    remoteUnfinished = false
                }
            }
        } finally {
            if (replan) replanAfterUnfinished(onRemoteUnfinished)
        }
    }

    @OptIn(DelicateCoroutinesApi::class)
    fun finishInterrupted(
        scope: CoroutineScope,
        onRemoteUnfinished: () -> Unit,
        finish: suspend (AccountDeletionMarker.State) -> Unit,
    ): Boolean {
        val state = markers.read()
        if (state == null || !lock.tryLock()) return false
        val remote = state.phase == AccountDeletionMarker.Phase.REMOTE || state.uid == null
        remoteUnfinished = remote
        if (!remote) {
            accountDeleted = true
            deletedMarks?.clear()
            if (state.phase == AccountDeletionMarker.Phase.LOCAL) localDataLeft = true
        }
        runningState.value = true
        started.incrementAndGet()
        AppLog.w(TAG, "An account deletion was interrupted (${state.phase}); finishing it before anything syncs")
        scope.launch(start = CoroutineStart.ATOMIC) {
            var replan = false
            try {
                finish(state)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Finishing the interrupted account deletion failed", e)
            } finally {
                replan = remoteUnfinished
                if (replan) markers.clear()
                remoteUnfinished = false
                runningState.value = false
                lock.unlock()
                if (replan) replanAfterUnfinished(onRemoteUnfinished)
            }
        }
        return true
    }

    internal fun replanAfterUnfinished(onRemoteUnfinished: () -> Unit) {
        try {
            onRemoteUnfinished()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Replanning the reminders after an unfinished account deletion failed", e)
        }
    }

    fun since(): Since {
        val count = started.get()
        return Since(this, if (runningState.value) NEVER_CLEAR else count)
    }

    internal suspend fun awaitWritesBeforeReading(pendingWrites: suspend () -> Unit) {
        withTimeoutOrNull(GUARDED_WRITES_WAIT_MS) {
            while (writesInFlight.get() > 0 || writeBacks.pending()) delay(WRITES_POLL_MS)
        } ?: throw WritesInFlightException()
        val acknowledged = try {
            withTimeoutOrNull(PENDING_WRITES_WAIT_MS) { pendingWrites() } != null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Waiting for the pending writes failed; deleting anyway", e)
            true
        }
        if (!acknowledged) AppLog.w(TAG, "Pending writes not acknowledged after $PENDING_WRITES_WAIT_MS ms; deleting anyway")
    }

    fun flushWhenReleased(scope: CoroutineScope, flush: () -> Unit) {
        scope.launch {
            running.first { !it }
            flush()
        }
    }

    internal fun remoteFinished() {
        remoteUnfinished = false
        accountDeleted = true
        markers.remoteFinished()
        deletedMarks?.clear()
    }

    internal fun interruptedPastRemote(uid: String) {
        remoteUnfinished = false
        accountDeleted = true
        localDataLeft = true
        markers.write(AccountDeletionMarker.Phase.LOCAL, uid)
        deletedMarks?.clear()
    }

    internal fun localWipeFailed() {
        localDataLeft = true
    }

    internal fun localWiped(uid: String) {
        localDataLeft = false
        markers.wiped(uid)
    }

    class Since internal constructor(private val guard: AccountDeletionGuard, private val mark: Int) {
        fun isClear(): Boolean = !guard.runningState.value && guard.started.get() == mark

        fun queueMaySend(): Boolean = isClear() && !guard.localDataLeft

        fun takenFactMaySend(hasRoomCourse: Boolean): Boolean =
            !guard.accountDeleted || (hasRoomCourse && !guard.localDataLeft)

        suspend fun <T> writeIfClear(write: suspend () -> T): T? {
            guard.writesInFlight.incrementAndGet()
            try {
                return if (isClear()) write() else null
            } finally {
                guard.writesInFlight.decrementAndGet()
            }
        }

        fun <T> issueIfClear(issue: () -> T): T? {
            guard.writesInFlight.incrementAndGet()
            try {
                return if (queueMaySend()) issue() else null
            } finally {
                guard.writesInFlight.decrementAndGet()
            }
        }
    }

    internal class WritesInFlightException : java.io.IOException("Writes still in flight after $GUARDED_WRITES_WAIT_MS ms")

    private companion object {
        const val TAG = "AccountDeletionGuard"
        const val NEVER_CLEAR = -1
        const val WRITES_POLL_MS = 50L
        const val GUARDED_WRITES_WAIT_MS = 10_000L
        const val PENDING_WRITES_WAIT_MS = 10_000L
    }
}
