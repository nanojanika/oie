package ee.nano.domain.repository

import ee.nano.domain.model.PendingRemoteCleanup

interface IPendingCleanupRepository {
    suspend fun insertPendingRemoteCleanup(cleanup: PendingRemoteCleanup): Long

    suspend fun getPendingRemoteCleanups(): List<PendingRemoteCleanup>

    suspend fun deletePendingRemoteCleanup(id: Long)
}
