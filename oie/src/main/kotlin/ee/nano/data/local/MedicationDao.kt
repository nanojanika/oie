package ee.nano.data.local

import androidx.room.*
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import kotlinx.coroutines.flow.Flow

@Dao
interface MedicationDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMedication(medication: MedicationRecord): Long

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

    @Query("SELECT * FROM medication_records WHERE name = :name AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) LIMIT 1")
    suspend fun getMedicationByName(name: String, targetUid: String?): MedicationRecord?

    @Query("SELECT * FROM medication_records WHERE id = :id")
    suspend fun getMedicationRecord(id: Long): MedicationRecord?

    @Insert
    suspend fun insertMedicationEntry(entry: MedicationEntry): Long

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

    @Query("SELECT * FROM medication_entries WHERE status != 'COMPLETED' ORDER BY start_date ASC")
    suspend fun getActiveMedicationEntries(): List<MedicationEntry>

    @Query("DELETE FROM medication_entries WHERE id = :id")
    suspend fun deleteMedicationEntryById(id: Long)

    @Query("SELECT * FROM medication_entries WHERE target_uid IS NULL ORDER BY start_date ASC")
    suspend fun getAllMedicationEntriesOwn(): List<MedicationEntry>

    @Query("SELECT * FROM medication_entries WHERE target_uid = :targetUid ORDER BY start_date ASC")
    suspend fun getAllMedicationEntriesTarget(targetUid: String): List<MedicationEntry>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMedicationTakenLog(log: MedicationTakenLog): Long

    @Delete
    suspend fun deleteMedicationTakenLog(log: MedicationTakenLog)

    @Query("SELECT * FROM medication_taken_log WHERE medication_entry_id = :entryId ORDER BY date ASC")
    suspend fun getMedicationTakenLogsForEntry(entryId: Long): List<MedicationTakenLog>

    @Query("SELECT l.* FROM medication_taken_log l INNER JOIN medication_entries e ON e.id = l.medication_entry_id WHERE l.medication_entry_id = :entryId AND l.date = :date AND (e.target_uid IS :targetUid) LIMIT 1")
    suspend fun getMedicationTakenLogForDate(entryId: Long, date: String, targetUid: String?): MedicationTakenLog?

    @Query("SELECT l.* FROM medication_taken_log l INNER JOIN medication_entries e ON e.id = l.medication_entry_id WHERE l.date = :date AND (e.target_uid IS :targetUid)")
    suspend fun getMedicationTakenLogsForDate(date: String, targetUid: String?): List<MedicationTakenLog>

    @Query("SELECT l.* FROM medication_taken_log l INNER JOIN medication_entries e ON e.id = l.medication_entry_id WHERE (l.date BETWEEN :startDate AND :endDate) AND (e.target_uid IS :targetUid)")
    suspend fun getMedicationTakenLogsInRange(startDate: String, endDate: String, targetUid: String?): List<MedicationTakenLog>

    @Query("SELECT l.* FROM medication_taken_log l INNER JOIN medication_entries e ON e.id = l.medication_entry_id WHERE l.medication_entry_id = :entryId AND (l.date BETWEEN :startDate AND :endDate) AND (e.target_uid IS :targetUid) ORDER BY l.date ASC")
    suspend fun getMedicationTakenLogsForEntryInRange(entryId: Long, startDate: String, endDate: String, targetUid: String?): List<MedicationTakenLog>

    @Query("SELECT * FROM medication_entries WHERE remote_id = :remoteId LIMIT 1")
    suspend fun getMedicationEntryByRemoteId(remoteId: Long): MedicationEntry?

    @Query("SELECT * FROM medication_entries WHERE remote_id = :remoteId AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) LIMIT 1")
    suspend fun getMedicationEntryByRemoteIdAndTarget(remoteId: Long, targetUid: String?): MedicationEntry?

    @Query("SELECT * FROM medication_entries WHERE (id = :id OR remote_id = :id) AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) LIMIT 1")
    suspend fun getMedicationEntryByFlexibleId(id: Long, targetUid: String?): MedicationEntry?

    @Query("SELECT * FROM medication_entries WHERE medication_id = :medicationId AND start_date = :startDate AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) LIMIT 1")
    suspend fun getMedicationEntryByMatch(medicationId: Long, startDate: String, targetUid: String?): MedicationEntry?

    @Query("SELECT * FROM medication_entries WHERE status != 'COMPLETED' AND target_uid IS NULL ORDER BY start_date ASC")
    suspend fun getActiveMedicationEntriesOwn(): List<MedicationEntry>

    @Query("SELECT * FROM medication_entries WHERE status != 'COMPLETED' AND target_uid = :targetUid ORDER BY start_date ASC")
    suspend fun getActiveMedicationEntriesTarget(targetUid: String): List<MedicationEntry>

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

    @Query("SELECT id FROM medication_entries WHERE status != 'COMPLETED' AND end_date IS NOT NULL AND end_date < :today")
    suspend fun getEntriesToComplete(today: String): List<Long>

    @Query("UPDATE medication_entries SET status = 'COMPLETED' WHERE id IN (:ids)")
    suspend fun markEntriesCompleted(ids: List<Long>)

    @Query("UPDATE medication_entries SET status = 'ACTIVE' WHERE status = 'PLANNED' AND start_date <= :today AND (end_date IS NULL OR end_date >= :today)")
    suspend fun activatePlannedEntries(today: String)

    @Transaction
    suspend fun syncMedicationStatuses(today: String): List<Long> {
        val toComplete = getEntriesToComplete(today)
        if (toComplete.isNotEmpty()) {
            markEntriesCompleted(toComplete)
        }
        activatePlannedEntries(today)
        return toComplete
    }

    @Query("DELETE FROM medication_entries")
    suspend fun deleteAllMedicationEntries()

    @Query("DELETE FROM medication_taken_log")
    suspend fun deleteAllMedicationTakenLogs()

    @Query("DELETE FROM medication_records WHERE is_custom = 1")
    suspend fun deleteCustomMedicationRecords()
}
