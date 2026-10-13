package ee.nano.data.local

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Update
import androidx.room3.Upsert
import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SymptomRecord
import kotlinx.coroutines.flow.Flow

@Dao
interface SymptomDao {

    @Transaction
    suspend fun insertSymptom(symptom: SymptomRecord): Long =
        if (symptom.id != 0L && updateSymptom(symptom) > 0) symptom.id else insertNewSymptom(symptom)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertNewSymptom(symptom: SymptomRecord): Long

    @Update
    suspend fun updateSymptom(record: SymptomRecord): Int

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
        AND de.target_uid IS :targetUid
    """)
    suspend fun getDiarySymptomsInRange(start: String, end: String, targetUid: String?): List<DiarySymptom>

    @Query("""
        SELECT DISTINCT de.date FROM diary_entries de
        INNER JOIN diary_symptoms ds ON ds.diary_entry_id = de.id
        WHERE ds.symptom_id IN (:symptomIds)
        AND de.date BETWEEN :startDate AND :endDate
        AND de.target_uid IS :targetUid
    """)
    suspend fun getDatesWithSymptomsInRange(symptomIds: List<Long>, startDate: String, endDate: String, targetUid: String?): List<String>

    @Query("""
        SELECT DISTINCT de.* FROM diary_entries de
        INNER JOIN diary_symptoms ds ON ds.diary_entry_id = de.id
        WHERE ds.symptom_id IN (:symptomIds)
        AND de.date BETWEEN :startDate AND :endDate
        AND de.target_uid IS :targetUid
        ORDER BY de.date ASC
    """)
    suspend fun getEntriesWithSymptomsInRange(symptomIds: List<Long>, startDate: String, endDate: String, targetUid: String?): List<DiaryEntry>

    @Query("DELETE FROM symptom_records WHERE is_custom = 1")
    suspend fun deleteCustomSymptomRecords()

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCustomIcon(icon: CustomIcon): Long

    @Query("SELECT * FROM custom_icons ORDER BY id ASC")
    fun getAllCustomIcons(): Flow<List<CustomIcon>>

    @Query("SELECT * FROM custom_icons ORDER BY id ASC")
    suspend fun getAllCustomIconsOnce(): List<CustomIcon>

    @Query("DELETE FROM custom_icons")
    suspend fun deleteAllCustomIcons()
}
