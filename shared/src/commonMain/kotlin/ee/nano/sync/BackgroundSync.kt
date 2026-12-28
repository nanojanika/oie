package ee.nano.sync

import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.SyncAuthState
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

internal fun syncBacklog(
    syncAuth: SyncAuthState,
    profileStore: IUserProfileRepository,
    outbox: IOutboxRepository,
    pendingCleanups: IPendingCleanupRepository,
): Flow<Int?> = combine(
    syncAuth.currentUid,
    profileStore.profileFlow,
    outbox.observePendingCount(),
    pendingCleanups.observePendingRemoteCleanups()
) { uid, profile, pendingRows, cleanups ->
    when {
        uid == null -> null
        profile.isInactive -> 0
        else -> pendingRows + cleanups.size
    }
}

internal enum class BackgroundSyncOutcome {
    CLEAR,

    LEFT,

    RETRY,

    FAILED,
}

internal suspend fun runBacklogDrains(drains: List<BacklogDrain>, awaitReady: suspend () -> Unit): BackgroundSyncOutcome {
    awaitReady()
    val results = drains.map { drain ->
        try {
            drain.drain()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(BACKGROUND_SYNC_TAG, "sync backlog drain failed", e)
            null
        }
    }
    return when {
        null in results -> BackgroundSyncOutcome.FAILED
        DrainResult.RETRY in results -> BackgroundSyncOutcome.RETRY
        DrainResult.LEFT in results -> BackgroundSyncOutcome.LEFT
        else -> BackgroundSyncOutcome.CLEAR
    }
}

internal suspend fun awaitBackgroundSyncReady(syncAuth: SyncAuthState, children: LinkedChildrenData, dependents: DependentsData) {
    syncAuth.awaitCurrentUid(BackgroundSyncCadence.READY_TIMEOUT) ?: return
    withTimeoutOrNull(BackgroundSyncCadence.READY_TIMEOUT) {
        children.linkedChildrenLoaded.first { it }
        dependents.dependentsSettled.first { it }
    }
}

internal object BackgroundSyncCadence {
    const val FIRST_RUN_DELAY_SECONDS = 30L
    const val BACKOFF_SECONDS = 30L
    const val PERIOD_SECONDS = 15L * 60L
    const val MAX_BACKOFF_SECONDS = 5L * 60L * 60L
    val READY_TIMEOUT = 20.seconds

    fun onBackground(backlog: Int?, remindersPlanned: Boolean): Long? = when {
        backlog != null && backlog > 0 -> FIRST_RUN_DELAY_SECONDS
        remindersPlanned -> PERIOD_SECONDS
        else -> null
    }

    fun afterRun(outcome: BackgroundSyncOutcome?, attempt: Int, remindersPlanned: Boolean): Long? {
        val sync = when (outcome) {
            BackgroundSyncOutcome.CLEAR, BackgroundSyncOutcome.LEFT -> null
            BackgroundSyncOutcome.RETRY, null -> minOf(backoffSeconds(attempt), PERIOD_SECONDS)
            BackgroundSyncOutcome.FAILED -> PERIOD_SECONDS
        }
        val reminders = if (remindersPlanned) PERIOD_SECONDS else null
        return listOfNotNull(sync, reminders).minOrNull()
    }

    fun backoffSeconds(attempt: Int): Long = minOf(BACKOFF_SECONDS shl attempt.coerceIn(0, MAX_DOUBLINGS), MAX_BACKOFF_SECONDS)

    private const val MAX_DOUBLINGS = 10
}

private const val BACKGROUND_SYNC_TAG = "SyncWorker"
