package ee.nano.sync

import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.SyncAuthState
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal class SyncBacklogScheduler(
    private val scope: CoroutineScope,
    private val syncAuth: SyncAuthState,
    private val profileStore: IUserProfileRepository,
    private val outbox: IOutboxRepository,
    private val pendingCleanups: IPendingCleanupRepository,
    private val workManager: () -> WorkManager
) {

    private val started = AtomicBoolean(false)

    private var scheduled: Boolean? = null

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            combine(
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
                .catch { e -> AppLog.w(TAG, "sync backlog unreadable", e) }
                .collect { backlog -> if (backlog != null) apply(backlog) }
        }
    }

    private fun apply(backlog: Int) {
        try {
            if (backlog > 0) {
                schedule()
                scheduled = true
            } else if (scheduled != false) {
                workManager().apply {
                    cancelUniqueWork(ONE_TIME_WORK_NAME)
                    cancelUniqueWork(PERIODIC_WORK_NAME)
                }
                scheduled = false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "sync work not scheduled", e)
        }
    }

    fun stopPeriodic() {
        try {
            workManager().cancelUniqueWork(PERIODIC_WORK_NAME)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "periodic sync work not cancelled", e)
        }
    }

    private fun schedule() {
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val once = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setInitialDelay(FIRST_RUN_DELAY_SECONDS, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        val periodic = PeriodicWorkRequestBuilder<SyncWorker>(PERIOD_MINUTES, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setInitialDelay(PERIOD_MINUTES, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        val work = workManager()
        work.enqueueUniqueWork(ONE_TIME_WORK_NAME, ExistingWorkPolicy.KEEP, once)
        work.enqueueUniquePeriodicWork(PERIODIC_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, periodic)
    }

    companion object {
        private const val TAG = "SyncBacklogScheduler"
        const val ONE_TIME_WORK_NAME = "sync-backlog"
        const val PERIODIC_WORK_NAME = "sync-backlog-periodic"
        const val FIRST_RUN_DELAY_SECONDS = 30L
        const val BACKOFF_SECONDS = 30L
        const val PERIOD_MINUTES = 15L
    }
}
