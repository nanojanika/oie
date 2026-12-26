package ee.nano.domain.model

import androidx.room3.ColumnInfo
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.MedicationStatus.ACTIVE
import ee.nano.domain.enum.MedicationStatus.COMPLETED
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

        const val KIND_MEDICATION_STATUS_ACTIVE = "MEDICATION_STATUS_ACTIVE"
        const val KIND_MEDICATION_STATUS_COMPLETED = "MEDICATION_STATUS_COMPLETED"

        val STATUS_KINDS: Map<String, MedicationStatus> = mapOf(
            KIND_MEDICATION_STATUS_ACTIVE to ACTIVE,
            KIND_MEDICATION_STATUS_COMPLETED to COMPLETED
        )

        val DELETE_KINDS: Set<String> = setOf(
            KIND_DELETE_QUICK_MARK, KIND_DELETE_SYMPTOM_MARK, KIND_DELETE_DIARY_ENTRY,
            KIND_DELETE_MEDICATION_ENTRY, KIND_DELETE_MEDICATION_RECORD, KIND_DELETE_MEDICATION_TAKEN_LOG
        )

        fun tombstone(kind: String, remoteId: Long, targetUid: String?, deletedAt: Long) =
            PendingRemoteCleanup(kind = kind, loserId = remoteId, survivorId = deletedAt, targetUid = targetUid)

        fun statusChange(courseId: Long, status: MedicationStatus, derivedFrom: Long, targetUid: String?): PendingRemoteCleanup? =
            STATUS_KINDS.entries.firstOrNull { it.value == status }?.let {
                PendingRemoteCleanup(kind = it.key, loserId = courseId, survivorId = derivedFrom, targetUid = targetUid)
            }
    }
}
