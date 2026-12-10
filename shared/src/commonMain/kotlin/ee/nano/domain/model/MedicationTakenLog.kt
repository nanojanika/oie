package ee.nano.domain.model



import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import org.kotlincrypto.hash.sha2.SHA256
import kotlin.time.Clock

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
    @ColumnInfo(name = "taken_at")              val takenAt: Long = Clock.System.now().toEpochMilliseconds(),
    @ColumnInfo(name = "taken_by_uid")          val takenByUid: String? = null,
    @ColumnInfo(name = "sync_state", defaultValue = "SYNCED") val syncState: SyncState = SyncState.SYNCED,
    @ColumnInfo(name = "updated_at", defaultValue = "0")      val updatedAt: Long = 0L
)

fun medicationTakenFactId(canonicalEntryId: Long, date: String): Long {
    val digest = SHA256().apply { update("medication-taken|$canonicalEntryId|$date".encodeToByteArray()) }.digest()
    val positive = digest.bigEndianLong() and Long.MAX_VALUE
    return positive.takeIf { it != 0L } ?: 1L
}

fun canMarkTakenOn(date: String, today: String): Boolean = date.take(ISO_DAY_LENGTH) <= today

private const val ISO_DAY_LENGTH = 10

private fun ByteArray.bigEndianLong(): Long =
    (0 until Long.SIZE_BYTES).fold(0L) { acc, i -> (acc shl 8) or (this[i].toLong() and 0xFFL) }
