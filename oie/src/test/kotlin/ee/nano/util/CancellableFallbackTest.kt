package ee.nano.util

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ee.nano.testsupport.AppLogRule

class CancellableFallbackTest {

    @get:Rule
    val appLog = AppLogRule()

    @Test
    fun `a failure is logged once with what failed, a success is not`() = runBlocking {
        fallbackOnError(emptyList<Int>(), "Month day marks") { listOf(1) }
        fallbackOnError(emptyList<Int>(), "Month day marks") { error("offline") }

        assertEquals(1, appLog.count(FALLBACK_TAG) { it.startsWith("Month day marks failed; using the fallback") })
    }

    @Test
    fun `the block's value comes back when it succeeds`() = runBlocking {
        assertEquals(listOf(1), fallbackOnError(emptyList(), "Test load") { listOf(1) })
    }

    @Test
    fun `any other exception gives the fallback`() = runBlocking {
        assertEquals(emptyList<Int>(), fallbackOnError(emptyList<Int>(), "Test load") { error("offline") })
    }

    @Test
    fun `a cancelled caller stops instead of taking the fallback`() = runBlocking {
        var afterFallback = false
        val job = launch {
            fallbackOnError(Unit, "Test load") { awaitCancellation() }
            afterFallback = true
        }
        yield()
        job.cancel()
        job.join()

        assertTrue(job.isCancelled)
        assertFalse("nothing after the helper ran", afterFallback)
    }

    @Test
    fun `a cancellation from inside the block while the caller is active gives the fallback`() = runBlocking {
        val timedOut = fallbackOnError("fallback", "Test load") { withTimeout(1) { awaitCancellation() } }
        val cancelledWork = CompletableDeferred<String>(Job()).apply { cancel() }
        val awaited = fallbackOnError("fallback", "Test load") { cancelledWork.await() }

        assertEquals("fallback" to "fallback", timedOut to awaited)
    }
}
