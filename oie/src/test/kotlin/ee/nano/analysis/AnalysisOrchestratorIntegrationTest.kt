package ee.nano.analysis

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisOrchestratorIntegrationTest {

    @Test
    fun `repeated loads cancel previous and only last completes`() = runTest {
        val orchestrator = AnalysisOrchestrator(this)
        var ran1 = false
        var ran2 = false
        val events = mutableListOf<AnalysisOrchestratorEvent>()

        val collector = launch {
            orchestrator.events.collect { events.add(it) }
        }

        orchestrator.loadAnalysis {
            delay(500)
            ran1 = true
        }

        delay(50)

        orchestrator.loadAnalysis {
            delay(20)
            ran2 = true
        }

        kotlinx.coroutines.withTimeout(3_000) {
            while (!ran2) delay(10)
        }

        kotlinx.coroutines.withTimeout(1_000) {
            while (!events.any { it is AnalysisOrchestratorEvent.LoadCancelled } || !events.any { it is AnalysisOrchestratorEvent.LoadFinished }) {
                delay(10)
            }
        }

        collector.cancel()

        assertFalse("first load should be cancelled before completion", ran1)
        assertTrue("second load should complete", ran2)

        val hasCancelled = events.any { it is AnalysisOrchestratorEvent.LoadCancelled }
        val hasFinished = events.any { it is AnalysisOrchestratorEvent.LoadFinished }
        assertTrue("LoadCancelled emitted", hasCancelled)
        assertTrue("LoadFinished emitted", hasFinished)
    }

    @Test
    fun `cancelForContext cancels running load`() = runTest {
        val orchestrator = AnalysisOrchestrator(this)
        var ran = false
        val events = mutableListOf<AnalysisOrchestratorEvent>()

        val collector = launch { orchestrator.events.collect { events.add(it) } }

        orchestrator.loadAnalysis {
            delay(500)
            ran = true
        }

        delay(50)
        orchestrator.cancelForContext()

        kotlinx.coroutines.withTimeout(1_000) {
            while (!events.any { it is AnalysisOrchestratorEvent.LoadCancelled }) delay(10)
        }
        collector.cancel()

        assertFalse("fetcher should not have completed after cancel", ran)
        assertTrue("LoadCancelled emitted", events.any { it is AnalysisOrchestratorEvent.LoadCancelled })
    }
}
