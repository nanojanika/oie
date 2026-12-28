package ee.nano.domain.model

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import ee.nano.domain.enum.MedicationCategory
import kotlin.time.Clock

@Entity(tableName = "medication_records")
data class MedicationRecord(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "dosage")
    val dosage: String = "",

    @ColumnInfo(name = "category")
    val category: MedicationCategory = MedicationCategory.ANTIHISTAMINE,

    @ColumnInfo(name = "icon")
    val icon: String = "",

    @ColumnInfo(name = "is_custom")
    val isCustom: Boolean = false,

    @ColumnInfo(name = "target_uid")
    val targetUid: String? = null,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = Clock.System.now().toEpochMilliseconds(),

    @ColumnInfo(name = "sync_state", defaultValue = "SYNCED")
    val syncState: SyncState = SyncState.SYNCED,

    @ColumnInfo(name = "updated_at", defaultValue = "0")
    val updatedAt: Long = 0L
)
