package ee.nano.domain.repository

import ee.nano.domain.model.PendingRemoteCleanup
import kotlinx.coroutines.flow.Flow

interface IPendingCleanupRepository {
    suspend fun insertPendingRemoteCleanup(cleanup: PendingRemoteCleanup): Long

    suspend fun insertPendingRemoteCleanupsAfter(change: suspend () -> List<PendingRemoteCleanup>): List<Long>

    suspend fun getPendingRemoteCleanups(): List<PendingRemoteCleanup>

    suspend fun deletePendingRemoteCleanup(id: Long)

    fun observePendingRemoteCleanups(): Flow<List<PendingRemoteCleanup>>

    suspend fun pendingRemoteCleanupExists(id: Long): Boolean

    suspend fun deletePendingRemoteCleanups(kind: String, loserId: Long, targetUid: String?)
}
