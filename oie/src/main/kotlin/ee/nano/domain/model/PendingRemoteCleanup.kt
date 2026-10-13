package ee.nano.domain.model

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey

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
        const val KIND_DELETE_QUICK_MARK = "DELETE_QUICK_MARK"
        const val KIND_DELETE_SYMPTOM_MARK = "DELETE_SYMPTOM_MARK"
        const val KIND_DELETE_DIARY_ENTRY = "DELETE_DIARY_ENTRY"
        const val KIND_DELETE_MEDICATION_ENTRY = "DELETE_MEDICATION_ENTRY"
        const val KIND_DELETE_MEDICATION_RECORD = "DELETE_MEDICATION_RECORD"
        const val KIND_DELETE_MEDICATION_TAKEN_LOG = "DELETE_MEDICATION_TAKEN_LOG"

        val DELETE_KINDS: Set<String> = setOf(
            KIND_DELETE_QUICK_MARK, KIND_DELETE_SYMPTOM_MARK, KIND_DELETE_DIARY_ENTRY,
            KIND_DELETE_MEDICATION_ENTRY, KIND_DELETE_MEDICATION_RECORD, KIND_DELETE_MEDICATION_TAKEN_LOG
        )

        fun tombstone(kind: String, remoteId: Long, targetUid: String?, deletedAt: Long) =
            PendingRemoteCleanup(kind = kind, loserId = remoteId, survivorId = deletedAt, targetUid = targetUid)
    }
}
