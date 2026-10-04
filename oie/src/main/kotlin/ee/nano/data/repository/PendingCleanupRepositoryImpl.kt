package ee.nano.data.repository

import ee.nano.data.local.DiaryDao
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.repository.IPendingCleanupRepository

class PendingCleanupRepositoryImpl(private val dao: DiaryDao) : IPendingCleanupRepository {
    override suspend fun insertPendingRemoteCleanup(cleanup: PendingRemoteCleanup): Long = dao.insertPendingRemoteCleanup(cleanup)
    override suspend fun getPendingRemoteCleanups(): List<PendingRemoteCleanup> = dao.getPendingRemoteCleanups()
    override suspend fun deletePendingRemoteCleanup(id: Long) = dao.deletePendingRemoteCleanup(id)
}
