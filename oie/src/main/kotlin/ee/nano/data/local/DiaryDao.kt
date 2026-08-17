package ee.nano.data.local

import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.enum.MedicationStatus

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DiaryDao {

    @Insert
    suspend fun insertEntry(entry: DiaryEntry): Long

    @Update
    suspend fun updateEntry(entry: DiaryEntry)

    @Delete
    suspend fun deleteEntry(entry: DiaryEntry)

    @Query("SELECT * FROM diary_entries WHERE date = :date AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) ORDER BY created_at DESC")
    suspend fun getEntriesForDate(date: String, targetUid: String?): List<DiaryEntry>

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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSymptom(symptom: SymptomRecord): Long

    @Update
    suspend fun updateSymptom(record: SymptomRecord)

    @Delete
    suspend fun deleteSymptom(record: SymptomRecord)

    @Transaction
    suspend fun deleteSymptomWithJunctions(record: SymptomRecord) {
        deleteDiarySymptomsBySymptomId(record.id)
        deleteSymptom(record)
    }

    @Query("DELETE FROM diary_symptoms WHERE symptom_id = :symptomId")
    suspend fun deleteDiarySymptomsBySymptomId(symptomId: Long)

    @Query("SELECT * FROM symptom_records ORDER BY is_custom ASC, name_et ASC")
    fun getAllSymptoms(): Flow<List<SymptomRecord>>

    @Query("SELECT * FROM symptom_records ORDER BY is_custom ASC, name_et ASC")
    suspend fun getAllSymptomsOnce(): List<SymptomRecord>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDiarySymptom(ds: DiarySymptom)

    @Query("SELECT * FROM diary_symptoms WHERE diary_entry_id = :entryId")
    suspend fun getDiarySymptomsForEntry(entryId: Long): List<DiarySymptom>

    @Query("DELETE FROM diary_symptoms WHERE diary_entry_id = :entryId AND symptom_id = :symptomId")
    suspend fun deleteDiarySymptom(entryId: Long, symptomId: Long)

    @Query("DELETE FROM diary_symptoms WHERE diary_entry_id = :entryId")
    suspend fun deleteDiarySymptomsByEntry(entryId: Long)

    @Transaction
    @Query("""
        SELECT ds.* FROM diary_symptoms ds
        INNER JOIN diary_entries de ON ds.diary_entry_id = de.id
        WHERE de.date BETWEEN :start AND :end
        AND (de.target_uid = :targetUid OR (:targetUid IS NULL AND de.target_uid IS NULL))
    """)
    suspend fun getDiarySymptomsInRange(start: String, end: String, targetUid: String?): List<DiarySymptom>

    @Query("""
        SELECT DISTINCT de.date FROM diary_entries de
        INNER JOIN diary_symptoms ds ON ds.diary_entry_id = de.id
        WHERE ds.symptom_id IN (:symptomIds)
        AND de.date BETWEEN :startDate AND :endDate
        AND (de.target_uid = :targetUid OR (:targetUid IS NULL AND de.target_uid IS NULL))
    """)
    suspend fun getDatesWithSymptomsInRange(symptomIds: List<Long>, startDate: String, endDate: String, targetUid: String?): List<String>

    @Query("""
        SELECT DISTINCT de.* FROM diary_entries de
        INNER JOIN diary_symptoms ds ON ds.diary_entry_id = de.id
        WHERE ds.symptom_id IN (:symptomIds)
        AND de.date BETWEEN :startDate AND :endDate
        AND (de.target_uid = :targetUid OR (:targetUid IS NULL AND de.target_uid IS NULL))
        ORDER BY de.date ASC
    """)
    suspend fun getEntriesWithSymptomsInRange(symptomIds: List<Long>, startDate: String, endDate: String, targetUid: String?): List<DiaryEntry>

    @Insert
    suspend fun insertAllergen(allergen: AllergenEntry): Long

    @Delete
    suspend fun deleteAllergen(allergen: AllergenEntry)

    @Query("SELECT * FROM allergen_entries WHERE diary_entry_id = :entryId")
    suspend fun getAllergensForEntryOnce(entryId: Long): List<AllergenEntry>

    @Query("DELETE FROM allergen_entries WHERE diary_entry_id = :entryId")
    suspend fun deleteAllergensByEntry(entryId: Long)

    @Transaction
    @Query("""
        SELECT ae.* FROM allergen_entries ae
        INNER JOIN diary_entries de ON ae.diary_entry_id = de.id
        WHERE de.date BETWEEN :start AND :end
    """)
    suspend fun getAllergensInRange(start: String, end: String): List<AllergenEntry>

    @Insert
    suspend fun insertQuickMark(mark: QuickMark): Long

    @Delete
    suspend fun deleteQuickMark(mark: QuickMark)

    @Query("SELECT * FROM quick_marks WHERE date = :date AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) ORDER BY created_at ASC")
    suspend fun getQuickMarksForDate(date: String, targetUid: String?): List<QuickMark>

    @Query("SELECT * FROM quick_marks WHERE date LIKE :yearMonth || '%' AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) ORDER BY date ASC, created_at ASC")
    suspend fun getQuickMarksForMonth(yearMonth: String, targetUid: String?): List<QuickMark>

    @Query("SELECT * FROM quick_marks WHERE date BETWEEN :startDate AND :endDate AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) ORDER BY date ASC, created_at ASC")
    suspend fun getQuickMarksInRange(startDate: String, endDate: String, targetUid: String?): List<QuickMark>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCustomIcon(icon: CustomIcon): Long

    @Query("SELECT * FROM custom_icons ORDER BY id ASC")
    fun getAllCustomIcons(): Flow<List<CustomIcon>>

    @Query("SELECT * FROM custom_icons ORDER BY id ASC")
    suspend fun getAllCustomIconsOnce(): List<CustomIcon>

    @Insert
    suspend fun insertSymptomMark(mark: SymptomMark): Long

    @Delete
    suspend fun deleteSymptomMark(mark: SymptomMark)

    @Update
    suspend fun updateSymptomMark(mark: SymptomMark)

    @Query("SELECT * FROM symptom_marks WHERE date = :date AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) LIMIT 1")
    suspend fun getSymptomMarkForDate(date: String, targetUid: String?): SymptomMark?

    @Query("SELECT date FROM symptom_marks WHERE date LIKE :yearMonth || '%' AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL))")
    suspend fun getMarkedDatesForMonth(yearMonth: String, targetUid: String?): List<String>

    @Query("SELECT * FROM symptom_marks WHERE date BETWEEN :startDate AND :endDate AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) ORDER BY date ASC")
    suspend fun getSymptomMarksInRange(startDate: String, endDate: String, targetUid: String?): List<SymptomMark>

    @Query("SELECT date FROM symptom_marks WHERE date BETWEEN :startDate AND :endDate AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL))")
    suspend fun getMarkedDatesInRange(startDate: String, endDate: String, targetUid: String?): List<String>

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

    @Query("""
        SELECT me.* FROM medication_entries me
        WHERE me.start_date <= :endDate
        AND (me.end_date IS NULL OR me.end_date >= :startDate)
    """)
    suspend fun getMedicationEntriesForMonth(startDate: String, endDate: String): List<MedicationEntry>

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

    @Query("DELETE FROM medication_entries WHERE id = :id")
    suspend fun deleteMedicationEntryById(id: Long)

    @Query("SELECT * FROM medication_entries WHERE status != 'COMPLETED' AND target_uid IS NULL ORDER BY start_date ASC")
    suspend fun getActiveMedicationEntriesOwn(): List<MedicationEntry>

    @Query("SELECT * FROM medication_entries WHERE status != 'COMPLETED' AND target_uid = :targetUid ORDER BY start_date ASC")
    suspend fun getActiveMedicationEntriesTarget(targetUid: String): List<MedicationEntry>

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

    @Query("SELECT * FROM medication_entries WHERE id = :id")
    suspend fun getMedicationEntry(id: Long): MedicationEntry?

    @Query("SELECT * FROM medication_entries WHERE medication_id = :medicationId AND start_date = :startDate AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) LIMIT 1")
    suspend fun getMedicationEntryByMatch(medicationId: Long, startDate: String, targetUid: String?): MedicationEntry?

    @Query("SELECT * FROM medication_entries WHERE remote_id = :remoteId LIMIT 1")
    suspend fun getMedicationEntryByRemoteId(remoteId: Long): MedicationEntry?

    @Query("SELECT * FROM medication_entries WHERE remote_id = :remoteId AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) LIMIT 1")
    suspend fun getMedicationEntryByRemoteIdAndTarget(remoteId: Long, targetUid: String?): MedicationEntry?

    @Query("SELECT * FROM medication_entries WHERE (id = :id OR remote_id = :id) AND (target_uid = :targetUid OR (:targetUid IS NULL AND target_uid IS NULL)) LIMIT 1")
    suspend fun getMedicationEntryByFlexibleId(id: Long, targetUid: String?): MedicationEntry?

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
    }

    @Query("DELETE FROM diary_entries")
    suspend fun deleteAllDiaryEntries()

    @Query("DELETE FROM quick_marks")
    suspend fun deleteAllQuickMarks()

    @Query("DELETE FROM symptom_marks")
    suspend fun deleteAllSymptomMarks()

    @Query("DELETE FROM medication_entries")
    suspend fun deleteAllMedicationEntries()

    @Query("DELETE FROM medication_taken_log")
    suspend fun deleteAllMedicationTakenLogs()

    @Query("DELETE FROM custom_icons")
    suspend fun deleteAllCustomIcons()

    @Query("DELETE FROM symptom_records WHERE is_custom = 1")
    suspend fun deleteCustomSymptomRecords()

    @Query("DELETE FROM medication_records WHERE is_custom = 1")
    suspend fun deleteCustomMedicationRecords()
}
