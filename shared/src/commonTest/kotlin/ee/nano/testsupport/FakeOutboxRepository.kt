package ee.nano.testsupport

import ee.nano.domain.model.OutboxRow
import ee.nano.domain.model.SentRecord
import ee.nano.domain.model.ServerCopy
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.sync.SyncedCollection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeOutboxRepository : IOutboxRepository {
    data class Record(val targetUid: String?, val collection: SyncedCollection, val docId: Long)

    val synced = mutableSetOf<Record>()
    val pending = mutableSetOf<Record>()
    val requeueCalls = mutableListOf<Pair<String?, SyncedCollection>>()
    var requeueFailure: Exception? = null

    override suspend fun getPendingRows(): List<OutboxRow> = emptyList()
    override fun observePendingCount(): Flow<Int> = MutableStateFlow(0)
    override suspend fun markSynced(row: OutboxRow) = false
    override suspend fun adoptServerCopy(row: OutboxRow, copy: ServerCopy) = false
    override suspend fun isUnchanged(row: OutboxRow) = false
    override suspend fun confirmSent(sent: SentRecord) = false
    override suspend fun requeueSyncedRows(targetUid: String?) = Unit
    override suspend fun rowTargets(): Set<String> = emptySet()

    override suspend fun requeueSyncedRecords(targetUid: String?, collection: SyncedCollection, docIds: Set<Long>): Set<Long> {
        requeueFailure?.let { throw it }
        requeueCalls += targetUid to collection
        val asked = docIds.map { Record(targetUid, collection, it) }
        asked.filter { it in synced }.forEach {
            synced -= it
            pending += it
        }
        return asked.filter { it in pending }.mapTo(HashSet()) { it.docId }
    }
}
