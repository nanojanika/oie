package ee.nano.testsupport

import androidx.sqlite.SQLiteException
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.repository.IPendingCleanupRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class FakePendingCleanupRepository : IPendingCleanupRepository {

    data class Call(val name: String, val args: List<Any?> = emptyList())

    private val rows = SortedKeyMap<Long, PendingRemoteCleanup>()
    private var lastId = 0L
    private val observed = MutableStateFlow<List<PendingRemoteCleanup>>(emptyList())

    private fun publish() { observed.value = rows.values.toList() }

    val calls = mutableListOf<Call>()

    val cleanups: List<PendingRemoteCleanup> get() = rows.values.toList()

    override suspend fun insertPendingRemoteCleanup(cleanup: PendingRemoteCleanup): Long {
        calls += Call("insertPendingRemoteCleanup", listOf(cleanup))
        val id = if (cleanup.id == 0L) lastId + 1 else cleanup.id
        if (id in rows) throw SQLiteException("UNIQUE constraint failed: pending_remote_cleanups.id")
        rows[id] = cleanup.copy(id = id)
        lastId = maxOf(lastId, id)
        publish()
        return id
    }

    override suspend fun insertPendingRemoteCleanupsAfter(change: suspend () -> List<PendingRemoteCleanup>): List<Long> =
        change().map { insertPendingRemoteCleanup(it) }

    override suspend fun getPendingRemoteCleanups(): List<PendingRemoteCleanup> {
        calls += Call("getPendingRemoteCleanups")
        return cleanups
    }

    override suspend fun deletePendingRemoteCleanup(id: Long) {
        calls += Call("deletePendingRemoteCleanup", listOf(id))
        rows.remove(id)
        publish()
    }

    override fun observePendingRemoteCleanups(): Flow<List<PendingRemoteCleanup>> = observed.asStateFlow()

    override suspend fun pendingRemoteCleanupExists(id: Long): Boolean {
        calls += Call("pendingRemoteCleanupExists", listOf(id))
        return id in rows
    }

    override suspend fun deletePendingRemoteCleanups(kind: String, loserId: Long, targetUid: String?) {
        calls += Call("deletePendingRemoteCleanups", listOf(kind, loserId, targetUid))
        rows.values.removeAll { it.kind == kind && it.loserId == loserId && it.targetUid == targetUid }
        publish()
    }

    fun wipeWhere(predicate: (PendingRemoteCleanup) -> Boolean) {
        rows.values.removeAll(predicate)
        publish()
    }
}
