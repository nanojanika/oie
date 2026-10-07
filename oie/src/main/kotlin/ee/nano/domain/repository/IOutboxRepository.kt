package ee.nano.domain.repository

import ee.nano.domain.model.OutboxRow
import ee.nano.domain.model.SentRecord

interface IOutboxRepository {
    suspend fun getPendingRows(): List<OutboxRow>

    suspend fun markSynced(row: OutboxRow): Boolean

    suspend fun isUnchanged(row: OutboxRow): Boolean

    suspend fun confirmSent(sent: SentRecord): Boolean
}
