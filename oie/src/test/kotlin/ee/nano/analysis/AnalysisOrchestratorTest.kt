package ee.nano.analysis

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `an older request does not emit a stale completion`() = runTest {
        val orchestrator = AnalysisOrchestrator(this)
        val events = mutableListOf<AnalysisOrchestratorEvent>()
        val collector = launch {
            orchestrator.events.collect { events.add(it) }
        }

        orchestrator.loadAnalysis {
            delay(200)
        }
        delay(50)
        orchestrator.loadAnalysis {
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

    @Test
    fun `a new load fetches only after the cancelled one has ended`() = runTest {
        val orchestrator = AnalysisOrchestrator(this)
        val gate = CompletableDeferred<Unit>()
        var running = 0
        var maxRunning = 0
        val order = mutableListOf<String>()
        suspend fun fetch(name: String, block: suspend () -> Unit) {
            running++
            maxRunning = maxOf(maxRunning, running)
            order += "$name start"
            try { block() } finally { order += "$name end"; running-- }
        }

        orchestrator.loadAnalysis { fetch("A") { withContext(NonCancellable) { gate.await() } } }
        runCurrent()
        orchestrator.loadAnalysis { fetch("B") {} }
        runCurrent()
        assertEquals(listOf("A start"), order)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("A start", "A end", "B start", "B end"), order)
        assertEquals(1, maxRunning)
    }

    @Test
    fun `a third load waits for a running fetcher even when the load between is cancelled while waiting`() = runTest {
        val orchestrator = AnalysisOrchestrator(this)
        val events = mutableListOf<AnalysisOrchestratorEvent>()
        val collector = launch { orchestrator.events.collect { events.add(it) } }
        runCurrent()
        val gate = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()

        orchestrator.loadAnalysis { order += "A start"; withContext(NonCancellable) { gate.await() }; order += "A end" }
        runCurrent()
        orchestrator.loadAnalysis { order += "B" }
        runCurrent()
        orchestrator.loadAnalysis { order += "C" }
        runCurrent()
        assertEquals("C waits while A still runs", listOf("A start"), order)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("A start", "A end", "C"), order)
        assertEquals(2, events.count { it is AnalysisOrchestratorEvent.LoadStarted })
        assertEquals(1, events.count { it is AnalysisOrchestratorEvent.LoadCancelled })
        assertEquals(1, events.count { it is AnalysisOrchestratorEvent.LoadFinished })
        collector.cancel()
    }

    @Test
    fun `a load superseded or cancelled before it starts never fetches`() = runTest {
        val orchestrator = AnalysisOrchestrator(this)
        val ran = mutableListOf<String>()

        orchestrator.loadAnalysis { ran += "A" }
        orchestrator.loadAnalysis { ran += "B" }
        advanceUntilIdle()
        assertEquals(listOf("B"), ran)

        orchestrator.loadAnalysis { ran += "C" }
        orchestrator.cancel()
        advanceUntilIdle()
        assertEquals(listOf("B"), ran)
        assertFalse("C never ran", "C" in ran)
    }
}
