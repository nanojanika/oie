package ee.nano.analysis

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

class AnalysisOrchestrator(private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)) {

    private companion object {
        private val DEFAULT_CONTEXT = Any()
    }

    private val lock = Any()
    private var latestRequestId: Long = 0L
    private var job: Job? = null
    private val _events = MutableSharedFlow<AnalysisOrchestratorEvent>(replay = 0)
    val events = _events.asSharedFlow()

    fun loadAnalysis(context: Any? = DEFAULT_CONTEXT, fetcher: suspend () -> Unit) {
        val requestId: Long
        synchronized(lock) {
            latestRequestId += 1
            requestId = latestRequestId
            job?.cancel()
        }

        val newJob = scope.launch {
            try {
                _events.emit(AnalysisOrchestratorEvent.LoadStarted)
                fetcher()
                val shouldEmitFinished = synchronized(lock) { requestId == latestRequestId }
                if (shouldEmitFinished) {
                    _events.emit(AnalysisOrchestratorEvent.LoadFinished)
                }
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    _events.emit(AnalysisOrchestratorEvent.LoadCancelled)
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

        synchronized(lock) {
            job = newJob
        }
    }

    fun cancelForContext(context: Any? = DEFAULT_CONTEXT) {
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
