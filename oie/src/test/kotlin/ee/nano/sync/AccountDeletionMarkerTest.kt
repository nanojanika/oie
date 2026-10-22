package ee.nano.sync

import ee.nano.sync.AccountDeletionMarker.Phase
import ee.nano.sync.AccountDeletionMarker.State
import ee.nano.testsupport.AppLogRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class AccountDeletionMarkerTest {

    @get:Rule
    val logs = AppLogRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val file get() = File(tmp.root, AccountDeletionMarker.FILE_NAME)
    private val marker get() = AccountDeletionMarker(file)

    @Test
    fun `the marker round-trips each phase and clears`() {
        assertNull(marker.read())
        Phase.entries.forEach {
            marker.write(it, "uid-1")
            assertEquals(State(it, "uid-1"), marker.read())
        }
        assertTrue(marker.clear())
        assertNull(marker.read())
        assertTrue("nothing to clear", marker.clear())
        assertFalse("no temporary file left", File(tmp.root, AccountDeletionMarker.FILE_NAME + ".tmp").exists())
    }

    @Test
    fun `an unparsable or unreadable marker is an unfinished remote part without a uid`() {
        listOf("LOCAL", "DONE uid", "LOCAL a b").forEach {
            file.writeText(it)
            assertEquals(it, State(Phase.REMOTE, null), marker.read())
        }
        file.delete()
        file.mkdirs()
        assertEquals(State(Phase.REMOTE, null), marker.read())
    }

    @Test
    fun `a marker that cannot be put in place throws`() {
        File(file, "child").apply { parentFile!!.mkdirs(); writeText("x") }
        assertThrows(IOException::class.java) { marker.write(Phase.REMOTE, "uid-1") }
    }

    @Test
    fun `a deletion moves the marker through its phases and removes it once finished`() = runTest {
        val guard = AccountDeletionGuard(marker)
        val phases = mutableListOf<State?>()
        assertTrue(guard.runIfFree(false) {
            guard.markers.remoteStarting("me"); phases += marker.read()
            guard.remoteFinished(); phases += marker.read()
            guard.localWiped("me"); phases += marker.read()
            guard.markers.finished(); phases += marker.read()
            true
        })
        assertEquals(listOf(State(Phase.REMOTE, "me"), State(Phase.LOCAL, "me"), State(Phase.AUTH, "me"), null), phases)
        assertTrue(guard.since().queueMaySend())
    }

    @Test
    fun `an unfinished remote part clears its marker and replans, one past it keeps the marker and holds the queues`() = runTest {
        val guard = AccountDeletionGuard(marker)
        var replans = 0
        assertFalse(guard.runIfFree(false, { replans++ }) { guard.markers.remoteStarting("me"); false })
        assertNull(marker.read())
        assertEquals(1, replans)

        assertTrue(guard.runIfFree(false, { replans++ }) { guard.markers.remoteStarting("me"); guard.remoteFinished(); true })
        assertEquals("ended without deletionFinished", State(Phase.LOCAL, "me"), marker.read())
        assertEquals(1, replans)
        assertFalse(guard.since().queueMaySend())
    }

    @Test
    fun `a deletion that never wrote a marker leaves an older one alone`() = runTest {
        marker.write(Phase.AUTH, "old")
        val guard = AccountDeletionGuard(marker)
        assertFalse(guard.runIfFree(false) { false })
        assertEquals(State(Phase.AUTH, "old"), marker.read())
    }

    @Test
    fun `a deletion over an earlier failed wipe's marker puts it back when its remote part fails, and replaces it once past it`() = runTest {
        marker.write(Phase.LOCAL, "old")
        val guard = AccountDeletionGuard(marker)
        assertFalse(guard.runIfFree(false) { guard.markers.remoteStarting("new"); false })
        assertEquals("the old wipe is still finished at the next start", State(Phase.LOCAL, "old"), marker.read())

        assertTrue(guard.runIfFree(false) { guard.markers.remoteStarting("new"); guard.remoteFinished(); guard.localWipeFailed(); true })
        assertEquals("one wipe of everything covers both", State(Phase.LOCAL, "new"), marker.read())
    }

    @Test
    fun `a deletion that wiped but ended before its session step keeps the queues open`() = runTest {
        val guard = AccountDeletionGuard(marker)
        assertTrue(guard.runIfFree(false) { guard.markers.remoteStarting("me"); guard.remoteFinished(); guard.localWiped("me"); true })
        assertTrue(guard.since().queueMaySend())
        assertEquals(State(Phase.AUTH, "me"), marker.read())
    }

    @Test
    fun `the kept deleted records stay while the account may survive and go once its remote part finished`() = runTest {
        val backup = DeletedMarksBackup(File(tmp.root, DeletedMarksBackup.DIR_NAME))
        fun keep() = backup.save("me", mapOf("marks/me/quickMarks/1" to emptyMap()))
        val guard = AccountDeletionGuard(marker, backup)
        keep()
        assertFalse(guard.runIfFree(false) { guard.markers.remoteStarting("me"); false })
        assertEquals("a failed remote part keeps them", 1, backup.pending().size)

        assertTrue(guard.runIfFree(false) { guard.markers.remoteStarting("me"); guard.remoteFinished(); guard.localWiped("me"); true })
        assertTrue("the account is gone", backup.pending().isEmpty())

        keep()
        marker.write(Phase.REMOTE, "me")
        AccountDeletionGuard(marker, backup).finishInterrupted(backgroundScope, {}) {}
        runCurrent()
        assertEquals(1, backup.pending().size)
        marker.write(Phase.LOCAL, "me")
        AccountDeletionGuard(marker, backup).finishInterrupted(backgroundScope, {}) {}
        runCurrent()
        assertTrue(backup.pending().isEmpty())
    }

    @Test
    fun `an empty marker is none`() {
        file.writeText("  ")
        assertNull(marker.read())
    }

    @Test
    fun `a start without a marker holds nothing`() = runTest {
        val guard = AccountDeletionGuard(marker)
        assertFalse(guard.finishInterrupted(backgroundScope, {}) { error("not called") })
        assertFalse(AccountDeletionGuard().finishInterrupted(backgroundScope, {}) { error("not called") })
        assertFalse(guard.running.value)
    }

    @Test
    fun `a start holds the guard from the call until its finish ends, and an unfinished remote part replans and clears`() = runTest {
        marker.write(Phase.REMOTE, "me")
        val guard = AccountDeletionGuard(marker)
        val finish = CompletableDeferred<Unit>()
        var replans = 0
        assertTrue(guard.finishInterrupted(backgroundScope, { replans++ }) { finish.await() })

        assertTrue("held synchronously", guard.running.value)
        assertFalse(guard.since().queueMaySend())
        assertFalse("no deletion meanwhile", guard.runIfFree(false) { true })
        runCurrent()
        assertTrue(guard.running.value)

        finish.complete(Unit)
        runCurrent()
        assertFalse(guard.running.value)
        assertEquals(1, replans)
        assertNull(marker.read())
        assertFalse("the account was not deleted", guard.accountDeleted)
        assertTrue(guard.since().queueMaySend())
    }

    @Test
    fun `a start past the remote part holds the queues until the wipe, and releases however its finish ends`() = runTest {
        marker.write(Phase.LOCAL, "me")
        val guard = AccountDeletionGuard(marker)
        var replans = 0
        assertTrue(guard.finishInterrupted(backgroundScope, { replans++ }) { error("the wipe threw") })
        runCurrent()

        assertFalse(guard.running.value)
        assertEquals(0, replans)
        assertTrue(guard.accountDeleted)
        assertTrue("the wipe never ran: the queues stay closed", guard.localDataLeft)
        assertFalse(guard.since().queueMaySend())
        assertEquals("kept for the next start", State(Phase.LOCAL, "me"), marker.read())

        val next = AccountDeletionGuard(marker)
        assertTrue(next.finishInterrupted(backgroundScope, {}) { next.localWiped("me"); next.markers.finished() })
        runCurrent()
        assertTrue(next.since().queueMaySend())
        assertNull(marker.read())
    }

    @Test
    fun `a start after the wipe holds the guard but not the queues once released`() = runTest {
        marker.write(Phase.AUTH, "me")
        val guard = AccountDeletionGuard(marker)
        assertTrue(guard.finishInterrupted(backgroundScope, {}) { })
        runCurrent()
        assertFalse(guard.running.value)
        assertFalse(guard.localDataLeft)
        assertTrue(guard.since().queueMaySend())
        assertEquals("finish did not clear it", State(Phase.AUTH, "me"), marker.read())
    }
}
