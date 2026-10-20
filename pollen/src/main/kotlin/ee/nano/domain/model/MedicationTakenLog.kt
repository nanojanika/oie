package ee.nano.domain.model



import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import java.nio.ByteBuffer
import java.security.MessageDigest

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
    @ColumnInfo(name = "taken_by_uid")          val takenByUid: String? = null,
    @ColumnInfo(name = "sync_state", defaultValue = "SYNCED") val syncState: SyncState = SyncState.SYNCED,
    @ColumnInfo(name = "updated_at", defaultValue = "0")      val updatedAt: Long = 0L
)

fun medicationTakenFactId(canonicalEntryId: Long, date: String): Long {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest("medication-taken|$canonicalEntryId|$date".toByteArray(Charsets.UTF_8))
    val positive = ByteBuffer.wrap(digest, 0, Long.SIZE_BYTES).long and Long.MAX_VALUE
    return positive.takeIf { it != 0L } ?: 1L
}
