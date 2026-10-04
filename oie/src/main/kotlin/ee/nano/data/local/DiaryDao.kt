package ee.nano.data.local

import ee.nano.domain.model.*
import androidx.room.*

@Dao
interface DiaryDao : SymptomDao, MedicationDao {

    @Insert
    suspend fun insertEntry(entry: DiaryEntry): Long

    @Update
    suspend fun updateEntry(entry: DiaryEntry)

    @Delete
    suspend fun deleteEntry(entry: DiaryEntry)

    @Query("SELECT * FROM diary_entries WHERE date = :date AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) ORDER BY created_at DESC")
    suspend fun getEntriesForDate(date: String, targetUid: String?): List<DiaryEntry>

    @Query("SELECT * FROM diary_entries WHERE id = :id")
    suspend fun getEntryById(id: Long): DiaryEntry?

    @Query("SELECT DISTINCT date FROM diary_entries WHERE date LIKE :yearMonth || '%' AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL))")
    suspend fun getDatesWithEntries(yearMonth: String, targetUid: String?): List<String>

    @Query("SELECT * FROM diary_entries WHERE date BETWEEN :startDate AND :endDate AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) ORDER BY date ASC")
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

    @Query("SELECT COUNT(*) FROM diary_entries WHERE (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL))")
    suspend fun getEntryCount(targetUid: String?): Int

    @Query("SELECT COUNT(*) FROM symptom_marks WHERE (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL))")
    suspend fun getSymptomMarkCount(targetUid: String?): Int

    @Query("SELECT COUNT(*) FROM quick_marks WHERE (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL))")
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
    @Query("""
        SELECT ae.* FROM allergen_entries ae
        INNER JOIN diary_entries de ON ae.diary_entry_id = de.id
        WHERE de.date BETWEEN :start AND :end
          AND (de.target_uid = :targetUid OR (:targetUid IS NULL AND de.target_uid IS NULL))
    """)
    suspend fun getAllergensInRange(start: String, end: String, targetUid: String?): List<AllergenEntry>

    @Insert
    suspend fun insertQuickMark(mark: QuickMark): Long

    @Delete
    suspend fun deleteQuickMark(mark: QuickMark)

    @Update
    suspend fun updateQuickMark(mark: QuickMark): Int

    @Query("SELECT * FROM quick_marks WHERE date = :date AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) ORDER BY created_at ASC")
    suspend fun getQuickMarksForDate(date: String, targetUid: String?): List<QuickMark>

    @Query("SELECT * FROM quick_marks WHERE date LIKE :yearMonth || '%' AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) ORDER BY date ASC, created_at ASC")
    suspend fun getQuickMarksForMonth(yearMonth: String, targetUid: String?): List<QuickMark>

    @Query("SELECT * FROM quick_marks WHERE date BETWEEN :startDate AND :endDate AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) ORDER BY date ASC, created_at ASC")
    suspend fun getQuickMarksInRange(startDate: String, endDate: String, targetUid: String?): List<QuickMark>

    @Insert
    suspend fun insertSymptomMark(mark: SymptomMark): Long

    @Delete
    suspend fun deleteSymptomMark(mark: SymptomMark)

    @Update
    suspend fun updateSymptomMark(mark: SymptomMark)

    @Query("SELECT * FROM symptom_marks WHERE date = :date AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) LIMIT 1")
    suspend fun getSymptomMarkForDate(date: String, targetUid: String?): SymptomMark?

    @Query("SELECT * FROM symptom_marks WHERE id = :id")
    suspend fun getSymptomMarkById(id: Long): SymptomMark?

    @Query("SELECT * FROM symptom_marks WHERE target_uid IS NULL ORDER BY date ASC")
    suspend fun getAllSelfSymptomMarks(): List<SymptomMark>

    @Query("SELECT date FROM symptom_marks WHERE date LIKE :yearMonth || '%' AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL))")
    suspend fun getMarkedDatesForMonth(yearMonth: String, targetUid: String?): List<String>

    @Query("SELECT * FROM symptom_marks WHERE date BETWEEN :startDate AND :endDate AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) ORDER BY date ASC")
    suspend fun getSymptomMarksInRange(startDate: String, endDate: String, targetUid: String?): List<SymptomMark>

    @Query("SELECT date FROM symptom_marks WHERE date BETWEEN :startDate AND :endDate AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL))")
    suspend fun getMarkedDatesInRange(startDate: String, endDate: String, targetUid: String?): List<String>

    @Insert
    suspend fun insertPendingRemoteCleanup(cleanup: PendingRemoteCleanup): Long

    @Query("SELECT * FROM pending_remote_cleanups ORDER BY id ASC")
    suspend fun getPendingRemoteCleanups(): List<PendingRemoteCleanup>

    @Query("DELETE FROM pending_remote_cleanups WHERE id = :id")
    suspend fun deletePendingRemoteCleanup(id: Long)

    @Query("DELETE FROM pending_remote_cleanups")
    suspend fun deleteAllPendingRemoteCleanups()

    @Query("DELETE FROM pending_remote_cleanups WHERE target_uid = :targetUid")
    suspend fun deletePendingRemoteCleanupsForTarget(targetUid: String)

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
        deleteMedicationTakenLogsForTarget(targetUid)
        deleteMedicationEntriesForTarget(targetUid)
        deletePendingRemoteCleanupsForTarget(targetUid)
    }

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
        SET target_uid = (SELECT e.target_uid FROM medication_entries e WHERE e.medication_id = medication_records.id AND (e.target_uid IS NULL OR e.target_uid != :targetUid) ORDER BY e.id LIMIT 1)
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
}
