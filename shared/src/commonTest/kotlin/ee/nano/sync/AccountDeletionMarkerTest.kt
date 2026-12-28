package ee.nano.sync

import ee.nano.data.local.NoBackupDirectory
import ee.nano.sync.AccountDeletionMarker.Phase
import ee.nano.sync.AccountDeletionMarker.State
import ee.nano.testsupport.AppLogRecorder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AccountDeletionMarkerTest {

    private val logs = AppLogRecorder()
    private val dir = Path(SystemTemporaryDirectory, "marker-${Random.nextLong().toULong()}")
    private val directory = NoBackupDirectory(dir.toString())
    private val file = Path(dir, AccountDeletionMarker.FILE_NAME)
    private val marker get() = AccountDeletionMarker(directory)

    @BeforeTest
    fun setUp() {
        logs.start()
        SystemFileSystem.createDirectories(dir)
    }

    @AfterTest
    fun tearDown() {
        deleteTree(dir)
        logs.stop()
    }

    @Test
    fun `the marker round-trips each phase and clears`() {
        assertNull(marker.read())
        Phase.entries.forEach {
            marker.write(it, "uid-1")
            assertEquals(State(it, "uid-1"), marker.read())
        }
        assertTrue(marker.clear())
        assertNull(marker.read())
        assertTrue(marker.clear(), "nothing to clear")
        assertFalse(SystemFileSystem.exists(Path(dir, AccountDeletionMarker.FILE_NAME + ".tmp")), "no temporary file left")
        assertEquals(directory.file(AccountDeletionMarker.FILE_NAME), file.toString())
    }

    @Test
    fun `an unparsable or unreadable marker is an unfinished remote part without a uid`() {
        listOf("LOCAL", "DONE uid", "LOCAL a b").forEach {
            writeText(file, it)
            assertEquals(State(Phase.REMOTE, null), marker.read(), it)
        }
        SystemFileSystem.delete(file)
        SystemFileSystem.createDirectories(file)
        assertEquals(State(Phase.REMOTE, null), marker.read())
    }

    @Test
    fun `a directory in the marker's place is removed by a clear`() {
        SystemFileSystem.createDirectories(file)
        writeText(Path(file, "child"), "x")
        assertTrue(marker.clear())
        assertFalse(SystemFileSystem.exists(file))
    }

    @Test
    fun `a marker that cannot be put in place throws`() {
        SystemFileSystem.createDirectories(file)
        writeText(Path(file, "child"), "x")
        assertFailsWith<IOException> { marker.write(Phase.REMOTE, "uid-1") }
        assertFalse(SystemFileSystem.exists(Path(dir, AccountDeletionMarker.FILE_NAME + ".tmp")), "no temporary file left")
    }

    @Test
    fun `a deletion moves the marker through its phases and removes it once finished`() = runTest {
        val guard = AccountDeletionGuard(marker)
        val phases = mutableListOf<State?>()
        assertTrue(
            guard.runIfFree(false) {
                guard.markers.remoteStarting("me")
                phases += marker.read()
                guard.remoteFinished()
                phases += marker.read()
                guard.localWiped("me")
                phases += marker.read()
                guard.markers.finished()
                phases += marker.read()
                true
            }
        )
        assertEquals(listOf(State(Phase.REMOTE, "me"), State(Phase.LOCAL, "me"), State(Phase.AUTH, "me"), null), phases)
        assertTrue(guard.since().queueMaySend())
    }

    @Test
    fun `an unfinished remote part clears its marker and replans - one past it keeps the marker and holds the queues`() = runTest {
        val guard = AccountDeletionGuard(marker)
        var replans = 0
        assertFalse(
            guard.runIfFree(false, { replans++ }) {
                guard.markers.remoteStarting("me")
                false
            }
        )
        assertNull(marker.read())
        assertEquals(1, replans)

        assertTrue(
            guard.runIfFree(false, { replans++ }) {
                guard.markers.remoteStarting("me")
                guard.remoteFinished()
                true
            }
        )
        assertEquals(State(Phase.LOCAL, "me"), marker.read(), "ended without deletionFinished")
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
    fun `a deletion over an earlier failed wipe's marker puts it back when its remote part fails and replaces it once past it`() = runTest {
        marker.write(Phase.LOCAL, "old")
        val guard = AccountDeletionGuard(marker)
        var during: State? = null
        assertFalse(
            guard.runIfFree(false) {
                guard.markers.remoteStarting("new")
                during = marker.read()
                false
            }
        )
        assertEquals(State(Phase.LOCAL, "old"), during, "not replaced by REMOTE")
        assertEquals(State(Phase.LOCAL, "old"), marker.read(), "the old wipe is still finished at the next start")

        assertTrue(
            guard.runIfFree(false) {
                guard.markers.remoteStarting("new")
                guard.remoteFinished()
                guard.localWipeFailed()
                true
            }
        )
        assertEquals(State(Phase.LOCAL, "new"), marker.read(), "one wipe of everything covers both")
    }

    @Test
    fun `a deletion that wiped but ended before its session step keeps the queues open`() = runTest {
        val guard = AccountDeletionGuard(marker)
        assertTrue(
            guard.runIfFree(false) {
                guard.markers.remoteStarting("me")
                guard.remoteFinished()
                guard.localWiped("me")
                true
            }
        )
        assertTrue(guard.since().queueMaySend())
        assertEquals(State(Phase.AUTH, "me"), marker.read())
    }

    @Test
    fun `an empty marker is none`() {
        writeText(file, "  ")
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
    fun `a start holds the guard from the call until its finish ends and an unfinished remote part replans and clears`() = runTest {
        marker.write(Phase.REMOTE, "me")
        val guard = AccountDeletionGuard(marker)
        val finish = CompletableDeferred<Unit>()
        var replans = 0
        assertTrue(guard.finishInterrupted(backgroundScope, { replans++ }) { finish.await() })

        assertTrue(guard.running.value, "held synchronously")
        assertFalse(guard.since().queueMaySend())
        assertFalse(guard.runIfFree(false) { true }, "no deletion meanwhile")
        runCurrent()
        assertTrue(guard.running.value)

        finish.complete(Unit)
        runCurrent()
        assertFalse(guard.running.value)
        assertEquals(1, replans)
        assertNull(marker.read())
        assertFalse(guard.accountDeleted, "the account was not deleted")
        assertTrue(guard.since().queueMaySend())
    }

    @Test
    fun `a start past the remote part holds the queues until the wipe and releases however its finish ends`() = runTest {
        marker.write(Phase.LOCAL, "me")
        val guard = AccountDeletionGuard(marker)
        var replans = 0
        assertTrue(guard.finishInterrupted(backgroundScope, { replans++ }) { error("the wipe threw") })
        runCurrent()

        assertFalse(guard.running.value)
        assertEquals(0, replans)
        assertTrue(guard.accountDeleted)
        assertTrue(guard.localDataLeft, "the wipe never ran: the queues stay closed")
        assertFalse(guard.since().queueMaySend())
        assertEquals(State(Phase.LOCAL, "me"), marker.read(), "kept for the next start")

        val next = AccountDeletionGuard(marker)
        assertTrue(
            next.finishInterrupted(backgroundScope, {}) {
                next.localWiped("me")
                next.markers.finished()
            }
        )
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
        assertEquals(State(Phase.AUTH, "me"), marker.read(), "finish did not clear it")
    }

    @Test
    fun `the kept deleted records stay while the account may survive and go once its remote part finished`() = runTest {
        val backup = DeletedMarksBackup(directory)
        fun keep() = backup.save("me", mapOf("marks/me/symptomMarks/1" to emptyMap()))
        val guard = AccountDeletionGuard(marker, backup)
        keep()
        assertFalse(
            guard.runIfFree(false) {
                guard.markers.remoteStarting("me")
                false
            }
        )
        assertEquals(1, backup.pending().size, "a failed remote part keeps them")

        assertTrue(
            guard.runIfFree(false) {
                guard.markers.remoteStarting("me")
                guard.remoteFinished()
                guard.localWiped("me")
                true
            }
        )
        assertTrue(backup.pending().isEmpty(), "the account is gone")

        keep()
        marker.write(Phase.REMOTE, "me")
        AccountDeletionGuard(marker, backup).finishInterrupted(backgroundScope, {}) {}
        runCurrent()
        assertEquals(1, backup.pending().size)
        marker.write(Phase.LOCAL, "me")
        AccountDeletionGuard(marker, backup).finishInterrupted(backgroundScope, {}) {}
        runCurrent()
        assertTrue(backup.pending().isEmpty())
        keep()
        marker.write(Phase.AUTH, "me")
        AccountDeletionGuard(marker, backup).finishInterrupted(backgroundScope, {}) {}
        runCurrent()
        assertTrue(backup.pending().isEmpty(), "past the wipe too")
    }

    private fun writeText(path: Path, text: String) {
        SystemFileSystem.sink(path).buffered().use { it.writeString(text) }
    }

    private fun deleteTree(path: Path) {
        if (!SystemFileSystem.exists(path)) return
        if (SystemFileSystem.metadataOrNull(path)?.isDirectory == true) SystemFileSystem.list(path).forEach(::deleteTree)
        SystemFileSystem.delete(path)
    }
}
