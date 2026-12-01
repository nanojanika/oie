package ee.nano.data.local

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import ee.nano.domain.model.SavedPollenMeasurement

@Dao
interface MeasuredPollenDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveMeasuredPollen(rows: List<SavedPollenMeasurement>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMissingMeasuredPollen(rows: List<SavedPollenMeasurement>): List<Long>

    @Query(
        "SELECT * FROM measured_pollen WHERE station = :station AND indicator IN (:indicators) " +
            "AND date BETWEEN :startIso AND :endIso ORDER BY date, indicator"
    )
    suspend fun getMeasuredPollen(station: Int, indicators: List<Int>, startIso: String, endIso: String): List<SavedPollenMeasurement>
}
