package ee.nano.data.repository.contract

import android.database.sqlite.SQLiteConstraintException
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DIARY_ENTRY
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_RECONCILE_SELF_MARKS
import ee.nano.domain.repository.IPendingCleanupRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

abstract class PendingCleanupContract : RepositoryContract<IPendingCleanupRepository>() {

    private fun diaryEntry(loserId: Long, survivorId: Long, targetUid: String? = null, id: Long = 0) =
        PendingRemoteCleanup(id = id, kind = KIND_DIARY_ENTRY, loserId = loserId, survivorId = survivorId, targetUid = targetUid)

    @Test
    fun `an empty queue reads empty and deleting an absent id changes nothing`() = runBlocking {
        assertEquals(emptyList<PendingRemoteCleanup>(), repository.getPendingRemoteCleanups())

        repository.deletePendingRemoteCleanup(42)

        assertEquals(emptyList<PendingRemoteCleanup>(), repository.getPendingRemoteCleanups())
    }

    @Test
    fun `an insert is read back whole under the id it returns`() = runBlocking {
        val id = repository.insertPendingRemoteCleanup(diaryEntry(loserId = 9, survivorId = 1, targetUid = "child"))

        assertEquals(listOf(diaryEntry(loserId = 9, survivorId = 1, targetUid = "child", id = id)), repository.getPendingRemoteCleanups())
    }

    @Test
    fun `rows are read oldest id first whatever order they were inserted in`() = runBlocking {
        repository.insertPendingRemoteCleanup(diaryEntry(loserId = 5, survivorId = 50, id = 5))
        repository.insertPendingRemoteCleanup(PendingRemoteCleanup(id = 2, kind = KIND_RECONCILE_SELF_MARKS, loserId = 0, survivorId = 0))
        repository.insertPendingRemoteCleanup(diaryEntry(loserId = 9, survivorId = 90, id = 9))

        assertEquals(listOf(2L, 5L, 9L), repository.getPendingRemoteCleanups().map { it.id })
    }

    @Test
    fun `generated ids follow the highest one used and are not reused after a delete`() = runBlocking {
        repository.insertPendingRemoteCleanup(diaryEntry(loserId = 7, survivorId = 70, id = 7))
        val first = repository.insertPendingRemoteCleanup(diaryEntry(loserId = 8, survivorId = 80))
        repository.deletePendingRemoteCleanup(first)
        val second = repository.insertPendingRemoteCleanup(diaryEntry(loserId = 9, survivorId = 90))

        assertEquals(8L, first)
        assertEquals(9L, second)
        assertEquals(listOf(7L, 9L), repository.getPendingRemoteCleanups().map { it.id })
    }

    @Test
    fun `a delete removes exactly that row`() = runBlocking {
        val kept = repository.insertPendingRemoteCleanup(diaryEntry(loserId = 1, survivorId = 10))
        val flushed = repository.insertPendingRemoteCleanup(diaryEntry(loserId = 2, survivorId = 20))

        repository.deletePendingRemoteCleanup(flushed)

        assertEquals(listOf(kept), repository.getPendingRemoteCleanups().map { it.id })
    }

    @Test
    fun `an id already queued aborts the insert with the constraint exception and keeps the row`() = runBlocking {
        repository.insertPendingRemoteCleanup(diaryEntry(loserId = 1, survivorId = 10, id = 3))

        val thrown = assertThrows(SQLiteConstraintException::class.java) {
            runBlocking { repository.insertPendingRemoteCleanup(diaryEntry(loserId = 2, survivorId = 20, id = 3)) }
        }

        assertTrue(thrown.message.orEmpty(), thrown.message.orEmpty().contains("pending_remote_cleanups.id"))
        assertEquals(listOf(diaryEntry(loserId = 1, survivorId = 10, id = 3)), repository.getPendingRemoteCleanups())
    }

    @Test
    fun `the observed queue follows inserts and deletes`() = runBlocking {
        val id = repository.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(PendingRemoteCleanup.KIND_DELETE_QUICK_MARK, 4, null, 1L))

        assertEquals(listOf(id), repository.observePendingRemoteCleanups().first().map { it.id })
        assertTrue(repository.pendingRemoteCleanupExists(id))

        repository.deletePendingRemoteCleanup(id)

        assertEquals(emptyList<PendingRemoteCleanup>(), repository.observePendingRemoteCleanups().first())
        assertFalse(repository.pendingRemoteCleanupExists(id))
    }

    @Test
    fun `removing a tombstone by kind, id and person leaves every other row`() = runBlocking {
        val quick = PendingRemoteCleanup.KIND_DELETE_QUICK_MARK
        repository.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(quick, 4, null, 1L))
        val otherPerson = repository.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(quick, 4, "dep", 1L))
        val otherKind = repository.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(PendingRemoteCleanup.KIND_DELETE_SYMPTOM_MARK, 4, null, 1L))
        val otherId = repository.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(quick, 5, null, 1L))

        repository.deletePendingRemoteCleanups(quick, 4, null)

        assertEquals(listOf(otherPerson, otherKind, otherId), repository.getPendingRemoteCleanups().map { it.id })

        repository.deletePendingRemoteCleanups(quick, 4, "dep")

        assertEquals(listOf(otherKind, otherId), repository.getPendingRemoteCleanups().map { it.id })
    }
}
