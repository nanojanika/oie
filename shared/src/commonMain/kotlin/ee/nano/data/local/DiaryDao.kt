package ee.nano.data.local

import ee.nano.domain.model.*
import ee.nano.domain.model.OwnAdoption.HELD
import ee.nano.domain.model.OwnAdoption.SKIPPED
import ee.nano.domain.model.OwnAdoption.WROTE
import ee.nano.domain.model.SyncState.PENDING
import ee.nano.domain.model.SyncState.SYNCED
import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Update
import ee.nano.domain.sync.SyncedCollection
import ee.nano.domain.sync.SyncedCollection.DIARY_ENTRIES
import ee.nano.domain.sync.SyncedCollection.MEDICATION_ENTRIES
import ee.nano.domain.sync.SyncedCollection.MEDICATION_RECORDS
import ee.nano.domain.sync.SyncedCollection.MEDICATION_TAKEN_LOGS
import ee.nano.domain.sync.SyncedCollection.QUICK_MARKS
import ee.nano.domain.sync.SyncedCollection.SYMPTOM_MARKS
import kotlinx.coroutines.flow.Flow

@Dao
interface DiaryDao : SymptomDao, MedicationDao {

    @Insert
    suspend fun insertEntry(entry: DiaryEntry): Long

    @Update
    suspend fun updateEntry(entry: DiaryEntry)

    @Delete
    suspend fun deleteEntry(entry: DiaryEntry)

    @Query("SELECT * FROM diary_entries WHERE date = :date AND target_uid IS :targetUid ORDER BY created_at DESC")
    suspend fun getEntriesForDate(date: String, targetUid: String?): List<DiaryEntry>

    @Query("SELECT * FROM diary_entries WHERE id = :id")
    suspend fun getEntryById(id: Long): DiaryEntry?

    @Transaction
    @Query("SELECT * FROM diary_entries WHERE id = :id")
    suspend fun getEntryWithRows(id: Long): DiaryEntryWithRows?

    @Transaction
    @Query("SELECT * FROM diary_entries WHERE date = :date AND target_uid IS :targetUid ORDER BY created_at DESC LIMIT 1")
    suspend fun getEntryWithRowsForDate(date: String, targetUid: String?): DiaryEntryWithRows?

    @Query("SELECT DISTINCT date FROM diary_entries WHERE date >= :yearMonth || '-' AND date < :yearMonth || '.' AND target_uid IS :targetUid")
    suspend fun getDatesWithEntries(yearMonth: String, targetUid: String?): List<String>

    @Query("SELECT * FROM diary_entries WHERE date BETWEEN :startDate AND :endDate AND target_uid IS :targetUid ORDER BY date ASC")
    suspend fun getEntriesInRange(startDate: String, endDate: String, targetUid: String?): List<DiaryEntry>

    @Transaction
    suspend fun hasAnyDiaryData(targetUid: String?): Boolean {
        val entryCount = getEntryCount(targetUid)
        if (entryCount > 0) return true
        val markCount = getSymptomMarkCount(targetUid)
        if (markCount > 0) return true
        val quickMarkCount = getQuickMarkCount(targetUid)
        return quickMarkCount > 0
    }

    @Query("SELECT COUNT(*) FROM diary_entries WHERE target_uid IS :targetUid")
    suspend fun getEntryCount(targetUid: String?): Int

    @Query("SELECT COUNT(*) FROM symptom_marks WHERE target_uid IS :targetUid")
    suspend fun getSymptomMarkCount(targetUid: String?): Int

    @Query("SELECT COUNT(*) FROM quick_marks WHERE target_uid IS :targetUid")
    suspend fun getQuickMarkCount(targetUid: String?): Int

    @Insert
    suspend fun insertAllergen(allergen: AllergenEntry): Long

    @Delete
    suspend fun deleteAllergen(allergen: AllergenEntry)

    @Query("SELECT * FROM allergen_entries WHERE diary_entry_id = :entryId")
    suspend fun getAllergensForEntryOnce(entryId: Long): List<AllergenEntry>

    @Query("DELETE FROM allergen_entries WHERE diary_entry_id = :entryId")
    suspend fun deleteAllergensByEntry(entryId: Long)

