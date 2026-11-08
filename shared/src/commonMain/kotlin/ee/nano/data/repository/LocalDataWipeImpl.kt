package ee.nano.data.repository

import ee.nano.data.local.DiaryDao
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.OwnAdoption
import ee.nano.domain.model.OwnCourseIdentity
import ee.nano.domain.model.OwnDocIdentity
import ee.nano.domain.model.OwnTakenIdentity
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SweptOwnRecord
import ee.nano.domain.model.SweptTargetCourse
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.ILocalDataWipe

class LocalDataWipeImpl(private val dao: DiaryDao) : ILocalDataWipe {
    override suspend fun clearAllUserData() = dao.clearAllUserData()
    override suspend fun deleteAllForTarget(targetUid: String) = dao.deleteAllForTarget(targetUid)
    override suspend fun deleteUnlinkedChildData(targetUid: String) = dao.deleteUnlinkedChildData(targetUid)
    override suspend fun rowTargets(): Set<String> = dao.getRowTargets().toSet()
    override suspend fun hasUnsentForTarget(targetUid: String): Boolean = dao.hasUnsentForTarget(targetUid)
    override suspend fun deleteSyncedOwnRecords(gone: List<OwnDocIdentity>): List<SweptOwnRecord> = dao.deleteSyncedOwnRecords(gone)
    override suspend fun deleteSyncedAdoptedOwnCourse(gone: OwnCourseIdentity): SweptOwnRecord? = dao.deleteSyncedAdoptedOwnCourse(gone)
    override suspend fun syncedAdoptedOwnCourses(): List<OwnCourseIdentity> = dao.syncedAdoptedOwnCourses()
    override suspend fun restoreSweptOwnRecord(record: SweptOwnRecord): Boolean = dao.restoreSweptOwnRecord(record)
    override suspend fun adoptOwnSymptomMark(server: SymptomMark): OwnAdoption = dao.adoptOwnSymptomMark(server)
    override suspend fun adoptOwnQuickMark(server: QuickMark): OwnAdoption = dao.adoptOwnQuickMark(server)
    override suspend fun adoptOwnDiaryEntry(server: DiaryEntryWithDetails): OwnAdoption = dao.adoptOwnDiaryEntry(server)
    override suspend fun adoptOwnCourse(server: MedicationEntry, record: MedicationRecord?): OwnAdoption = dao.adoptOwnCourse(server, record)
    override suspend fun adoptOwnTakenLog(server: MedicationTakenLog, identity: OwnTakenIdentity): OwnAdoption = dao.adoptOwnTakenLog(server, identity)
    override suspend fun deleteSyncedTargetCourses(targetUid: String, gone: List<OwnCourseIdentity>): List<SweptTargetCourse> =
        dao.deleteSyncedTargetCourses(targetUid, gone)
    override suspend fun restoreSweptTargetCourse(swept: SweptTargetCourse): Boolean = dao.restoreSweptTargetCourse(swept)
}
