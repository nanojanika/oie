package ee.nano.testsupport

import android.database.sqlite.SQLiteConstraintException
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.repository.IPendingCleanupRepository
import java.util.TreeMap

internal class FakePendingCleanupRepository : IPendingCleanupRepository {

    data class Call(val name: String, val args: List<Any?> = emptyList())

    private val rows = TreeMap<Long, PendingRemoteCleanup>()
    private var lastId = 0L

    val calls = mutableListOf<Call>()

    val cleanups: List<PendingRemoteCleanup> get() = rows.values.toList()

    override suspend fun insertPendingRemoteCleanup(cleanup: PendingRemoteCleanup): Long {
        calls += Call("insertPendingRemoteCleanup", listOf(cleanup))
        val id = if (cleanup.id == 0L) lastId + 1 else cleanup.id
        if (id in rows) throw SQLiteConstraintException("UNIQUE constraint failed: pending_remote_cleanups.id")
        rows[id] = cleanup.copy(id = id)
        lastId = maxOf(lastId, id)
        return id
    }

    override suspend fun getPendingRemoteCleanups(): List<PendingRemoteCleanup> {
        calls += Call("getPendingRemoteCleanups")
        return cleanups
    }

    override suspend fun deletePendingRemoteCleanup(id: Long) {
        calls += Call("deletePendingRemoteCleanup", listOf(id))
        rows.remove(id)
    }

    fun wipeWhere(predicate: (PendingRemoteCleanup) -> Boolean) {
        rows.values.removeAll(predicate)
    }
}
