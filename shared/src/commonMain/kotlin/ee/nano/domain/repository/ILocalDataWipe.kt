package ee.nano.domain.repository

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

    suspend fun adoptOwnSymptomMark(server: SymptomMark): OwnAdoption

    suspend fun adoptOwnQuickMark(server: QuickMark): OwnAdoption

    suspend fun adoptOwnDiaryEntry(server: DiaryEntryWithDetails): OwnAdoption

    suspend fun adoptOwnCourse(server: MedicationEntry, record: MedicationRecord?): OwnAdoption

    suspend fun adoptOwnTakenLog(server: MedicationTakenLog, identity: OwnTakenIdentity): OwnAdoption

    suspend fun deleteSyncedTargetCourses(targetUid: String, gone: List<OwnCourseIdentity>): List<SweptTargetCourse>

    suspend fun restoreSweptTargetCourse(swept: SweptTargetCourse): Boolean
}
