package ee.nano.analysis

import ee.nano.util.AppLog
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class AnalysisOrchestrator(private val scope: CoroutineScope) {

    private val lock = SynchronizedObject()
    private var latestRequestId: Long = 0L
    private var job: Job? = null
    private val fetchMutex = Mutex()

    fun loadAnalysis(fetcher: suspend () -> Unit) {
        val newJob = synchronized(lock) {
            latestRequestId += 1
            val requestId = latestRequestId
            job?.cancel()
            scope.launch(start = CoroutineStart.LAZY) { run(requestId, fetcher) }
                .also { job = it }
        }
        newJob.start()
    }

    private suspend fun run(requestId: Long, fetcher: suspend () -> Unit) {
        try {
            fetchMutex.withLock { fetcher() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppLog.w(TAG, "Analysis load failed", e)
        } finally {
            synchronized(lock) {
                if (requestId == latestRequestId) {
                    job = null
                }
            }
        }
    }

    fun cancel() {
        synchronized(lock) {
            latestRequestId += 1
            job?.cancel()
        }
    }

    private companion object {
        const val TAG = "AnalysisOrchestrator"
    }
}
