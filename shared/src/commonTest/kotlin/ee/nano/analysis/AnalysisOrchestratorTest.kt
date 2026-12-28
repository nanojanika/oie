package ee.nano.analysis

import ee.nano.testsupport.AppLogRecorder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisOrchestratorTest {

    private val appLog = AppLogRecorder()

    @BeforeTest
    fun startLog() {
        appLog.start()
    }

    @AfterTest
    fun stopLog() {
        appLog.stop()
    }

    @Test
    fun `loadAnalysis runs the fetcher`() = runTest {
        var ran = false
        val orchestrator = AnalysisOrchestrator(this)

        orchestrator.loadAnalysis {
            delay(10.milliseconds)
            ran = true
        }
        advanceUntilIdle()

        assertTrue(ran, "fetcher ran")
    }

    @Test
    fun `an older request does not complete after a newer one starts`() = runTest {
        val orchestrator = AnalysisOrchestrator(this)
        val finished = mutableListOf<String>()

        orchestrator.loadAnalysis {
            delay(200.milliseconds)
            finished += "A"
        }
        delay(50.milliseconds)
        orchestrator.loadAnalysis {
            delay(20.milliseconds)
            finished += "B"
        }
        advanceUntilIdle()

        assertEquals(listOf("B"), finished, "only the latest request finishes")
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
            try { block() } finally {
                order += "$name end"
                running--
            }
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

        orchestrator.loadAnalysis {
            order += "A start"
            withContext(NonCancellable) { gate.await() }
            order += "A end"
        }
        runCurrent()
        orchestrator.loadAnalysis { order += "B" }
        runCurrent()
        orchestrator.loadAnalysis { order += "C" }
        runCurrent()
        assertEquals(listOf("A start"), order, "C waits while A still runs")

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
        assertFalse("C" in ran, "C never ran")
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
