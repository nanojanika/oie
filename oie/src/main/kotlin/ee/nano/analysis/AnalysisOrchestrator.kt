package ee.nano.analysis

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class AnalysisOrchestrator(private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)) {

    private val lock = Any()
    private var latestRequestId: Long = 0L
    private var job: Job? = null
    private val fetchMutex = Mutex()
    private val _events = MutableSharedFlow<AnalysisOrchestratorEvent>(replay = 0)
    val events = _events.asSharedFlow()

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
        var started = false
        try {
            fetchMutex.withLock {
                started = true
                _events.emit(AnalysisOrchestratorEvent.LoadStarted)
                fetcher()
            }
            val isLatest = synchronized(lock) { requestId == latestRequestId }
            if (isLatest) {
                _events.emit(AnalysisOrchestratorEvent.LoadFinished)
            } else {
                withContext(NonCancellable) { _events.emit(AnalysisOrchestratorEvent.LoadCancelled) }
            }
        } catch (e: CancellationException) {
            if (started) {
                withContext(NonCancellable) {
                    _events.emit(AnalysisOrchestratorEvent.LoadCancelled)
                }
            }
            throw e
        } catch (e: Throwable) {
            val shouldEmitFailed = synchronized(lock) { requestId == latestRequestId }
            if (shouldEmitFailed) {
                withContext(NonCancellable) {
                    _events.emit(AnalysisOrchestratorEvent.LoadFailed(e))
                }
            }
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

}

sealed class AnalysisOrchestratorEvent {
    object LoadStarted : AnalysisOrchestratorEvent()
    object LoadFinished : AnalysisOrchestratorEvent()
    object LoadCancelled : AnalysisOrchestratorEvent()
    data class LoadFailed(val error: Throwable) : AnalysisOrchestratorEvent()
}
