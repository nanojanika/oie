package ee.nano.domain.repository

import ee.nano.domain.model.OutboxRow
import ee.nano.domain.model.SentRecord
import ee.nano.domain.model.ServerCopy
import ee.nano.domain.sync.SyncedCollection
import kotlinx.coroutines.flow.Flow

interface IOutboxRepository {
    suspend fun getPendingRows(): List<OutboxRow>

    fun observePendingCount(): Flow<Int>

    suspend fun markSynced(row: OutboxRow): Boolean

    suspend fun adoptServerCopy(row: OutboxRow, copy: ServerCopy): Boolean

    suspend fun isUnchanged(row: OutboxRow): Boolean

    suspend fun confirmSent(sent: SentRecord): Boolean

    suspend fun requeueSyncedRows(targetUid: String?)

    suspend fun requeueSyncedRecords(targetUid: String?, collection: SyncedCollection, docIds: Set<Long>): Set<Long>

    suspend fun rowTargets(): Set<String>
}
