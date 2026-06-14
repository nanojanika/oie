package ee.nano.domain.model



import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "medication_taken_log",
    foreignKeys = [
        ForeignKey(
            entity        = MedicationEntry::class,
            parentColumns = ["id"],
            childColumns  = ["medication_entry_id"],
            onDelete      = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("medication_entry_id"),
        Index(value = ["medication_entry_id", "date"], unique = true)
    ]
)
data class MedicationTakenLog(
    @PrimaryKey(autoGenerate = true)            val id: Long = 0,
    @ColumnInfo(name = "medication_entry_id")   val medicationEntryId: Long,
    @ColumnInfo(name = "date")                  val date: String,
    @ColumnInfo(name = "taken_at")              val takenAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "taken_by_uid")          val takenByUid: String? = null
)
