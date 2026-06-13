package ee.nano.domain.model

import ee.nano.util.*
import ee.nano.ui.theme.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.analysis.*
import ee.nano.data.local.*
import ee.nano.data.remote.*
import ee.nano.sync.*
import ee.nano.sync.firestore.*
import ee.nano.notification.*
import ee.nano.ui.common.*
import ee.nano.ui.navigation.*
import ee.nano.ui.oie.*
import ee.nano.ui.diary.*
import ee.nano.ui.analysis.*
import ee.nano.ui.settings.*
import ee.nano.ui.auth.*
import ee.nano.app.*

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
    val createdAt: Long = System.currentTimeMillis()
)

val PREDEFINED_QUICK_MARK_ICONS = listOf(
    "💧", "🌈", "⭐", "💜", "🚀",
    "🌞", "❄️", "🌝", "🐞", "🦋",
    "🌻", "🍓", "🦄", "💤", "🎵",
    "❤️", "😢", "😊", "🌸", "🔥"
)
