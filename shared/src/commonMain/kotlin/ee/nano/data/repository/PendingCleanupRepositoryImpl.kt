package ee.nano.data.repository

import ee.nano.data.local.DiaryDao
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.repository.IPendingCleanupRepository
import kotlinx.coroutines.flow.Flow

class PendingCleanupRepositoryImpl(private val dao: DiaryDao) : IPendingCleanupRepository {
    override suspend fun insertPendingRemoteCleanup(cleanup: PendingRemoteCleanup): Long = dao.insertPendingRemoteCleanup(cleanup)
    override suspend fun insertPendingRemoteCleanupsAfter(change: suspend () -> List<PendingRemoteCleanup>): List<Long> =
        dao.insertPendingRemoteCleanupsAfter(change)
    override suspend fun getPendingRemoteCleanups(): List<PendingRemoteCleanup> = dao.getPendingRemoteCleanups()
    override suspend fun deletePendingRemoteCleanup(id: Long) = dao.deletePendingRemoteCleanup(id)
    override fun observePendingRemoteCleanups(): Flow<List<PendingRemoteCleanup>> = dao.observePendingRemoteCleanups()
    override suspend fun pendingRemoteCleanupExists(id: Long): Boolean = dao.pendingRemoteCleanupExists(id)
    override suspend fun deletePendingRemoteCleanups(kind: String, loserId: Long, targetUid: String?) =
        dao.deletePendingRemoteCleanups(kind, loserId, targetUid)
}
