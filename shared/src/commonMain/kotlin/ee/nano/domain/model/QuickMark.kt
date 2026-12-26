package ee.nano.domain.model

import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.enum.TimeSlot.DAY
import ee.nano.domain.enum.TimeSlot.EVENING
import ee.nano.domain.enum.TimeSlot.FULL_DAY
import ee.nano.domain.enum.TimeSlot.HOURLY
import ee.nano.domain.enum.TimeSlot.MORNING
import ee.nano.domain.enum.TimeSlot.NIGHT
import ee.nano.util.AppLanguage

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlin.time.Clock

@Entity(
    tableName = "quick_marks",
    indices = [Index("date", "target_uid")]
)
data class QuickMark(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "date")
    val date: String,

    @ColumnInfo(name = "time_slot")
    val timeSlot: TimeSlot = FULL_DAY,

    @ColumnInfo(name = "hour")
    val hour: Int? = null,

    @ColumnInfo(name = "icon")
    val icon: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = Clock.System.now().toEpochMilliseconds(),

    @ColumnInfo(name = "target_uid")
    val targetUid: String? = null,

    @ColumnInfo(name = "station_id", defaultValue = "23")
    val stationId: Int = PollenStation.DEFAULT.id,

    @ColumnInfo(name = "sync_state", defaultValue = "SYNCED")
    val syncState: SyncState = SyncState.SYNCED,

    @ColumnInfo(name = "updated_at", defaultValue = "0")
    val updatedAt: Long = 0L
)

fun QuickMark.label(lang: AppLanguage): String {
    val hour = hour?.takeIf { timeSlot == HOURLY && it in 0..23 }
    val time = hour?.let { " ${it.toString().padStart(2, '0')}:00" }.orEmpty()
    return "$icon ${timeSlot.label(lang)}$time"
}

val PREDEFINED_QUICK_MARK_ICONS = listOf(
    "💧", "🌈", "⭐", "💜", "🚀",
    "🌞", "❄️", "🌝", "🐞", "🦋",
    "🌻", "🍓", "🦄", "💤", "🎵",
    "❤️", "😢", "😊", "🌸", "🔥"
)

internal fun quickMarkLabelsByDate(marks: List<QuickMark>, lang: AppLanguage): Map<String, List<String>> =
    marks.groupBy { it.date }.mapValues { (_, day) ->
        day.sortedWith(compareBy<QuickMark>({ it.clockHour() }, { it.timeSlot == HOURLY }, { it.createdAt }))
            .map { it.label(lang) }
    }

private fun QuickMark.clockHour(): Int = when (timeSlot) {
    FULL_DAY -> -1
    MORNING -> 6
    DAY -> 12
    EVENING -> 18
    NIGHT -> 22
    HOURLY -> hour?.takeIf { it in 0..23 } ?: 24
}
