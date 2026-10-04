package ee.nano.data.repository

import ee.nano.data.local.DiaryDao
import ee.nano.domain.repository.ILocalDataWipe

class LocalDataWipeImpl(private val dao: DiaryDao) : ILocalDataWipe {
    override suspend fun clearAllUserData() = dao.clearAllUserData()
    override suspend fun deleteAllForTarget(targetUid: String) = dao.deleteAllForTarget(targetUid)
    override suspend fun deleteMedicationForTarget(targetUid: String) = dao.deleteMedicationForTarget(targetUid)
}
