package ee.nano.sync

import ee.nano.testsupport.AppLogRecorder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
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
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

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
        val deletion = async {
            guard.runIfFree(false) {
                release.await()
                guard.remoteFinished()
                true
            }
        }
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

        assertTrue(
            guard.runIfFree(false, { replans++ }) {
                guard.remoteFinished()
                true
            }
        )
        assertEquals(1, replans, "finished")

        val release = CompletableDeferred<Unit>()
        val held = async {
            guard.runIfFree(false, { replans++ }) {
                release.await()
                false
            }
        }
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
        val write = async {
            guard.since().writeIfClear {
                release.await()
                "sent"
            }
        }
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
        advanceTimeBy(5.seconds)
        assertFalse(waited, "still waiting for the write")
        release.complete(Unit)
        assertEquals("sent", write.await())
        assertTrue(deletion.await())
        assertTrue(waited)

        assertTrue(
            guard.runIfFree(false) {
                guard.awaitWritesBeforeReading { awaitCancellation() }
                guard.remoteFinished()
                true
            }
        )
    }

    @Test
    fun `writes still in flight after the wait fail the deletion instead of leaving an orphan`() = runTest {
        val hang = CompletableDeferred<Unit>()
        val write = async { guard.since().writeIfClear { hang.await() } }
        runCurrent()
        var read = false

        val failed = async {
            runCatching {
                guard.runIfFree(false) {
                    guard.awaitWritesBeforeReading {}
                    read = true
                    true
                }
            }.exceptionOrNull()
        }
        advanceTimeBy(10_100.milliseconds)
        assertTrue(failed.await() is AccountDeletionGuard.WritesInFlightException)
        assertFalse(read, "nothing was read")
        hang.complete(Unit)
        write.await()
    }

    @Test
    fun `a failed deletion's write-back still on the way holds a retry before its read - and lets it read once landed`() = runTest {
        val writeBack = Job()
        guard.writeBacks.track(writeBack)
        var read = false

        val failed = async {
            runCatching {
                guard.runIfFree(false) {
                    guard.awaitWritesBeforeReading {}
                    read = true
                    true
                }
            }.exceptionOrNull()
        }
        advanceTimeBy(10_100.milliseconds)
        assertTrue(failed.await() is AccountDeletionGuard.WritesInFlightException)
        assertFalse(read, "nothing was read")

        writeBack.complete()
        assertTrue(
            guard.runIfFree(false) {
                guard.awaitWritesBeforeReading {}
                true
            }
        )
    }

    @Test
    fun `an issued write is counted while it is handed over and refused once a deletion started or left its rows`() = runTest {
        val since = guard.since()
        var countedWhileIssued = false
        assertEquals(
            "issued",
            since.issueIfClear {
                countedWhileIssued = true
                "issued"
            }
        )
        assertTrue(countedWhileIssued)
        assertTrue(
            guard.runIfFree(false) {
                guard.remoteFinished()
                guard.localWipeFailed()
                true
            }
        )
        assertNull(since.issueIfClear { "issued" }, "marked before")
        assertNull(guard.since().issueIfClear { "issued" }, "rows left")
    }

    @Test
    fun `a queue left to a deletion flushes once the guard is released or at once when it is free`() = runTest {
        var flushes = 0
        guard.flushWhenReleased(this) { flushes++ }
        runCurrent()
        assertEquals(1, flushes, "free: at once")

        val release = CompletableDeferred<Unit>()
        val deletion = async {
            guard.runIfFree(false) {
                release.await()
                false
            }
        }
        runCurrent()
        guard.flushWhenReleased(this) { flushes++ }
        runCurrent()
        assertEquals(1, flushes, "held: waits")
        release.complete(Unit)
        deletion.await()
        runCurrent()
        assertEquals(2, flushes)
    }

    @Test
    fun `after a deleted account the queues hold back only when its wipe failed and a taken fact needs its Room course`() = runTest {
        assertTrue(guard.since().takenFactMaySend(hasRoomCourse = false))
        assertTrue(
            guard.runIfFree(false) {
                guard.remoteFinished()
                true
            }
        )
        assertTrue(guard.since().queueMaySend(), "wiped: the next account's rows go")
        assertFalse(guard.since().takenFactMaySend(hasRoomCourse = false), "a surviving notification of the deleted account")
        assertTrue(guard.since().takenFactMaySend(hasRoomCourse = true), "a course of the next account")

        assertTrue(
            guard.runIfFree(false) {
                guard.remoteFinished()
                guard.localWipeFailed()
                true
            }
        )
        assertFalse(guard.since().queueMaySend())
        assertFalse(guard.since().takenFactMaySend(hasRoomCourse = true))
    }
}
