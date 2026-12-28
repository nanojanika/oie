package ee.nano.analysis

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisOrchestratorCancellationTest {

    @Test
    fun `cancel ends a running fetcher through its finally and a later load runs`() = runTest {
        val orchestrator = AnalysisOrchestrator(this)
        val order = mutableListOf<String>()

        orchestrator.loadAnalysis {
            order += "A start"
            try {
                delay(5.seconds)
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
