package ee.nano.domain.model

import ee.nano.domain.enum.TimeSlot

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "quick_marks")
data class QuickMark(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "date")
    val date: String,

    @ColumnInfo(name = "time_slot")
    val timeSlot: TimeSlot = TimeSlot.FULL_DAY,

    @ColumnInfo(name = "hour")
    val hour: Int? = null,

    @ColumnInfo(name = "icon")
    val icon: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "target_uid")
    val targetUid: String? = null
)

val PREDEFINED_QUICK_MARK_ICONS = listOf(
    "💧", "🌈", "⭐", "💜", "🚀",
    "🌞", "❄️", "🌝", "🐞", "🦋",
    "🌻", "🍓", "🦄", "💤", "🎵",
    "❤️", "😢", "😊", "🌸", "🔥"
)
