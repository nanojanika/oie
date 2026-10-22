package ee.nano.domain.repository

import ee.nano.domain.model.OwnCourseIdentity
import ee.nano.domain.model.OwnDocIdentity
import ee.nano.domain.model.SweptOwnRecord
import ee.nano.domain.model.SweptTargetCourse

interface ILocalDataWipe {
    suspend fun clearAllUserData()

    suspend fun deleteAllForTarget(targetUid: String)

    suspend fun deleteUnlinkedChildData(targetUid: String)

    suspend fun rowTargets(): Set<String>

    suspend fun hasUnsentForTarget(targetUid: String): Boolean

    suspend fun deleteSyncedOwnRecords(gone: List<OwnDocIdentity>): List<SweptOwnRecord>

    suspend fun deleteSyncedAdoptedOwnCourse(gone: OwnCourseIdentity): SweptOwnRecord?

    suspend fun syncedAdoptedOwnCourses(): List<OwnCourseIdentity>

    suspend fun restoreSweptOwnRecord(record: SweptOwnRecord): Boolean

    suspend fun deleteSyncedTargetCourses(targetUid: String, gone: List<OwnCourseIdentity>): List<SweptTargetCourse>

    suspend fun restoreSweptTargetCourse(swept: SweptTargetCourse): Boolean
}