    @Transaction
    suspend fun replaceEntryRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>) {
        DayRecordConstraints.requireOwnRows(entry, symptoms, allergens)
        updateEntry(entry)
        deleteDiarySymptomsByEntry(entry.id)
        deleteAllergensByEntry(entry.id)
        symptoms.forEach { insertDiarySymptom(it) }
        allergens.forEach { insertAllergen(it) }
    }

    @Transaction
    suspend fun insertEntryWithRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>): Long {
        val id = insertEntry(entry)
        symptoms.forEach { insertDiarySymptom(it.copy(diaryEntryId = id)) }
        allergens.forEach { insertAllergen(it.copy(diaryEntryId = id)) }
        return id
    }

    @Transaction
    suspend fun replaceEntryRowsQueuingCleanup(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>, cleanup: PendingRemoteCleanup) {
        replaceEntryRows(entry, symptoms, allergens)
        insertPendingRemoteCleanup(cleanup)
    }

    @Transaction
    @Query("""
        SELECT ae.* FROM allergen_entries ae
        INNER JOIN diary_entries de ON ae.diary_entry_id = de.id
        WHERE de.date BETWEEN :start AND :end
          AND de.target_uid IS :targetUid
    """)
    suspend fun getAllergensInRange(start: String, end: String, targetUid: String?): List<AllergenEntry>

    @Insert
    suspend fun insertQuickMark(mark: QuickMark): Long

    @Delete
    suspend fun deleteQuickMark(mark: QuickMark)

    @Update
    suspend fun updateQuickMark(mark: QuickMark): Int

    @Query("SELECT * FROM quick_marks WHERE date = :date AND target_uid IS :targetUid ORDER BY created_at ASC")
    suspend fun getQuickMarksForDate(date: String, targetUid: String?): List<QuickMark>

    @Query("SELECT * FROM quick_marks WHERE date >= :yearMonth || '-' AND date < :yearMonth || '.' AND target_uid IS :targetUid ORDER BY date ASC, created_at ASC")
    suspend fun getQuickMarksForMonth(yearMonth: String, targetUid: String?): List<QuickMark>

    @Query("SELECT * FROM quick_marks WHERE date BETWEEN :startDate AND :endDate AND target_uid IS :targetUid ORDER BY date ASC, created_at ASC")
    suspend fun getQuickMarksInRange(startDate: String, endDate: String, targetUid: String?): List<QuickMark>

    @Insert
    suspend fun insertSymptomMark(mark: SymptomMark): Long

    @Delete
    suspend fun deleteSymptomMark(mark: SymptomMark)

    @Update
    suspend fun updateSymptomMark(mark: SymptomMark)

    @Query("SELECT * FROM symptom_marks WHERE date = :date AND target_uid IS :targetUid LIMIT 1")
    suspend fun getSymptomMarkForDate(date: String, targetUid: String?): SymptomMark?

    @Query("SELECT * FROM symptom_marks WHERE id = :id")
    suspend fun getSymptomMarkById(id: Long): SymptomMark?

    @Query("SELECT * FROM symptom_marks WHERE target_uid IS NULL ORDER BY date ASC")
    suspend fun getAllSelfSymptomMarks(): List<SymptomMark>

    @Query("SELECT * FROM symptom_marks WHERE date BETWEEN :startDate AND :endDate AND target_uid IS :targetUid ORDER BY date ASC")
    suspend fun getSymptomMarksInRange(startDate: String, endDate: String, targetUid: String?): List<SymptomMark>

    @Query("SELECT date FROM symptom_marks WHERE date BETWEEN :startDate AND :endDate AND target_uid IS :targetUid AND marked = 1")
    suspend fun getMarkedDatesInRange(startDate: String, endDate: String, targetUid: String?): List<String>

    @Query("SELECT * FROM diary_entries WHERE sync_state = 'PENDING' ORDER BY updated_at ASC, id ASC")
    suspend fun getPendingDiaryEntries(): List<DiaryEntry>

    @Query("SELECT * FROM quick_marks WHERE sync_state = 'PENDING' ORDER BY updated_at ASC, id ASC")
    suspend fun getPendingQuickMarks(): List<QuickMark>

    @Query("SELECT * FROM symptom_marks WHERE sync_state = 'PENDING' ORDER BY updated_at ASC, id ASC")
    suspend fun getPendingSymptomMarks(): List<SymptomMark>

    @Query(
        "SELECT (SELECT COUNT(*) FROM diary_entries WHERE sync_state = 'PENDING')" +
            " + (SELECT COUNT(*) FROM quick_marks WHERE sync_state = 'PENDING')" +
            " + (SELECT COUNT(*) FROM symptom_marks WHERE sync_state = 'PENDING')" +
            " + (SELECT COUNT(*) FROM medication_records WHERE sync_state = 'PENDING')" +
            " + (SELECT COUNT(*) FROM medication_entries WHERE sync_state = 'PENDING')" +
            " + (SELECT COUNT(*) FROM medication_taken_log WHERE sync_state = 'PENDING')"
    )
    fun observePendingOutboxCount(): Flow<Int>

    @Query("UPDATE diary_entries SET sync_state = 'SYNCED' WHERE id = :id AND updated_at = :updatedAt AND sync_state = 'PENDING'")
    suspend fun markDiaryEntrySynced(id: Long, updatedAt: Long): Int

    @Query("UPDATE quick_marks SET sync_state = 'SYNCED' WHERE id = :id AND updated_at = :updatedAt AND sync_state = 'PENDING'")
    suspend fun markQuickMarkSynced(id: Long, updatedAt: Long): Int

    @Query("UPDATE symptom_marks SET sync_state = 'SYNCED' WHERE id = :id AND updated_at = :updatedAt AND sync_state = 'PENDING'")
    suspend fun markSymptomMarkSynced(id: Long, updatedAt: Long): Int

    @Query("UPDATE diary_entries SET sync_state = 'PENDING', updated_at = :updatedAt WHERE id = :id")
    suspend fun markDiaryEntryPending(id: Long, updatedAt: Long)

    @Transaction
    suspend fun changeEntryRows(entryId: Long, updatedAt: Long, change: suspend () -> Unit) {
        change()
        markDiaryEntryPending(entryId, updatedAt)
    }

    @Transaction
    suspend fun adoptServerQuickMark(id: Long, restoredStamp: Long, server: QuickMark): Boolean {
        val local = getQuickMarkById(id)?.takeIf { it.syncState == PENDING && it.updatedAt == restoredStamp } ?: return false
        return updateQuickMark(
            server.copy(id = local.id, date = local.date, createdAt = local.createdAt, targetUid = local.targetUid, syncState = SYNCED)
        ) > 0
    }

    @Transaction
    suspend fun adoptServerSymptomMark(id: Long, restoredStamp: Long, server: SymptomMark): Boolean {
        val local = getSymptomMarkById(id)?.takeIf { it.syncState == PENDING && it.updatedAt == restoredStamp } ?: return false
        updateSymptomMark(
            server.copy(id = local.id, date = local.date, createdAt = local.createdAt, targetUid = local.targetUid, syncState = SYNCED)
        )
        return true
    }

    @Transaction
    suspend fun adoptServerDiaryEntry(id: Long, restoredStamp: Long, server: DiaryEntryWithDetails): Boolean {
        val local = getEntryById(id)?.takeIf { it.syncState == PENDING && it.updatedAt == restoredStamp } ?: return false
        val symptomIds = localSymptomIds(server) ?: return markDiaryEntrySynced(id, restoredStamp) > 0
        replaceEntryRows(
            server.entry.copy(id = local.id, date = local.date, createdAt = local.createdAt, targetUid = local.targetUid, syncState = SYNCED),
            server.symptoms.distinctBy { it.symptomId }.map { it.copy(diaryEntryId = local.id, symptomId = symptomIds.getValue(it.symptomId)) },
            server.allergens.map { it.copy(id = 0, diaryEntryId = local.id) }
        )
        return true
    }

    private suspend fun localSymptomIds(server: DiaryEntryWithDetails): Map<Long, Long>? {
        val localRecords = getAllSymptomsOnce()
        val byId = localRecords.associateBy { it.id }
        val byName = localRecords.associateBy { it.nameEt.trim() }
        val serverRecords = server.symptomRecords.associateBy { it.id }
        return server.symptoms.map { it.symptomId }.distinct().associateWith { serverId ->
            val record = serverRecords[serverId]
            val local = byId[serverId]
            when {
                record == null -> local?.id ?: return null
                local != null && (!record.isCustom || local.nameEt.trim() == record.nameEt.trim()) -> local.id
                else -> byName[record.nameEt.trim()]?.id ?: insertSymptom(record.copy(id = if (local == null) record.id else 0))
            }
        }
    }

    @Query("SELECT * FROM quick_marks WHERE id = :id")
    suspend fun getQuickMarkById(id: Long): QuickMark?

    @Query(
        "SELECT l.* FROM medication_taken_log l INNER JOIN medication_entries e ON e.id = l.medication_entry_id " +
            "WHERE (e.remote_id = :canonicalId OR (e.remote_id IS NULL AND e.id = :canonicalId)) AND l.date = :date AND l.sync_state = 'PENDING'"
    )
    suspend fun getPendingTakenLogsOfFact(canonicalId: Long, date: String): List<MedicationTakenLog>

    @Transaction
    suspend fun requeueSyncedRows(targetUid: String?) {
        requeueSyncedMedicationRecords(targetUid)
        requeueSyncedMedicationEntries(targetUid)
        requeueSyncedMedicationTakenLogs(targetUid)
        requeueSyncedDiaryEntries(targetUid)
        requeueSyncedQuickMarks(targetUid)
        requeueSyncedSymptomMarks(targetUid)
    }

    @Query("UPDATE medication_records SET sync_state = 'PENDING' WHERE target_uid IS :targetUid AND sync_state = 'SYNCED' AND is_custom = 1")
    suspend fun requeueSyncedMedicationRecords(targetUid: String?): Int

    @Query("UPDATE medication_entries SET sync_state = 'PENDING' WHERE target_uid IS :targetUid AND sync_state = 'SYNCED'")
    suspend fun requeueSyncedMedicationEntries(targetUid: String?): Int

    @Query(
        "UPDATE medication_taken_log SET sync_state = 'PENDING' WHERE sync_state = 'SYNCED' " +
            "AND medication_entry_id IN (SELECT id FROM medication_entries WHERE target_uid IS :targetUid)"
    )
    suspend fun requeueSyncedMedicationTakenLogs(targetUid: String?): Int

    @Query("UPDATE diary_entries SET sync_state = 'PENDING' WHERE target_uid IS :targetUid AND sync_state = 'SYNCED'")
    suspend fun requeueSyncedDiaryEntries(targetUid: String?): Int

    @Query("UPDATE quick_marks SET sync_state = 'PENDING' WHERE target_uid IS :targetUid AND sync_state = 'SYNCED'")
    suspend fun requeueSyncedQuickMarks(targetUid: String?): Int

    @Query("UPDATE symptom_marks SET sync_state = 'PENDING' WHERE target_uid IS :targetUid AND sync_state = 'SYNCED'")
    suspend fun requeueSyncedSymptomMarks(targetUid: String?): Int

    @Transaction
    suspend fun requeueSyncedRecords(targetUid: String?, collection: SyncedCollection, docIds: Set<Long>): Set<Long> =
        if (collection == MEDICATION_TAKEN_LOGS) requeueTakenLogsOf(targetUid, docIds).toSet()
        else docIds.chunked(REQUEUE_CHUNK).flatMapTo(HashSet()) { ids ->
            when (collection) {
                SYMPTOM_MARKS -> { requeueSymptomMarksOf(targetUid, ids); pendingSymptomMarkIds(targetUid, ids) }
                QUICK_MARKS -> { requeueQuickMarksOf(targetUid, ids); pendingQuickMarkIds(targetUid, ids) }
                DIARY_ENTRIES -> { requeueDiaryEntriesOf(targetUid, ids); pendingDiaryEntryIds(targetUid, ids) }
                MEDICATION_RECORDS -> { requeueCustomRecordsOf(targetUid, ids); pendingRecordIds(targetUid, ids) }
                MEDICATION_ENTRIES -> { requeueCoursesOf(targetUid, ids); pendingCourseDocIds(targetUid, ids) }
                MEDICATION_TAKEN_LOGS -> error("taken logs are matched by fact id above")
            }
        }

    suspend fun requeueTakenLogsOf(targetUid: String?, factIds: Set<Long>): List<Long> {
        val facts = unsentOrSyncedTakenLogs(targetUid).filter { medicationTakenFactId(it.canonicalId, it.date) in factIds }
        facts.filter { it.syncState == SYNCED.name }.map { it.logId }.chunked(REQUEUE_CHUNK).forEach { requeueTakenLogIds(it) }
        return facts.map { medicationTakenFactId(it.canonicalId, it.date) }
    }

    @Query("UPDATE symptom_marks SET sync_state = 'PENDING' WHERE target_uid IS :targetUid AND sync_state = 'SYNCED' AND id IN (:ids)")
    suspend fun requeueSymptomMarksOf(targetUid: String?, ids: List<Long>): Int

    @Query("SELECT id FROM symptom_marks WHERE target_uid IS :targetUid AND sync_state = 'PENDING' AND id IN (:ids)")
    suspend fun pendingSymptomMarkIds(targetUid: String?, ids: List<Long>): List<Long>

    @Query("UPDATE quick_marks SET sync_state = 'PENDING' WHERE target_uid IS :targetUid AND sync_state = 'SYNCED' AND id IN (:ids)")
    suspend fun requeueQuickMarksOf(targetUid: String?, ids: List<Long>): Int

    @Query("SELECT id FROM quick_marks WHERE target_uid IS :targetUid AND sync_state = 'PENDING' AND id IN (:ids)")
    suspend fun pendingQuickMarkIds(targetUid: String?, ids: List<Long>): List<Long>

    @Query("UPDATE diary_entries SET sync_state = 'PENDING' WHERE target_uid IS :targetUid AND sync_state = 'SYNCED' AND id IN (:ids)")
    suspend fun requeueDiaryEntriesOf(targetUid: String?, ids: List<Long>): Int

    @Query("SELECT id FROM diary_entries WHERE target_uid IS :targetUid AND sync_state = 'PENDING' AND id IN (:ids)")
    suspend fun pendingDiaryEntryIds(targetUid: String?, ids: List<Long>): List<Long>

    @Query(
        "UPDATE medication_records SET sync_state = 'PENDING' " +
            "WHERE target_uid IS :targetUid AND sync_state = 'SYNCED' AND is_custom = 1 AND id IN (:ids)"
    )
    suspend fun requeueCustomRecordsOf(targetUid: String?, ids: List<Long>): Int

    @Query("SELECT id FROM medication_records WHERE target_uid IS :targetUid AND sync_state = 'PENDING' AND is_custom = 1 AND id IN (:ids)")
    suspend fun pendingRecordIds(targetUid: String?, ids: List<Long>): List<Long>

    @Query(
        "UPDATE medication_entries SET sync_state = 'PENDING' " +
            "WHERE target_uid IS :targetUid AND sync_state = 'SYNCED' AND COALESCE(remote_id, id) IN (:ids)"
    )
    suspend fun requeueCoursesOf(targetUid: String?, ids: List<Long>): Int

    @Query(
        "SELECT COALESCE(remote_id, id) FROM medication_entries " +
            "WHERE target_uid IS :targetUid AND sync_state = 'PENDING' AND COALESCE(remote_id, id) IN (:ids)"
    )
    suspend fun pendingCourseDocIds(targetUid: String?, ids: List<Long>): List<Long>

    @Query(
        "SELECT l.id AS logId, COALESCE(e.remote_id, e.id) AS canonicalId, l.date AS date, l.sync_state AS syncState " +
            "FROM medication_taken_log l INNER JOIN medication_entries e ON e.id = l.medication_entry_id " +
            "WHERE e.target_uid IS :targetUid AND l.sync_state IN ('SYNCED', 'PENDING')"
    )
    suspend fun unsentOrSyncedTakenLogs(targetUid: String?): List<TakenLogFact>

    @Query("UPDATE medication_taken_log SET sync_state = 'PENDING' WHERE sync_state = 'SYNCED' AND id IN (:ids)")
    suspend fun requeueTakenLogIds(ids: List<Long>): Int

    @Query(
        "SELECT target_uid FROM diary_entries WHERE target_uid IS NOT NULL" +
            " UNION SELECT target_uid FROM quick_marks WHERE target_uid IS NOT NULL" +
            " UNION SELECT target_uid FROM symptom_marks WHERE target_uid IS NOT NULL" +
            " UNION SELECT target_uid FROM medication_records WHERE target_uid IS NOT NULL" +
            " UNION SELECT target_uid FROM medication_entries WHERE target_uid IS NOT NULL" +
            " UNION SELECT target_uid FROM pending_remote_cleanups WHERE target_uid IS NOT NULL"
    )
    suspend fun getRowTargets(): List<String>

    @Query("SELECT * FROM diary_entries WHERE date >= :startDate")
    suspend fun getEveryonesEntriesSince(startDate: String): List<DiaryEntry>

    @Query("SELECT * FROM symptom_marks WHERE date >= :startDate AND marked = 1")
    suspend fun getEveryonesSymptomMarksSince(startDate: String): List<SymptomMark>

    @Query("SELECT * FROM quick_marks WHERE date >= :startDate")
    suspend fun getEveryonesQuickMarksSince(startDate: String): List<QuickMark>

    @Query(
        "SELECT MIN(date) FROM (SELECT MIN(date) AS date FROM diary_entries" +
            " UNION ALL SELECT MIN(date) FROM symptom_marks UNION ALL SELECT MIN(date) FROM quick_marks)"
    )
    suspend fun getFirstRecordDate(): String?

    @Insert
    suspend fun insertPendingRemoteCleanup(cleanup: PendingRemoteCleanup): Long

    @Transaction
    suspend fun insertPendingRemoteCleanupsAfter(change: suspend () -> List<PendingRemoteCleanup>): List<Long> =
        change().map { insertPendingRemoteCleanup(it) }

    @Query("SELECT * FROM pending_remote_cleanups ORDER BY id ASC")
    suspend fun getPendingRemoteCleanups(): List<PendingRemoteCleanup>

    @Query("DELETE FROM pending_remote_cleanups WHERE id = :id")
    suspend fun deletePendingRemoteCleanup(id: Long)

    @Query("SELECT * FROM pending_remote_cleanups ORDER BY id ASC")
    fun observePendingRemoteCleanups(): Flow<List<PendingRemoteCleanup>>

    @Query("SELECT EXISTS(SELECT 1 FROM pending_remote_cleanups WHERE id = :id)")
    suspend fun pendingRemoteCleanupExists(id: Long): Boolean

    @Query("DELETE FROM pending_remote_cleanups WHERE kind = :kind AND loser_id = :loserId AND target_uid IS :targetUid")
    suspend fun deletePendingRemoteCleanups(kind: String, loserId: Long, targetUid: String?)

    @Query("DELETE FROM pending_remote_cleanups")
    suspend fun deleteAllPendingRemoteCleanups()

    @Query("DELETE FROM pending_remote_cleanups WHERE target_uid = :targetUid")
    suspend fun deletePendingRemoteCleanupsForTarget(targetUid: String)

    @Query(
        "SELECT EXISTS(SELECT 1 FROM diary_entries WHERE target_uid = :targetUid AND sync_state = 'PENDING')" +
            " OR EXISTS(SELECT 1 FROM quick_marks WHERE target_uid = :targetUid AND sync_state = 'PENDING')" +
            " OR EXISTS(SELECT 1 FROM symptom_marks WHERE target_uid = :targetUid AND sync_state = 'PENDING')" +
            " OR EXISTS(SELECT 1 FROM medication_records WHERE target_uid = :targetUid AND sync_state = 'PENDING' AND is_custom = 1)" +
            " OR EXISTS(SELECT 1 FROM medication_entries WHERE target_uid = :targetUid AND sync_state = 'PENDING')" +
            " OR EXISTS(SELECT 1 FROM medication_taken_log l JOIN medication_entries e ON l.medication_entry_id = e.id" +
            " WHERE e.target_uid = :targetUid AND l.sync_state = 'PENDING')" +
            " OR EXISTS(SELECT 1 FROM pending_remote_cleanups WHERE target_uid = :targetUid)"
    )
    suspend fun hasUnsentForTarget(targetUid: String): Boolean

    @Transaction
    suspend fun clearAllUserData() {
        deleteAllDiaryEntries()
        deleteAllQuickMarks()
        deleteAllSymptomMarks()
        deleteAllMedicationEntries()
        deleteAllMedicationTakenLogs()
        deleteAllCustomIcons()
        deleteCustomSymptomRecords()
        deleteCustomMedicationRecords()
        deleteAllPendingRemoteCleanups()
    }

    @Query("DELETE FROM diary_entries")
    suspend fun deleteAllDiaryEntries()

    @Query("DELETE FROM quick_marks")
    suspend fun deleteAllQuickMarks()

    @Query("DELETE FROM symptom_marks")
    suspend fun deleteAllSymptomMarks()

    @Transaction
    suspend fun deleteAllForTarget(targetUid: String) {
        deleteMedicationTakenLogsForTarget(targetUid)
        deleteMedicationEntriesForTarget(targetUid)
        deleteCustomMedicationRecordsForTarget(targetUid)
        deleteDiaryEntriesForTarget(targetUid)
        deleteQuickMarksForTarget(targetUid)
        deleteSymptomMarksForTarget(targetUid)
        deletePendingRemoteCleanupsForTarget(targetUid)
    }

    @Transaction
    suspend fun deleteUnlinkedChildData(targetUid: String) {
        deleteAllForTarget(targetUid)
    }

    @Transaction
    suspend fun deleteSyncedOwnRecords(gone: List<OwnDocIdentity>): List<SweptOwnRecord> = gone.mapNotNull { identity ->
        when (identity) {
            is OwnMarkIdentity -> sweepOwnMark(identity)
            is OwnQuickMarkIdentity -> sweepOwnQuickMark(identity)
            is OwnEntryIdentity -> sweepOwnEntry(identity)
            is OwnCourseIdentity -> sweepOwnCourse(ownCourseOf(identity), identity)
            is OwnTakenIdentity -> ownCourseOf(identity.course)
                ?.let { getMedicationTakenLogForDate(it.id, identity.date, null) }
                ?.takeIf { it.syncState == SYNCED }
                ?.let { deleteMedicationTakenLogById(it.id); SweptOwnRecord(identity) }
        }
    }

    suspend fun sweepOwnMark(identity: OwnMarkIdentity): SweptOwnRecord? = getSymptomMarkById(identity.docId)
        ?.takeIf { it.isSyncedOwn() && it.date == identity.date && it.createdAt == identity.createdAt }
        ?.let { deleteSymptomMarkRow(it.id); SweptOwnRecord(identity, mark = it) }

    suspend fun sweepOwnQuickMark(identity: OwnQuickMarkIdentity): SweptOwnRecord? = getQuickMarkById(identity.docId)
        ?.takeIf { it.isSyncedOwn() && it.sameAs(identity) }
        ?.let { deleteQuickMarkRow(it.id); SweptOwnRecord(identity, quickMark = it) }

    suspend fun sweepOwnEntry(identity: OwnEntryIdentity): SweptOwnRecord? = getEntryWithRowsForDate(identity.date, null)
        ?.takeIf { it.entry.id == identity.docId && it.entry.createdAt == identity.createdAt && it.entry.syncState == SYNCED }
        ?.let { deleteSyncedOwnDiaryEntries(listOf(it.entry.id)); SweptOwnRecord(identity, entry = it) }

    @Transaction
    suspend fun deleteSyncedAdoptedOwnCourse(gone: OwnCourseIdentity): SweptOwnRecord? =
        sweepOwnCourse(getMedicationEntryByRemoteIdAndTarget(gone.docId, null)?.takeIf { isSameCourse(it, gone) }, gone)

    suspend fun sweepOwnCourse(row: MedicationEntry?, identity: OwnCourseIdentity): SweptOwnRecord? {
        val course = row?.takeIf { it.syncState == SYNCED && countUnsentTakenLogs(it.id) == 0 } ?: return null
        val logs = getMedicationTakenLogsOfEntry(course.id)
        deleteMedicationEntryById(course.id)
        val name = identity.medicationName ?: getMedicationRecord(course.medicationId)?.name
        return SweptOwnRecord(identity.copy(medicationName = name), course = course, takenLogs = logs)
    }

    suspend fun ownCourseOf(identity: OwnCourseIdentity): MedicationEntry? {
        val row = getMedicationEntryByRemoteIdAndTarget(identity.docId, null)
            ?: getMedicationEntry(identity.docId)?.takeIf { it.remoteId == null && it.targetUid == null }
            ?: return null
        return row.takeIf { isSameCourse(it, identity) }
    }

    suspend fun isSameCourse(row: MedicationEntry, identity: OwnCourseIdentity): Boolean =
        row.createdAt == identity.createdAt ||
            (row.startDate == identity.startDate && identity.medicationName != null && getMedicationRecord(row.medicationId)?.name == identity.medicationName)

    @Transaction
    suspend fun restoreSweptOwnRecord(record: SweptOwnRecord): Boolean = when {
        record.mark != null -> restoreSweptMark(record.mark)
        record.quickMark != null -> (getQuickMarkById(record.quickMark.id) == null)
            .also { free -> if (free) insertQuickMark(record.quickMark.copy(syncState = SYNCED)) }
        record.entry != null -> restoreSweptEntry(record.entry)
        record.course != null && record.identity is OwnCourseIdentity -> restoreSweptOwnCourse(record.course, record.identity, record.takenLogs)
        else -> false
    }

    suspend fun restoreSweptOwnCourse(course: MedicationEntry, identity: OwnCourseIdentity, logs: List<MedicationTakenLog>): Boolean {
        val docId = course.remoteId ?: course.id
        val byRemoteId = getMedicationEntryByRemoteIdAndTarget(docId, null)
        val ownUnderId = getMedicationEntry(docId)?.takeIf { it.targetUid == null && it.remoteId == null }
        val same = listOfNotNull(byRemoteId, ownUnderId).firstOrNull { it.id != course.id && isSameCourse(it, identity) }
        val free = byRemoteId == null && getMedicationEntry(course.id) == null && getMedicationRecord(course.medicationId) != null
        when {
            same != null -> logs.forEach { insertMedicationTakenLog(it.copy(medicationEntryId = same.id, syncState = SYNCED)) }
            free -> {
                insertMedicationEntry(course.copy(syncState = SYNCED))
                logs.forEach { insertMedicationTakenLog(it.copy(syncState = SYNCED)) }
            }
        }
        return same != null || free
    }

    @Transaction
    suspend fun syncedAdoptedOwnCourses(): List<OwnCourseIdentity> = getSyncedAdoptedOwnCourses().map { row ->
        OwnCourseIdentity(requireNotNull(row.remoteId), row.createdAt, row.startDate, getMedicationRecord(row.medicationId)?.name)
    }

    @Query("SELECT * FROM medication_entries WHERE target_uid IS NULL AND sync_state = 'SYNCED' AND remote_id IS NOT NULL")
    suspend fun getSyncedAdoptedOwnCourses(): List<MedicationEntry>

    suspend fun restoreSweptMark(mark: SymptomMark): Boolean =
        (getSymptomMarkForDate(mark.date, null) == null && getSymptomMarkById(mark.id) == null)
            .also { free -> if (free) insertSymptomMark(mark.copy(syncState = SYNCED)) }

    suspend fun restoreSweptEntry(rows: DiaryEntryWithRows): Boolean =
        getEntriesForDate(rows.entry.date, null).isEmpty().also { free ->
            if (!free) return@also
            insertEntry(rows.entry.copy(syncState = SYNCED))
            rows.symptoms.forEach { insertDiarySymptom(it) }
            rows.allergens.forEach { insertAllergen(it) }
        }

    @Transaction
    suspend fun adoptOwnSymptomMark(server: SymptomMark): OwnAdoption {
        val local = getSymptomMarkById(server.id)
        val copy = server.copy(targetUid = null, syncState = SYNCED)
        return when {
            local == null -> if (getSymptomMarkForDate(server.date, null) != null) SKIPPED else written { insertSymptomMark(copy) }
            local.targetUid != null || local.createdAt != server.createdAt -> SKIPPED
            !takesServerEdit(local.syncState, local.updatedAt, server.updatedAt) -> HELD
            else -> written { updateSymptomMark(copy.copy(date = local.date)) }
        }
    }

    @Transaction
    suspend fun adoptOwnQuickMark(server: QuickMark): OwnAdoption {
        val local = getQuickMarkById(server.id)
        val copy = server.copy(targetUid = null, syncState = SYNCED)
        return when {
            local == null -> written { insertQuickMark(copy) }
            local.targetUid != null || local.createdAt != server.createdAt || local.date != server.date -> SKIPPED
            !takesServerEdit(local.syncState, local.updatedAt, server.updatedAt) -> HELD
            else -> written { updateQuickMark(copy) }
        }
    }

    @Transaction
    suspend fun adoptOwnDiaryEntry(server: DiaryEntryWithDetails): OwnAdoption {
        val entry = server.entry
        val local = getEntryById(entry.id)
        val refusal = when {
            local == null -> SKIPPED.takeIf { getEntriesForDate(entry.date, null).isNotEmpty() }
            local.targetUid != null || !isSameRecord(local, entry) -> SKIPPED
            !takesServerEdit(local.syncState, local.updatedAt, entry.updatedAt) -> HELD
            else -> null
        }
        val symptomIds = if (refusal == null) localSymptomIds(server) else null
        if (symptomIds == null) return refusal ?: SKIPPED
        val copy = entry.copy(date = local?.date ?: entry.date, targetUid = null, syncState = SYNCED)
        val symptoms = server.symptoms.distinctBy { it.symptomId }.map { it.copy(diaryEntryId = entry.id, symptomId = symptomIds.getValue(it.symptomId)) }
        val allergens = server.allergens.map { it.copy(id = 0, diaryEntryId = entry.id) }
        if (local == null) insertEntryWithRows(copy, symptoms, allergens) else replaceEntryRows(copy, symptoms, allergens)
        return WROTE
    }

    @Transaction
    suspend fun adoptOwnCourse(server: MedicationEntry, record: MedicationRecord?): OwnAdoption {
        val adopted = adoptMedicationEntry(server, record, null)
        return when {
            adopted == null -> SKIPPED
            adopted.inserted -> WROTE
            else -> HELD
        }
    }

    @Transaction
    suspend fun adoptOwnTakenLog(server: MedicationTakenLog, identity: OwnTakenIdentity): OwnAdoption {
        val course = ownCourseOf(identity.course)
        return when {
            course == null -> SKIPPED
            getMedicationTakenLogForDate(course.id, server.date, null) != null -> HELD
            else -> written { insertMedicationTakenLog(server.copy(id = 0, medicationEntryId = course.id, syncState = SYNCED)) }
        }
    }

    @Query("DELETE FROM symptom_marks WHERE id = :id AND target_uid IS NULL AND sync_state = 'SYNCED'")
    suspend fun deleteSymptomMarkRow(id: Long)

    @Query("DELETE FROM quick_marks WHERE id = :id AND target_uid IS NULL AND sync_state = 'SYNCED'")
    suspend fun deleteQuickMarkRow(id: Long)

    @Query("DELETE FROM diary_entries WHERE target_uid IS NULL AND sync_state = 'SYNCED' AND id IN (:ids)")
    suspend fun deleteSyncedOwnDiaryEntries(ids: List<Long>)

    @Query("DELETE FROM medication_taken_log WHERE id = :id")
    suspend fun deleteMedicationTakenLogById(id: Long)

    @Query("DELETE FROM medication_taken_log WHERE medication_entry_id IN (SELECT id FROM medication_entries WHERE target_uid = :targetUid)")
    suspend fun deleteMedicationTakenLogsForTarget(targetUid: String)

    @Query("DELETE FROM medication_entries WHERE target_uid = :targetUid")
    suspend fun deleteMedicationEntriesForTarget(targetUid: String)

    @Transaction
    suspend fun deleteCustomMedicationRecordsForTarget(targetUid: String) {
        retargetSharedCustomMedicationRecords(targetUid)
        deleteUnsharedCustomMedicationRecords(targetUid)
    }

    @Query(
        """
        UPDATE medication_records
        SET target_uid = (SELECT e.target_uid FROM medication_entries e WHERE e.medication_id = medication_records.id AND (e.target_uid IS NULL OR e.target_uid != :targetUid) ORDER BY e.created_at, e.id LIMIT 1),
            sync_state = 'PENDING'
        WHERE is_custom = 1 AND target_uid = :targetUid
          AND id IN (SELECT medication_id FROM medication_entries WHERE target_uid IS NULL OR target_uid != :targetUid)
        """
    )
    suspend fun retargetSharedCustomMedicationRecords(targetUid: String)

    @Query(
        """
        DELETE FROM medication_records
        WHERE is_custom = 1 AND target_uid = :targetUid
          AND id NOT IN (SELECT medication_id FROM medication_entries WHERE target_uid IS NULL OR target_uid != :targetUid)
        """
    )
    suspend fun deleteUnsharedCustomMedicationRecords(targetUid: String)

    @Query("DELETE FROM diary_entries WHERE target_uid = :targetUid")
    suspend fun deleteDiaryEntriesForTarget(targetUid: String)

    @Query("DELETE FROM quick_marks WHERE target_uid = :targetUid")
    suspend fun deleteQuickMarksForTarget(targetUid: String)

    @Query("DELETE FROM symptom_marks WHERE target_uid = :targetUid")
    suspend fun deleteSymptomMarksForTarget(targetUid: String)

    @Transaction
    suspend fun deleteSyncedTargetCourses(targetUid: String, gone: List<OwnCourseIdentity>): List<SweptTargetCourse> = gone.mapNotNull { identity ->
        val row = targetCourseOf(targetUid, identity)
            ?.takeIf { it.syncState == SYNCED && countUnsentTakenLogs(it.id) == 0 } ?: return@mapNotNull null
        val logs = getMedicationTakenLogsOfEntry(row.id)
        deleteMedicationEntryById(row.id)
        PendingRemoteCleanup.STATUS_KINDS.keys.forEach { deletePendingRemoteCleanups(it, identity.docId, targetUid) }
        SweptTargetCourse(identity, row, logs)
    }

    suspend fun targetCourseOf(targetUid: String, identity: OwnCourseIdentity): MedicationEntry? {
        val row = getMedicationEntryByRemoteIdAndTarget(identity.docId, targetUid) ?: return null
        val name = getMedicationRecord(row.medicationId)?.name
        val same = row.createdAt == identity.createdAt ||
            (row.startDate == identity.startDate && identity.medicationName != null && name == identity.medicationName)
        return row.takeIf { same }
    }

    @Query("SELECT COUNT(*) FROM medication_taken_log WHERE medication_entry_id = :entryId AND sync_state != 'SYNCED'")
    suspend fun countUnsentTakenLogs(entryId: Long): Int

    @Query("SELECT * FROM medication_taken_log WHERE medication_entry_id = :entryId ORDER BY id")
    suspend fun getMedicationTakenLogsOfEntry(entryId: Long): List<MedicationTakenLog>

    @Transaction
    suspend fun restoreSweptTargetCourse(swept: SweptTargetCourse): Boolean {
        val course = swept.course
        val free = getMedicationEntry(course.id) == null && getMedicationRecord(course.medicationId) != null &&
            course.targetUid?.let { getMedicationEntryByRemoteIdAndTarget(swept.identity.docId, it) } == null
        if (!free) return false
        insertMedicationEntry(course.copy(syncState = SYNCED))
        swept.takenLogs.forEach { insertMedicationTakenLog(it.copy(syncState = SYNCED)) }
        return true
    }
}

private fun SymptomMark.isSyncedOwn() = targetUid == null && syncState == SYNCED

private fun QuickMark.isSyncedOwn() = targetUid == null && syncState == SYNCED

private fun QuickMark.sameAs(identity: OwnQuickMarkIdentity) =
    date == identity.date && icon == identity.icon && timeSlot == identity.timeSlot && hour == identity.hour

private fun takesServerEdit(state: SyncState, localStamp: Long, serverStamp: Long): Boolean =
    state == SYNCED && serverStamp > localStamp

private inline fun written(write: () -> Unit): OwnAdoption {
    write()
    return WROTE
}

private const val REQUEUE_CHUNK = 400

data class TakenLogFact(val logId: Long, val canonicalId: Long, val date: String, val syncState: String)
