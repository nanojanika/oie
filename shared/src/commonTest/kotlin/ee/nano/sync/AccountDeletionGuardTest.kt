package ee.nano.sync

import ee.nano.testsupport.AppLogRecorder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AccountDeletionGuardTest {

    private val logs = AppLogRecorder()
    private val guard = AccountDeletionGuard()

    @BeforeTest
    fun startLogs() = logs.start()

    @AfterTest
    fun stopLogs() = logs.stop()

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

        assertFalse(before.isClear(), "marked before, the deletion ran meanwhile")
        assertFalse(during.isClear(), "marked while it ran")
        assertTrue(guard.since().isClear(), "a fresh mark after it")
        assertNull(during.writeIfClear { "written" })
    }

    @Test
    fun `a deletion that ends before its remote part finished replans and a finished or refused one does not`() = runTest {
        var replans = 0
        assertFalse(guard.runIfFree(false, { replans++ }) { false })
        assertEquals(1, replans, "ended unfinished")

        assertTrue(guard.runIfFree(false, { replans++ }) { guard.remoteFinished(); true })
        assertEquals(1, replans, "finished")

        val release = CompletableDeferred<Unit>()
        val held = async { guard.runIfFree(false, { replans++ }) { release.await(); false } }
        runCurrent()
        assertFalse(guard.runIfFree(false, { replans += 10 }) { true }, "refused")
        release.complete(Unit)
        assertFalse(held.await())
        assertEquals(2, replans, "only the held one replans")
    }

    @Test
    fun `an exception or a failing replan never hides the deletion's own outcome`() = runTest {
        var replans = 0
        val thrown = runCatching { guard.runIfFree(false, { replans++ }) { error("batch failed") } }.exceptionOrNull()
        assertEquals("batch failed", thrown?.message)
        assertEquals(1, replans)

        assertFalse(guard.runIfFree(false, { error("replan failed") }) { false })
        assertFalse(guard.running.value)
        assertEquals(1, logs.count("AccountDeletionGuard") { it.startsWith("Replanning the reminders after an unfinished account deletion failed") })
    }

    @Test
    fun `a deletion waits for a write in flight and a failing or hanging pending-writes wait does not stop it`() = runTest {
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
        assertFalse(waited, "still waiting for the write")
        release.complete(Unit)
        assertEquals("sent", write.await())
        assertTrue(deletion.await())
        assertTrue(waited)

        assertTrue(guard.runIfFree(false) { guard.awaitWritesBeforeReading { awaitCancellation() }; guard.remoteFinished(); true })
    }
}
