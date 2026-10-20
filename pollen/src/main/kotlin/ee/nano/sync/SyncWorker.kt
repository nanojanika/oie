package ee.nano.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.SyncAuthState
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

internal enum class DrainResult {
    CLEAR,

    LEFT,

    RETRY
}

internal fun interface BacklogDrain {
    suspend fun drain(): DrainResult
}

internal class SyncWorker(
    context: Context,
    params: WorkerParameters,
    private val drains: List<BacklogDrain>,
    private val awaitReady: suspend () -> Unit,
    private val stopSafetyNet: () -> Unit
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        awaitReady()
        val results = drains.map { drain ->
            try {
                drain.drain()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "sync backlog drain failed", e)
                null
            }
        }
        return when {
            null in results -> Result.failure()
            DrainResult.RETRY in results -> if (runAttemptCount >= MAX_ATTEMPTS) Result.failure() else Result.retry()
            DrainResult.LEFT in results -> {
                stopSafetyNet()
                Result.success()
            }
            else -> Result.success()
        }
    }

    companion object {
        private const val TAG = "SyncWorker"

        const val MAX_ATTEMPTS = 10

        const val READY_TIMEOUT_MILLIS = 20_000L
    }
}

internal suspend fun awaitSyncReady(syncAuth: SyncAuthState, children: LinkedChildrenData, dependents: DependentsData) {
    syncAuth.awaitCurrentUid(SyncWorker.READY_TIMEOUT_MILLIS) ?: return
    withTimeoutOrNull(SyncWorker.READY_TIMEOUT_MILLIS) {
        children.linkedChildrenLoaded.first { it }
        dependents.dependentsSettled.first { it }
    }
}

internal class SyncWorkerFactory(
    private val drains: List<BacklogDrain>,
    private val awaitReady: suspend () -> Unit,
    private val stopSafetyNet: () -> Unit
) : WorkerFactory() {
    override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker? =
        if (workerClassName == SyncWorker::class.java.name) {
            SyncWorker(appContext, workerParameters, drains, awaitReady, stopSafetyNet)
        } else {
            null
        }
}
