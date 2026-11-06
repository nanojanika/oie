@file:OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package ee.nano.sync

import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicInt

class AccountDeletionGuard {
    @PublishedApi internal val lock = Mutex()
    @PublishedApi internal val runningState = MutableStateFlow(false)
    @PublishedApi internal val started = AtomicInt(0)
    private val writesInFlight = AtomicInt(0)
    val running: StateFlow<Boolean> = runningState.asStateFlow()

    @Volatile @PublishedApi internal var remoteUnfinished = false

    internal inline fun <T> runIfFree(refused: T, noinline onRemoteUnfinished: () -> Unit = {}, block: () -> T): T {
        var replan = false
        try {
            return lock.runIfFree(refused) {
                remoteUnfinished = true
                runningState.value = true
                started.addAndFetch(1)
                try {
                    block()
                } finally {
                    runningState.value = false
                    replan = remoteUnfinished
                    remoteUnfinished = false
                }
            }
        } finally {
            if (replan) replanAfterUnfinished(onRemoteUnfinished)
        }
    }

    @PublishedApi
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
        val count = started.load()
        return Since(this, if (runningState.value) NEVER_CLEAR else count)
    }

    internal suspend fun awaitWritesBeforeReading(pendingWrites: suspend () -> Unit) {
        val writesDone = withTimeoutOrNull(REMINDER_WRITES_WAIT_MS) {
            while (writesInFlight.load() > 0) delay(WRITES_POLL_MS)
        }
        if (writesDone == null) AppLog.w(TAG, "Reminder writes still in flight after $REMINDER_WRITES_WAIT_MS ms; deleting anyway")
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

    internal fun remoteFinished() {
        remoteUnfinished = false
    }

    class Since internal constructor(private val guard: AccountDeletionGuard, private val mark: Int) {
        fun isClear(): Boolean = !guard.runningState.value && guard.started.load() == mark

        suspend fun <T> writeIfClear(write: suspend () -> T): T? {
            guard.writesInFlight.addAndFetch(1)
            try {
                return if (isClear()) write() else null
            } finally {
                guard.writesInFlight.addAndFetch(-1)
            }
        }
    }

    private companion object {
        const val TAG = "AccountDeletionGuard"
        const val NEVER_CLEAR = -1
        const val WRITES_POLL_MS = 50L
        const val REMINDER_WRITES_WAIT_MS = 10_000L
        const val PENDING_WRITES_WAIT_MS = 10_000L
    }
}
