package ee.nano.domain.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import ee.nano.domain.enum.MedicationCategory

@Entity(tableName = "medication_records")
data class MedicationRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "name")       val name: String,
    @ColumnInfo(name = "dosage")     val dosage: String = "",
    @ColumnInfo(name = "category")   val category: MedicationCategory = MedicationCategory.ANTIHISTAMINE,
    @ColumnInfo(name = "icon")       val icon: String = "",
    @ColumnInfo(name = "is_custom")  val isCustom: Boolean = false,
    @ColumnInfo(name = "target_uid") val targetUid: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "sync_state", defaultValue = "SYNCED") val syncState: SyncState = SyncState.SYNCED,
    @ColumnInfo(name = "updated_at", defaultValue = "0")      val updatedAt: Long = 0L
)
