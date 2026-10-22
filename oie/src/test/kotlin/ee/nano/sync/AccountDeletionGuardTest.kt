package ee.nano.sync

import com.google.android.gms.tasks.TaskCompletionSource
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

    @Test
    fun `writes still in flight after the wait fail the deletion instead of leaving an orphan`() = runTest {
        val hang = CompletableDeferred<Unit>()
        val write = async { guard.since().writeIfClear { hang.await() } }
        runCurrent()
        var read = false

        val failed = async {
            runCatching { guard.runIfFree(false) { guard.awaitWritesBeforeReading {}; read = true; true } }.exceptionOrNull()
        }
        advanceTimeBy(10_100)
        assertTrue(failed.await() is AccountDeletionGuard.WritesInFlightException)
        assertFalse("nothing was read", read)
        hang.complete(Unit)
        write.await()
    }

    @Test
    fun `a failed deletion's write-back still on the way holds a retry before its read, and lets it read once landed`() = runTest {
        val writeBack = TaskCompletionSource<Void>()
        guard.writeBacks.track(writeBack.task)
        var read = false

        val failed = async {
            runCatching { guard.runIfFree(false) { guard.awaitWritesBeforeReading {}; read = true; true } }.exceptionOrNull()
        }
        advanceTimeBy(10_100)
        assertTrue(failed.await() is AccountDeletionGuard.WritesInFlightException)
        assertFalse("nothing was read", read)

        writeBack.setResult(null)
        assertTrue(guard.runIfFree(false) { guard.awaitWritesBeforeReading {}; true })
    }

    @Test
    fun `an issued write is counted while it is handed over and refused once a deletion started or left its rows`() = runTest {
        val since = guard.since()
        var countedWhileIssued = false
        assertEquals("issued", since.issueIfClear { countedWhileIssued = true; "issued" })
        assertTrue(countedWhileIssued)
        assertTrue(guard.runIfFree(false) { guard.remoteFinished(); guard.localWipeFailed(); true })
        assertNull("marked before", since.issueIfClear { "issued" })
        assertNull("rows left", guard.since().issueIfClear { "issued" })
    }

    @Test
    fun `a queue left to a deletion flushes once the guard is released, at once when it is free`() = runTest {
        var flushes = 0
        guard.flushWhenReleased(this) { flushes++ }
        runCurrent()
        assertEquals("free: at once", 1, flushes)

        val release = CompletableDeferred<Unit>()
        val deletion = async { guard.runIfFree(false) { release.await(); false } }
        runCurrent()
        guard.flushWhenReleased(this) { flushes++ }
        runCurrent()
        assertEquals("held: waits", 1, flushes)
        release.complete(Unit)
        deletion.await()
        runCurrent()
        assertEquals(2, flushes)
    }

    @Test
    fun `after a deleted account the queues hold back only when its wipe failed, and a taken fact needs its Room course`() = runTest {
        assertTrue(guard.since().takenFactMaySend(hasRoomCourse = false))
        assertTrue(guard.runIfFree(false) { guard.remoteFinished(); true })
        assertTrue("wiped: the next account's rows go", guard.since().queueMaySend())
        assertFalse("a surviving notification of the deleted account", guard.since().takenFactMaySend(hasRoomCourse = false))
        assertTrue("a course of the next account", guard.since().takenFactMaySend(hasRoomCourse = true))

        assertTrue(guard.runIfFree(false) { guard.remoteFinished(); guard.localWipeFailed(); true })
        assertFalse(guard.since().queueMaySend())
        assertFalse(guard.since().takenFactMaySend(hasRoomCourse = true))
    }
}
