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
import org.junit.Test

class CancellableFallbackTest {

    @Test
    fun `the block's value comes back when it succeeds`() = runBlocking {
        assertEquals(listOf(1), fallbackOnError(emptyList()) { listOf(1) })
    }

    @Test
    fun `any other exception gives the fallback`() = runBlocking {
        assertEquals(emptyList<Int>(), fallbackOnError(emptyList<Int>()) { error("offline") })
    }

    @Test
    fun `a cancelled caller stops instead of taking the fallback`() = runBlocking {
        var afterFallback = false
        val job = launch {
            fallbackOnError(Unit) { awaitCancellation() }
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
        val timedOut = fallbackOnError("fallback") { withTimeout(1) { awaitCancellation() } }
        val cancelledWork = CompletableDeferred<String>(Job()).apply { cancel() }
        val awaited = fallbackOnError("fallback") { cancelledWork.await() }

        assertEquals("fallback" to "fallback", timedOut to awaited)
    }
}
