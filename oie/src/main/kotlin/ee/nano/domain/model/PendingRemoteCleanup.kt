package ee.nano.domain.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pending_remote_cleanups")
data class PendingRemoteCleanup(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "kind")        val kind: String,
    @ColumnInfo(name = "loser_id")    val loserId: Long,
    @ColumnInfo(name = "survivor_id") val survivorId: Long,
    @ColumnInfo(name = "target_uid")  val targetUid: String? = null
) {
    companion object {
        const val KIND_DIARY_ENTRY = "DIARY_ENTRY"
        const val KIND_RECONCILE_SELF_MARKS = "RECONCILE_SELF_MARKS"
    }
}
