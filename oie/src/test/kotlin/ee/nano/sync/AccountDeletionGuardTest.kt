package ee.nano.sync

import ee.nano.testsupport.AppLogRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountDeletionGuardTest {

    @get:Rule
    val logs = AppLogRule()

    private val guard = AccountDeletionGuard()

    @Test
    fun `a mark is clear until a deletion starts and stays unclear after it ended`() = runTest {
        val before = guard.since()
        assertTrue(before.isClear())
        val release = CompletableDeferred<Unit>()
        val deletion = async { guard.runIfFree(false) { release.await(); guard.remoteFinished(); true } }
        runCurrent()

        val during = guard.since()
        assertFalse(before.isClear())
        assertFalse(during.isClear())
        release.complete(Unit)
        assertTrue(deletion.await())

        assertFalse("marked before, the deletion ran meanwhile", before.isClear())
        assertFalse("marked while it ran", during.isClear())
        assertTrue("a fresh mark after it", guard.since().isClear())
        assertNull(during.writeIfClear { "written" })
    }

    @Test
    fun `a deletion that ends before its remote part finished replans, a finished or refused one does not`() = runTest {
        var replans = 0
        assertFalse(guard.runIfFree(false, { replans++ }) { false })
        assertEquals("ended unfinished", 1, replans)

        assertTrue(guard.runIfFree(false, { replans++ }) { guard.remoteFinished(); true })
        assertEquals("finished", 1, replans)

        val release = CompletableDeferred<Unit>()
        val held = async { guard.runIfFree(false, { replans++ }) { release.await(); false } }
        runCurrent()
        assertFalse("refused", guard.runIfFree(false, { replans += 10 }) { true })
        release.complete(Unit)
        assertFalse(held.await())
        assertEquals("only the held one replans", 2, replans)
    }

    @Test
    fun `an exception or a failing replan never hides the deletion's own outcome`() = runTest {
        var replans = 0
        val thrown = runCatching { guard.runIfFree(false, { replans++ }) { error("batch failed") } }.exceptionOrNull()
        assertEquals("batch failed", thrown?.message)
        assertEquals(1, replans)

        assertFalse(guard.runIfFree(false, { error("replan failed") }) { false })
        assertFalse(guard.running.value)
    }

    @Test
    fun `a deletion waits for a write in flight, and a failing or hanging pending-writes wait does not stop it`() = runTest {
        val release = CompletableDeferred<Unit>()
        val write = async { guard.since().writeIfClear { release.await(); "sent" } }
        runCurrent()
        var waited = false
        val deletion = async {
            guard.runIfFree(false) {
                guard.awaitWritesBeforeReading { error("firestore terminated") }
                waited = true
                guard.remoteFinished()
                true
            }
        }
        advanceTimeBy(5_000)
        assertFalse("still waiting for the write", waited)
        release.complete(Unit)
        assertEquals("sent", write.await())
        assertTrue(deletion.await())
        assertTrue(waited)

        assertTrue(guard.runIfFree(false) { guard.awaitWritesBeforeReading { awaitCancellation() }; guard.remoteFinished(); true })
    }
}
