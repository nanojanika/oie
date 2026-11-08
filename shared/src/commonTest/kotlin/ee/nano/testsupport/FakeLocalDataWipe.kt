package ee.nano.testsupport

import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.OwnAdoption
import ee.nano.domain.model.OwnCourseIdentity
import ee.nano.domain.model.OwnDocIdentity
import ee.nano.domain.model.OwnTakenIdentity
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SweptTargetCourse
import ee.nano.domain.model.SyncState
import ee.nano.domain.model.SweptOwnRecord
import ee.nano.domain.repository.ILocalDataWipe

enum class LocalTable {
    DIARY_ENTRIES, QUICK_MARKS, SYMPTOM_MARKS, MEDICATION_COURSES, TAKEN_LOGS, CUSTOM_MEDICATIONS,
    PREDEFINED_MEDICATIONS, CUSTOM_SYMPTOMS, PREDEFINED_SYMPTOMS, CUSTOM_ICONS, PENDING_CLEANUPS,
}

data class LocalRow(val table: LocalTable, val targetUid: String?)

internal class FakeLocalDataWipe(
    private val pendingCleanups: FakePendingCleanupRepository? = null,
    private val medications: FakeMedicationRepository? = null,
) : ILocalDataWipe {

    private val stored = mutableListOf<LocalRow>()

    val rows: List<LocalRow> get() = stored.toList()

    fun seed(rows: List<LocalRow>) {
        stored += rows
    }

    override suspend fun clearAllUserData() {
        stored.retainAll { it.table in PREDEFINED_CATALOG }
        pendingCleanups?.wipeWhere { true }
    }

    override suspend fun deleteAllForTarget(targetUid: String) {
        stored.removeAll { it.targetUid == targetUid && it.table in PERSON_TABLES }
        pendingCleanups?.wipeWhere { it.targetUid == targetUid }
    }

    override suspend fun deleteUnlinkedChildData(targetUid: String) = deleteAllForTarget(targetUid)

    override suspend fun rowTargets(): Set<String> =
        stored.filter { it.table in PERSON_TABLES }.mapNotNull { it.targetUid }.toSet() +
            pendingCleanups?.cleanups.orEmpty().mapNotNull { it.targetUid }

    val unsentTargets = mutableSetOf<String>()

    override suspend fun hasUnsentForTarget(targetUid: String): Boolean =
        targetUid in unsentTargets || pendingCleanups?.cleanups.orEmpty().any { it.targetUid == targetUid }

    val ownDeletions = mutableListOf<List<OwnDocIdentity>>()

    var swept: (OwnDocIdentity) -> SweptOwnRecord? = { null }

    val restored = mutableListOf<SweptOwnRecord>()

    override suspend fun deleteSyncedOwnRecords(gone: List<OwnDocIdentity>): List<SweptOwnRecord> {
        ownDeletions += gone
        val repo = medications ?: return gone.mapNotNull(swept)
        return gone.mapNotNull { identity ->
            if (identity !is OwnCourseIdentity) return@mapNotNull swept(identity)
            val row = repo.getMedicationEntryByRemoteIdAndTarget(identity.docId, null)
                ?: repo.getMedicationEntry(identity.docId)?.takeIf { it.remoteId == null && it.targetUid == null }
            sweepOwnCourse(repo, row, identity)
        }
    }

    val adoptedOwnCourseDeletions = mutableListOf<OwnCourseIdentity>()

    override suspend fun deleteSyncedAdoptedOwnCourse(gone: OwnCourseIdentity): SweptOwnRecord? {
        adoptedOwnCourseDeletions += gone
        val repo = medications ?: return null
        return sweepOwnCourse(repo, repo.getMedicationEntryByRemoteIdAndTarget(gone.docId, null), gone)
    }

    private suspend fun sweepOwnCourse(repo: FakeMedicationRepository, row: MedicationEntry?, identity: OwnCourseIdentity): SweptOwnRecord? {
        val course = row?.takeIf { isCourse(it, identity, repo) && it.syncState == SyncState.SYNCED } ?: return null
        val logs = repo.takenLogs.filter { it.medicationEntryId == course.id }
        if (logs.any { it.syncState != SyncState.SYNCED }) return null
        repo.deleteMedicationEntryById(course.id)
        val name = identity.medicationName ?: repo.getMedicationRecord(course.medicationId)?.name
        return SweptOwnRecord(identity.copy(medicationName = name), course = course, takenLogs = logs)
    }

    val adopted = mutableListOf<Any>()

    var adoption: (Any) -> OwnAdoption = { OwnAdoption.WROTE }

    override suspend fun adoptOwnSymptomMark(server: SymptomMark): OwnAdoption = adoption(server).also { adopted += server }
    override suspend fun adoptOwnQuickMark(server: QuickMark): OwnAdoption = adoption(server).also { adopted += server }
    override suspend fun adoptOwnDiaryEntry(server: DiaryEntryWithDetails): OwnAdoption = adoption(server).also { adopted += server }
    override suspend fun adoptOwnCourse(server: MedicationEntry, record: MedicationRecord?): OwnAdoption = adoption(server).also { adopted += server }
    override suspend fun adoptOwnTakenLog(server: MedicationTakenLog, identity: OwnTakenIdentity): OwnAdoption = adoption(server).also { adopted += server }

    override suspend fun restoreSweptOwnRecord(record: SweptOwnRecord): Boolean {
        restored += record
        val repo = medications ?: return true
        val course = record.course ?: return true
        val identity = record.identity as OwnCourseIdentity
        val docId = course.remoteId ?: course.id
        val byRemoteId = repo.getMedicationEntryByRemoteIdAndTarget(docId, null)
        val ownUnderId = repo.getMedicationEntry(docId)?.takeIf { it.targetUid == null && it.remoteId == null }
        val same = listOfNotNull(byRemoteId, ownUnderId).firstOrNull { it.id != course.id && isCourse(it, identity, repo) }
        val free = byRemoteId == null && repo.getMedicationEntry(course.id) == null && repo.getMedicationRecord(course.medicationId) != null
        when {
            same != null -> record.takenLogs.forEach { repo.insertMedicationTakenLog(it.copy(medicationEntryId = same.id, syncState = SyncState.SYNCED)) }
            free -> {
                repo.insertMedicationEntryWithFreshId(course.copy(syncState = SyncState.SYNCED))
                record.takenLogs.forEach { repo.insertMedicationTakenLog(it.copy(syncState = SyncState.SYNCED)) }
            }
        }
        return same != null || free
    }

    override suspend fun syncedAdoptedOwnCourses(): List<OwnCourseIdentity> {
        val repo = medications ?: return emptyList()
        return repo.entries.filter { it.targetUid == null && it.syncState == SyncState.SYNCED && it.remoteId != null }
            .map { OwnCourseIdentity(requireNotNull(it.remoteId), it.createdAt, it.startDate, repo.getMedicationRecord(it.medicationId)?.name) }
    }

    val targetCourseDeletions = mutableListOf<Pair<String, List<OwnCourseIdentity>>>()

    var nextTargetCourseFailure: Exception? = null

    override suspend fun deleteSyncedTargetCourses(targetUid: String, gone: List<OwnCourseIdentity>): List<SweptTargetCourse> {
        targetCourseDeletions += targetUid to gone
        nextTargetCourseFailure?.let { nextTargetCourseFailure = null; throw it }
        val repo = medications ?: return emptyList()
        return gone.mapNotNull { identity ->
            val row = repo.getMedicationEntryByRemoteIdAndTarget(identity.docId, targetUid)?.takeIf { isCourse(it, identity, repo) }
            val logs = row?.let { repo.getMedicationTakenLogsForEntryInRange(it.id, "0000-01-01", "9999-12-31", targetUid) }.orEmpty()
            row?.takeIf { it.syncState == SyncState.SYNCED && logs.all { log -> log.syncState == SyncState.SYNCED } }?.let {
                repo.deleteMedicationEntryById(it.id)
                pendingCleanups?.wipeWhere { c -> c.kind in PendingRemoteCleanup.STATUS_KINDS && c.loserId == identity.docId && c.targetUid == targetUid }
                SweptTargetCourse(identity, it, logs)
            }
        }
    }

    val restoredCourses = mutableListOf<SweptTargetCourse>()

    override suspend fun restoreSweptTargetCourse(swept: SweptTargetCourse): Boolean {
        restoredCourses += swept
        val repo = medications ?: return false
        val course = swept.course
        val free = repo.getMedicationEntry(course.id) == null && repo.getMedicationRecord(course.medicationId) != null &&
            course.targetUid?.let { repo.getMedicationEntryByRemoteIdAndTarget(swept.identity.docId, it) } == null
        if (!free) return false
        repo.insertMedicationEntryWithFreshId(course.copy(syncState = SyncState.SYNCED))
        swept.takenLogs.forEach { repo.insertMedicationTakenLog(it.copy(syncState = SyncState.SYNCED)) }
        return true
    }

    private suspend fun isCourse(row: MedicationEntry, identity: OwnCourseIdentity, repo: FakeMedicationRepository): Boolean {
        val name = repo.getMedicationRecord(row.medicationId)?.name
        return row.createdAt == identity.createdAt || (row.startDate == identity.startDate && identity.medicationName != null && name == identity.medicationName)
    }

    private companion object {
        val PREDEFINED_CATALOG = setOf(LocalTable.PREDEFINED_MEDICATIONS, LocalTable.PREDEFINED_SYMPTOMS)
        val COURSE_TABLES = setOf(LocalTable.MEDICATION_COURSES, LocalTable.TAKEN_LOGS)
        val PERSON_TABLES = COURSE_TABLES + setOf(
            LocalTable.CUSTOM_MEDICATIONS, LocalTable.DIARY_ENTRIES, LocalTable.QUICK_MARKS,
            LocalTable.SYMPTOM_MARKS, LocalTable.PENDING_CLEANUPS,
        )
    }
}
