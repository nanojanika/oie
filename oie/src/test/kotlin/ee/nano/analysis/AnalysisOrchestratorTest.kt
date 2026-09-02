package ee.nano.analysis

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisOrchestratorTest {

    @Test
    fun `loadAnalysis runs fetcher and emits events`() = runTest {
        var ran = false
        val orchestrator = AnalysisOrchestrator(this)

        orchestrator.loadAnalysis {
            delay(10)
            ran = true
        }

        val ev = orchestrator.events.first { it is AnalysisOrchestratorEvent.LoadFinished || it is AnalysisOrchestratorEvent.LoadFailed }
        assertTrue("fetcher ran", ran)
        assertTrue("finished event", ev is AnalysisOrchestratorEvent.LoadFinished)
    }

    @Test
    fun `older context request does not emit stale completion`() = runTest {
        val orchestrator = AnalysisOrchestrator(this)
        val events = mutableListOf<AnalysisOrchestratorEvent>()
        val collector = launch {
            orchestrator.events.collect { events.add(it) }
        }

        orchestrator.loadAnalysis("context-a") {
            delay(200)
        }
        delay(50)
        orchestrator.loadAnalysis("context-a") {
            delay(20)
        }

        kotlinx.coroutines.withTimeout(1_000) {
            while (events.count { it is AnalysisOrchestratorEvent.LoadFinished } < 1) {
                delay(10)
            }
        }

        collector.cancel()
        assertTrue("only the latest request should finish", events.count { it is AnalysisOrchestratorEvent.LoadFinished } == 1)
    }
}
