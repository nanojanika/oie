package ee.nano.domain.model

import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.TimeSlot

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlin.time.Clock

@Entity(
    tableName = "diary_entries",
    indices   = [Index(value = ["date", "target_uid"], unique = true)]
)
data class DiaryEntry(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "date")
    val date: String,

    @ColumnInfo(name = "time_slot")
    val timeSlot: TimeSlot = TimeSlot.FULL_DAY,

    @ColumnInfo(name = "hour")
    val hour: Int? = null,

    @ColumnInfo(name = "overall_severity")
    val overallSeverity: Int = 5,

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
    val authorUid: String? = null
)
