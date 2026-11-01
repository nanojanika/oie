package ee.nano.notification

import ee.nano.sync.AccountDeletionGuard
import ee.nano.testsupport.AppLogRecorder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ReminderDeletionGateTest {

    private val logs = AppLogRecorder()
    private val guard = AccountDeletionGuard()

    @BeforeTest
    fun startLogs() = logs.start()

    @AfterTest
    fun stopLogs() = logs.stop()

    @Test
    fun `work marked with no deletion goes on and is dropped once one runs or has run since`() = runTest {
        val before = guard.since()
        assertFalse(droppedForAccountDeletion(before, TAG, "Reminder 1"))
        assertFalse(deletionStartedSince(before, TAG))
        assertFalse(deletionStartedSince(null, TAG), "no guard never refuses")

        holding {
            assertTrue(droppedForAccountDeletion(guard.since(), TAG, "Reminder 2"))
            assertTrue(deletionStartedSince(before, TAG))
        }

        assertTrue(droppedForAccountDeletion(before, TAG, "Reminder 3"), "the deletion ended, the mark stays unclear")
        assertFalse(droppedForAccountDeletion(guard.since(), TAG, "Reminder 4"), "a new account's reminder goes on")
        assertEquals(2, logs.count(TAG) { it.endsWith("dropped: the account is being deleted") })
    }

    @Test
    fun `the taken action and its fact run only while clear and always without a guard`() = runTest {
        val ran = mutableListOf<String>()
        runTakenUnlessDeleting(guard.since(), TAG) { ran += "record" }
        sendUnlessDeleting(guard.since(), TAG) { ran += "upload" }
        runTakenUnlessDeleting(null, TAG) { ran += "record without guard" }

        val before = guard.since()
        holding { }
        runTakenUnlessDeleting(before, TAG) { ran += "late record" }
        sendUnlessDeleting(before, TAG) { ran += "late upload" }

        assertEquals(listOf("record", "upload", "record without guard"), ran)
        assertEquals(1, logs.count(TAG, "Taken action skipped: the account is being deleted"))
        assertEquals(1, logs.count(TAG, "Taken fact not sent: the account is being deleted"))
    }

    @Test
    fun `a deletion starting while the taken action writes waits for it before reading`() = runTest {
        val release = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        val taken = async { runTakenUnlessDeleting(guard.since(), TAG) { release.await(); order += "taken written" } }
        runCurrent()
        val deletion = async { guard.runIfFree(false) { guard.awaitWritesBeforeReading { }; order += "deletion reads"; true } }
        runCurrent()
        assertTrue(order.isEmpty())

        release.complete(Unit)
        taken.await()
        assertTrue(deletion.await())
        assertEquals(listOf("taken written", "deletion reads"), order)
    }

    private suspend fun kotlinx.coroutines.test.TestScope.holding(block: () -> Unit) {
        val release = CompletableDeferred<Unit>()
        val deletion = async { guard.runIfFree(Unit) { release.await() } }
        runCurrent()
        assertTrue(guard.running.value)
        block()
        release.complete(Unit)
        deletion.await()
        assertFalse(guard.running.value)
    }

    private companion object {
        const val TAG = "MedReminderReceiver"
    }
}
