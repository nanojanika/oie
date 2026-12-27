package ee.nano.data.local

import ee.nano.domain.model.SavedMedicationEntry
import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Update
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.AdoptedMedicationEntry
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.SyncState.PENDING
import ee.nano.domain.model.SyncState.SYNCED
import ee.nano.domain.model.newRecordId
import ee.nano.domain.model.standInForRemoteCourse
import kotlinx.coroutines.flow.Flow

@Dao
interface MedicationDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMedication(medication: MedicationRecord): Long

    @Transaction
    suspend fun insertMedicationWithFreshId(medication: MedicationRecord): MedicationRecord {
        var candidate = medication
        repeat(FRESH_ID_ATTEMPTS) {
            val rowId = insertMedication(candidate)
            if (rowId != -1L) return candidate.copy(id = rowId)
            check(getMedicationRecord(candidate.id) != null) { "medication record ${candidate.id} was not inserted" }
            candidate = candidate.copy(id = newRecordId())
        }
        error("no free medication record id after $FRESH_ID_ATTEMPTS attempts")
    }

    @Transaction
    suspend fun adoptMedicationRecord(record: MedicationRecord, targetUid: String?): Long =
        resolveMedicationRecordId(record, targetUid)
            ?: insertMedicationWithFreshId(record.copy(targetUid = if (record.isCustom) targetUid else null)).id

    @Transaction
    suspend fun resolveMedicationRecordId(record: MedicationRecord, targetUid: String?): Long? {
        val recordTarget = if (record.isCustom) targetUid else null
        getMedicationRecord(record.id)
            ?.takeIf { !it.isCustom || it.targetUid == recordTarget }
            ?.let { return it.id }
        return record.name.takeIf { it.isNotBlank() }?.let { getMedicationByName(it, recordTarget)?.id }
    }

    @Update
    suspend fun updateMedication(medication: MedicationRecord)

    @Delete
    suspend fun deleteMedication(medication: MedicationRecord)

    @Query("SELECT * FROM medication_records WHERE is_custom = 0 OR target_uid IS :targetUid ORDER BY is_custom ASC, name ASC")
    fun getAllMedications(targetUid: String?): Flow<List<MedicationRecord>>

    @Query("SELECT * FROM medication_records WHERE is_custom = 0 OR target_uid IS :targetUid ORDER BY is_custom ASC, name ASC")
    suspend fun getAllMedicationsOnce(targetUid: String?): List<MedicationRecord>

    @Query("SELECT * FROM medication_records")
    suspend fun getAllMedicationsUnfilteredOnce(): List<MedicationRecord>

    @Query("SELECT * FROM medication_records WHERE name = :name AND target_uid IS :targetUid LIMIT 1")
    suspend fun getMedicationByName(name: String, targetUid: String?): MedicationRecord?

    @Query("SELECT * FROM medication_records WHERE id = :id")
    suspend fun getMedicationRecord(id: Long): MedicationRecord?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMedicationEntry(entry: MedicationEntry): Long

    @Transaction
    suspend fun insertMedicationEntryWithFreshId(entry: MedicationEntry): MedicationEntry {
        var candidate = entry
        repeat(FRESH_ID_ATTEMPTS) {
            val rowId = insertMedicationEntry(candidate)
            if (rowId != -1L) return candidate.copy(id = rowId)
            check(getMedicationEntry(candidate.id) != null) { "medication entry ${candidate.id} was not inserted" }
            candidate = candidate.copy(id = newRecordId())
        }
        error("no free medication entry id after $FRESH_ID_ATTEMPTS attempts")
    }

    @Transaction
    suspend fun insertCourseWithTakenLogs(entry: MedicationEntry, takenLogs: List<MedicationTakenLog>): MedicationEntry {
        val stored = insertMedicationEntryWithFreshId(entry)
        takenLogs.forEach { insertMedicationTakenLog(it.copy(medicationEntryId = stored.id)) }
        return stored
    }

    @Transaction
    suspend fun saveMedicationEntryByMatch(entry: MedicationEntry): SavedMedicationEntry {
        val existing = getMedicationEntryByMatch(entry.medicationId, entry.startDate, entry.targetUid)
        if (existing != null) {
            val updated = entry.copy(id = existing.id, remoteId = existing.remoteId, authorUid = existing.authorUid)
            updateMedicationEntry(updated)
            return SavedMedicationEntry(updated, existing)
        }
        val fresh = if (entry.id == 0L) entry.copy(id = newRecordId()) else entry
        return SavedMedicationEntry(insertMedicationEntryWithFreshId(fresh), replaced = null)
    }

    @Transaction
    suspend fun adoptMedicationEntry(
        remote: MedicationEntry,
        record: MedicationRecord?,
        targetUid: String?
    ): AdoptedMedicationEntry? {
        val medicationId = record?.let { adoptMedicationRecord(it, targetUid) }
            ?: getMedicationRecord(remote.medicationId)?.id
            ?: return null
        val remoteId = remote.remoteId ?: remote.id
        val byRemoteId = getCourseByRemoteIdentity(remote, remoteId, medicationId, targetUid)
        val existing = byRemoteId
            ?: getMedicationEntriesByMatch(medicationId, remote.startDate, targetUid).standInForRemoteCourse(remoteId, remote.createdAt)
        val toSave = remote.copy(
            id = existing?.id ?: 0L,
            medicationId = medicationId,
            remoteId = adoptedRemoteId(remoteId, existing, byRemoteId),
            targetUid = targetUid
        )
        return when {
            existing == null -> AdoptedMedicationEntry(insertMedicationEntryWithFreshId(toSave), inserted = true)
            existing.syncState == PENDING && existing.updatedAt > remote.updatedAt -> AdoptedMedicationEntry(existing, inserted = false)
            adoptionChanges(existing, toSave) -> {
                updateMedicationEntry(toSave)
                AdoptedMedicationEntry(toSave, inserted = false)
            }
            else -> AdoptedMedicationEntry(existing, inserted = false)
        }
    }

    suspend fun getCourseByRemoteIdentity(remote: MedicationEntry, remoteId: Long, medicationId: Long, targetUid: String?): MedicationEntry? =
        getMedicationEntryByRemoteIdAndTarget(remoteId, targetUid)
            ?: getMedicationEntryByFlexibleId(remoteId, targetUid)?.takeIf { row ->
                row.createdAt == remote.createdAt || (row.medicationId == medicationId && row.startDate == remote.startDate)
            }

    @Update
    suspend fun updateMedicationEntry(entry: MedicationEntry)

    @Delete
    suspend fun deleteMedicationEntry(entry: MedicationEntry)

    @Query("SELECT * FROM medication_entries WHERE id = :id")
    suspend fun getMedicationEntry(id: Long): MedicationEntry?

    @Query("""
        SELECT me.* FROM medication_entries me
        WHERE me.start_date <= :endDate
        AND (me.end_date IS NULL OR me.end_date >= :startDate)
        AND (me.target_uid IS :targetUid)
        ORDER BY me.start_date ASC
    """)
    suspend fun getMedicationEntriesInRange(startDate: String, endDate: String, targetUid: String?): List<MedicationEntry>

    @Query("""
        SELECT me.* FROM medication_entries me
        WHERE me.start_date <= :date
        AND (me.end_date IS NULL OR me.end_date >= :date)
        AND (me.target_uid IS :targetUid)
    """)
    suspend fun getMedicationEntriesForDate(date: String, targetUid: String?): List<MedicationEntry>

    @Query("SELECT * FROM medication_entries WHERE status != 'COMPLETED' AND (end_date IS NULL OR end_date >= :today) ORDER BY start_date ASC")
    suspend fun getActiveMedicationEntries(today: String): List<MedicationEntry>

    @Query("SELECT * FROM medication_entries WHERE status != 'COMPLETED' ORDER BY start_date ASC")
    suspend fun getUncompletedMedicationEntries(): List<MedicationEntry>

    @Query("DELETE FROM medication_entries WHERE id = :id")
    suspend fun deleteMedicationEntryById(id: Long)

    @Query("SELECT * FROM medication_entries WHERE target_uid IS NULL ORDER BY start_date ASC")
    suspend fun getAllMedicationEntriesOwn(): List<MedicationEntry>

    @Query("SELECT * FROM medication_entries WHERE target_uid = :targetUid ORDER BY start_date ASC")
    suspend fun getAllMedicationEntriesTarget(targetUid: String): List<MedicationEntry>

    @Query("SELECT * FROM medication_entries WHERE target_uid IS :targetUid ORDER BY start_date ASC, id ASC")
    fun observeMedicationEntries(targetUid: String?): Flow<List<MedicationEntry>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMedicationTakenLog(log: MedicationTakenLog): Long

    @Delete
    suspend fun deleteMedicationTakenLog(log: MedicationTakenLog)

    @Query("SELECT l.* FROM medication_taken_log l INNER JOIN medication_entries e ON e.id = l.medication_entry_id WHERE l.medication_entry_id = :entryId AND l.date = :date AND (e.target_uid IS :targetUid) LIMIT 1")
    suspend fun getMedicationTakenLogForDate(entryId: Long, date: String, targetUid: String?): MedicationTakenLog?

    @Query("SELECT l.* FROM medication_taken_log l INNER JOIN medication_entries e ON e.id = l.medication_entry_id WHERE l.date = :date AND (e.target_uid IS :targetUid)")
    suspend fun getMedicationTakenLogsForDate(date: String, targetUid: String?): List<MedicationTakenLog>

    @Query("SELECT l.* FROM medication_taken_log l INNER JOIN medication_entries e ON e.id = l.medication_entry_id WHERE (l.date BETWEEN :startDate AND :endDate) AND (e.target_uid IS :targetUid)")
    suspend fun getMedicationTakenLogsInRange(startDate: String, endDate: String, targetUid: String?): List<MedicationTakenLog>

    @Query("SELECT l.* FROM medication_taken_log l INNER JOIN medication_entries e ON e.id = l.medication_entry_id WHERE l.medication_entry_id = :entryId AND (l.date BETWEEN :startDate AND :endDate) AND (e.target_uid IS :targetUid) ORDER BY l.date ASC")
    suspend fun getMedicationTakenLogsForEntryInRange(entryId: Long, startDate: String, endDate: String, targetUid: String?): List<MedicationTakenLog>

    @Query(
        "DELETE FROM medication_taken_log WHERE medication_entry_id = :entryId AND (date BETWEEN :startDate AND :endDate) " +
            "AND medication_entry_id IN (SELECT id FROM medication_entries WHERE target_uid IS :targetUid)"
    )
    suspend fun deleteTakenLogRowsForEntryInRange(entryId: Long, startDate: String, endDate: String, targetUid: String?): Int

    @Transaction
    suspend fun deleteMedicationTakenLogsForEntryInRange(entryId: Long, startDate: String, endDate: String, targetUid: String?): List<MedicationTakenLog> =
        getMedicationTakenLogsForEntryInRange(entryId, startDate, endDate, targetUid)
            .also { deleteTakenLogRowsForEntryInRange(entryId, startDate, endDate, targetUid) }

    @Query("SELECT * FROM medication_entries WHERE remote_id = :remoteId LIMIT 1")
    suspend fun getMedicationEntryByRemoteId(remoteId: Long): MedicationEntry?

    @Query("SELECT * FROM medication_entries WHERE remote_id = :remoteId AND target_uid IS :targetUid LIMIT 1")
    suspend fun getMedicationEntryByRemoteIdAndTarget(remoteId: Long, targetUid: String?): MedicationEntry?

    @Query("SELECT * FROM medication_entries WHERE (id = :id OR remote_id = :id) AND target_uid IS :targetUid LIMIT 1")
    suspend fun getMedicationEntryByFlexibleId(id: Long, targetUid: String?): MedicationEntry?

    @Query("SELECT * FROM medication_entries WHERE medication_id = :medicationId AND start_date = :startDate AND target_uid IS :targetUid LIMIT 1")
    suspend fun getMedicationEntryByMatch(medicationId: Long, startDate: String, targetUid: String?): MedicationEntry?

    @Query("SELECT * FROM medication_entries WHERE medication_id = :medicationId AND start_date = :startDate AND target_uid IS :targetUid")
    suspend fun getMedicationEntriesByMatch(medicationId: Long, startDate: String, targetUid: String?): List<MedicationEntry>

    @Query("""
        SELECT * FROM medication_entries
        WHERE status != 'COMPLETED' AND (end_date IS NULL OR end_date >= :today) AND target_uid IS NULL
        ORDER BY start_date ASC
    """)
    suspend fun getActiveMedicationEntriesOwn(today: String): List<MedicationEntry>

    @Query("""
        SELECT * FROM medication_entries
        WHERE status != 'COMPLETED' AND (end_date IS NULL OR end_date >= :today) AND target_uid = :targetUid
        ORDER BY start_date ASC
    """)
    suspend fun getActiveMedicationEntriesTarget(targetUid: String, today: String): List<MedicationEntry>

    @Query("""
        SELECT me.* FROM medication_entries me
        WHERE me.start_date <= :endDate
        AND (me.end_date IS NULL OR me.end_date >= :startDate)
        AND (me.target_uid IS NULL)
    """)
    suspend fun getMedicationEntriesForMonthOwn(startDate: String, endDate: String): List<MedicationEntry>

    @Query("""
        SELECT me.* FROM medication_entries me
        WHERE me.start_date <= :endDate
        AND (me.end_date IS NULL OR me.end_date >= :startDate)
        AND me.target_uid = :targetUid
    """)
    suspend fun getMedicationEntriesForMonthTarget(startDate: String, endDate: String, targetUid: String): List<MedicationEntry>

    @Query("UPDATE medication_entries SET status = :status WHERE id = :id")
    suspend fun updateMedicationStatus(id: Long, status: MedicationStatus)

    @Query("DELETE FROM medication_entries")
    suspend fun deleteAllMedicationEntries()

    @Query("DELETE FROM medication_taken_log")
    suspend fun deleteAllMedicationTakenLogs()

    @Query("DELETE FROM medication_records WHERE is_custom = 1")
    suspend fun deleteCustomMedicationRecords()

    @Query("SELECT * FROM medication_records WHERE sync_state = 'PENDING' ORDER BY updated_at ASC, id ASC")
    suspend fun getPendingMedicationRecords(): List<MedicationRecord>

    @Query("SELECT * FROM medication_entries WHERE sync_state = 'PENDING' ORDER BY updated_at ASC, id ASC")
    suspend fun getPendingMedicationEntries(): List<MedicationEntry>

    @Query("SELECT * FROM medication_taken_log WHERE id = :id")
    suspend fun getMedicationTakenLogById(id: Long): MedicationTakenLog?

    @Query("SELECT * FROM medication_taken_log WHERE sync_state = 'PENDING' ORDER BY updated_at ASC, id ASC")
    suspend fun getPendingMedicationTakenLogs(): List<MedicationTakenLog>

    @Query(
        "SELECT * FROM medication_entries WHERE id IN " +
            "(SELECT medication_entry_id FROM medication_taken_log WHERE sync_state = 'PENDING')"
    )
    suspend fun getCoursesWithPendingTakenLogs(): List<MedicationEntry>

    @Query("UPDATE medication_records SET sync_state = 'SYNCED' WHERE id = :id AND updated_at = :updatedAt AND sync_state = 'PENDING'")
    suspend fun markMedicationRecordSynced(id: Long, updatedAt: Long): Int

    @Query("UPDATE medication_entries SET sync_state = 'SYNCED' WHERE id = :id AND updated_at = :updatedAt AND sync_state = 'PENDING'")
    suspend fun markMedicationEntrySynced(id: Long, updatedAt: Long): Int

    @Query("UPDATE medication_entries SET sync_state = 'SYNCED', updated_at = :sentStamp WHERE id = :id AND updated_at = :updatedAt AND sync_state = 'PENDING'")
    suspend fun confirmMedicationEntrySent(id: Long, updatedAt: Long, sentStamp: Long): Int

    @Query("UPDATE medication_taken_log SET sync_state = 'SYNCED' WHERE id = :id AND updated_at = :updatedAt AND sync_state = 'PENDING'")
    suspend fun markMedicationTakenLogSynced(id: Long, updatedAt: Long): Int

    @Transaction
    suspend fun adoptServerMedicationRecord(id: Long, restoredStamp: Long, server: MedicationRecord): Boolean {
        val local = getMedicationRecord(id)?.takeIf { it.syncState == PENDING && it.updatedAt == restoredStamp } ?: return false
        updateMedication(
            server.copy(id = local.id, isCustom = local.isCustom, targetUid = local.targetUid, createdAt = local.createdAt, syncState = SYNCED)
        )
        return true
    }

    @Transaction
    suspend fun adoptServerMedicationEntry(id: Long, restoredStamp: Long, server: MedicationEntry): Boolean {
        val local = getMedicationEntry(id)?.takeIf { it.syncState == PENDING && it.updatedAt == restoredStamp } ?: return false
        updateMedicationEntry(
            server.copy(
                id = local.id,
                medicationId = local.medicationId,
                remoteId = local.remoteId,
                targetUid = local.targetUid,
                createdAt = local.createdAt,
                syncState = SYNCED
            )
        )
        return true
    }

    @Query(
        "UPDATE medication_taken_log SET taken_at = :takenAt, taken_by_uid = :takenByUid, updated_at = :updatedAt, sync_state = 'SYNCED' " +
            "WHERE id = :id AND updated_at = :restoredStamp AND sync_state = 'PENDING'"
    )
    suspend fun adoptServerMedicationTakenLog(id: Long, restoredStamp: Long, takenAt: Long, takenByUid: String?, updatedAt: Long): Int
}

private const val FRESH_ID_ATTEMPTS = 5

internal fun adoptedRemoteId(remoteId: Long, existing: MedicationEntry?, byRemoteId: MedicationEntry?): Long? = when {
    byRemoteId != null && byRemoteId.id == remoteId && byRemoteId.remoteId == null -> null
    existing != null && byRemoteId == null -> existing.remoteId
    else -> remoteId
}

private fun adoptionChanges(existing: MedicationEntry, synced: MedicationEntry): Boolean =
    existing.copy(syncState = synced.syncState, updatedAt = synced.updatedAt) != synced ||
        existing.syncState == SYNCED && existing.updatedAt != synced.updatedAt
