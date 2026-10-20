package ee.nano.analysis

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisOrchestratorCancellationTest {

    @Test
    fun `cancel ends a running fetcher through its finally and a later load runs`() = runTest {
        val orchestrator = AnalysisOrchestrator(this)
        val order = mutableListOf<String>()

        orchestrator.loadAnalysis {
            order += "A start"
            try {
                delay(5_000)
                order += "A done"
            } finally {
                order += "A end"
            }
        }
        runCurrent()

        orchestrator.cancel()
        advanceUntilIdle()
        orchestrator.loadAnalysis { order += "B" }
        advanceUntilIdle()

        assertEquals(listOf("A start", "A end", "B"), order)
    }
}
