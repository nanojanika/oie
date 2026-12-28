package ee.nano.util

import ee.nano.testsupport.AppLogRecorder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class CancellableFallbackTest {

    private val appLog = AppLogRecorder()

    @BeforeTest
    fun setUp() = appLog.start()

    @AfterTest
    fun tearDown() = appLog.stop()

    @Test
    fun `a failure is logged once with what failed and a success is not`() = runTest {
        fallbackOnError(emptyList<Int>(), "Month day marks") { listOf(1) }
        fallbackOnError(emptyList<Int>(), "Month day marks") { error("offline") }

        assertEquals(1, appLog.count(FALLBACK_TAG) { it.startsWith("Month day marks failed; using the fallback") })
    }

    @Test
    fun `the block's value comes back when it succeeds`() = runTest {
        assertEquals(listOf(1), fallbackOnError(emptyList(), "Test load") { listOf(1) })
    }

    @Test
    fun `any other exception gives the fallback`() = runTest {
        assertEquals(emptyList<Int>(), fallbackOnError(emptyList<Int>(), "Test load") { error("offline") })
    }

    @Test
    fun `a cancelled caller stops instead of taking the fallback`() = runTest {
        var afterFallback = false
        val job = launch {
            fallbackOnError(Unit, "Test load") { awaitCancellation() }
            afterFallback = true
        }
        yield()
        job.cancel()
        job.join()

        assertTrue(job.isCancelled)
        assertFalse(afterFallback, "nothing after the helper ran")
    }

    @Test
    fun `a cancellation from inside the block while the caller is active gives the fallback`() = runTest {
        val timedOut = fallbackOnError("fallback", "Test load") { withTimeout(1.milliseconds) { awaitCancellation() } }
        val cancelledWork = CompletableDeferred<String>(Job()).apply { cancel() }
        val awaited = fallbackOnError("fallback", "Test load") { cancelledWork.await() }

        assertEquals("fallback" to "fallback", timedOut to awaited)
    }
}
