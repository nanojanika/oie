package ee.nano.domain.model

import ee.nano.domain.enum.PollenStation

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlin.time.Clock

@Entity(
    tableName = "symptom_marks",
    indices = [Index(value = ["date", "target_uid"], unique = true)]
)
data class SymptomMark(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "date")
    val date: String,

    @ColumnInfo(name = "notes")
    val notes: String = "",

    @ColumnInfo(name = "created_at")
    val createdAt: Long = Clock.System.now().toEpochMilliseconds(),

    @ColumnInfo(name = "target_uid")
    val targetUid: String? = null,

    @ColumnInfo(name = "station_id", defaultValue = "23")
    val stationId: Int = PollenStation.DEFAULT.id,

    @ColumnInfo(name = "sync_state", defaultValue = "SYNCED")
    val syncState: SyncState = SyncState.SYNCED,

    @ColumnInfo(name = "updated_at", defaultValue = "0")
    val updatedAt: Long = 0L,

    @ColumnInfo(name = "author_uid")
    val authorUid: String? = null,

    @ColumnInfo(name = "marked", defaultValue = "1")
    val marked: Boolean = true
)
