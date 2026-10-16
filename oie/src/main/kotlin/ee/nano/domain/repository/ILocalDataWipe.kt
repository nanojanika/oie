package ee.nano.domain.repository

import ee.nano.domain.model.OwnDocIdentity
import ee.nano.domain.model.SweptOwnRecord

interface ILocalDataWipe {
    suspend fun clearAllUserData()

    suspend fun deleteAllForTarget(targetUid: String)

    suspend fun deleteUnlinkedChildData(targetUid: String)

    suspend fun rowTargets(): Set<String>

    suspend fun deleteSyncedOwnRecords(gone: List<OwnDocIdentity>): List<SweptOwnRecord>

    suspend fun restoreSweptOwnRecord(record: SweptOwnRecord): Boolean
}
