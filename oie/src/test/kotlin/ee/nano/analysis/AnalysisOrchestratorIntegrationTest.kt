package ee.nano.analysis

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisOrchestratorIntegrationTest {

    @Test
    fun `repeated loads cancel previous and only last completes`() = runTest {
        val orchestrator = AnalysisOrchestrator(this)
        var ran1 = false
        var ran2 = false

        orchestrator.loadAnalysis {
            delay(500)
            ran1 = true
        }

        delay(50)

        orchestrator.loadAnalysis {
            delay(20)
            ran2 = true
        }
        advanceUntilIdle()

        assertFalse("first load should be cancelled before completion", ran1)
        assertTrue("second load should complete", ran2)
    }

    @Test
    fun `cancel cancels running load`() = runTest {
        val orchestrator = AnalysisOrchestrator(this)
        var ran = false

        orchestrator.loadAnalysis {
            delay(500)
            ran = true
        }

        delay(50)
        orchestrator.cancel()
        advanceUntilIdle()

        assertFalse("fetcher should not have completed after cancel", ran)
    }
}
