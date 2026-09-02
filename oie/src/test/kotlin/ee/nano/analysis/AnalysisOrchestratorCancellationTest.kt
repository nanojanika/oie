package ee.nano.analysis

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisOrchestratorCancellationTest {

    @Test
    fun `cancelForContext emits LoadCancelled`() = runTest {
        val orchestrator = AnalysisOrchestrator(this)
        val events = mutableListOf<AnalysisOrchestratorEvent>()
        val collector = launch { orchestrator.events.collect { events.add(it) } }

        orchestrator.loadAnalysis {
            delay(5_000)
        }

        kotlinx.coroutines.withTimeout(1_000) {
            while (events.none { it is AnalysisOrchestratorEvent.LoadStarted }) delay(10)
        }

        orchestrator.cancelForContext()

        kotlinx.coroutines.withTimeout(1_000) {
            while (events.none { it is AnalysisOrchestratorEvent.LoadCancelled }) delay(10)
        }

        collector.cancel()
        assertTrue("LoadCancelled emitted", events.any { it is AnalysisOrchestratorEvent.LoadCancelled })
    }
}
