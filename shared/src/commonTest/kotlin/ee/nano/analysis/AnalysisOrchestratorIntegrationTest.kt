package ee.nano.analysis

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisOrchestratorIntegrationTest {

    @Test
    fun `repeated loads cancel previous and only last completes`() = runTest {
        val orchestrator = AnalysisOrchestrator(this)
        var ran1 = false
        var ran2 = false

        orchestrator.loadAnalysis {
            delay(500.milliseconds)
            ran1 = true
        }

        delay(50.milliseconds)

        orchestrator.loadAnalysis {
            delay(20.milliseconds)
            ran2 = true
        }
        advanceUntilIdle()

        assertFalse(ran1, "first load should be cancelled before completion")
        assertTrue(ran2, "second load should complete")
    }

    @Test
    fun `cancel cancels running load`() = runTest {
        val orchestrator = AnalysisOrchestrator(this)
        var ran = false

        orchestrator.loadAnalysis {
            delay(500.milliseconds)
            ran = true
        }

        delay(50.milliseconds)
        orchestrator.cancel()
        advanceUntilIdle()

        assertFalse(ran, "fetcher should not have completed after cancel")
    }
}
