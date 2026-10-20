package ee.nano.analysis

import ee.nano.testsupport.AppLogRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisOrchestratorTest {

    @get:Rule
    val appLog = AppLogRule()

    @Test
    fun `loadAnalysis runs the fetcher`() = runTest {
        var ran = false
        val orchestrator = AnalysisOrchestrator(this)

        orchestrator.loadAnalysis {
            delay(10)
            ran = true
        }
        advanceUntilIdle()

        assertTrue("fetcher ran", ran)
    }

    @Test
    fun `an older request does not complete after a newer one starts`() = runTest {
        val orchestrator = AnalysisOrchestrator(this)
        val finished = mutableListOf<String>()

        orchestrator.loadAnalysis {
            delay(200)
            finished += "A"
        }
        delay(50)
        orchestrator.loadAnalysis {
            delay(20)
            finished += "B"
        }
        advanceUntilIdle()

        assertEquals("only the latest request finishes", listOf("B"), finished)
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

    @Test
    fun `a failing fetcher is logged and the next load still runs`() = runTest {
        val orchestrator = AnalysisOrchestrator(this)
        var ran = false

        orchestrator.loadAnalysis { error("network down") }
        advanceUntilIdle()
        orchestrator.loadAnalysis { ran = true }
        advanceUntilIdle()

        assertEquals(1, appLog.count("AnalysisOrchestrator") { it.startsWith("Analysis load failed") })
        assertTrue(ran)
    }
}
