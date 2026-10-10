package ee.nano.domain.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.util.DateUtils
import java.time.LocalDate

@Entity(
    tableName = "medication_entries",
    foreignKeys = [
        ForeignKey(
            entity        = MedicationRecord::class,
            parentColumns = ["id"],
            childColumns  = ["medication_id"],
            onDelete      = ForeignKey.CASCADE
        )
    ],
    indices = [Index("medication_id"), Index("start_date"), Index("end_date"), Index("target_uid")]
)
data class MedicationEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "medication_id")         val medicationId: Long,
    @ColumnInfo(name = "start_date")            val startDate: String,
    @ColumnInfo(name = "end_date")              val endDate: String? = null,
    @ColumnInfo(name = "status")                val status: MedicationStatus = MedicationStatus.ACTIVE,
    @ColumnInfo(name = "notes")                 val notes: String = "",
    @ColumnInfo(name = "created_at")            val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "reminder_enabled")       val reminderEnabled: Boolean = false,
    @ColumnInfo(name = "reminder_interval_days") val reminderIntervalDays: Int = 1,
    @ColumnInfo(name = "reminder_time")          val reminderTime: String = MedicationReminderTime.DEFAULT,
    @ColumnInfo(name = "target_uid")             val targetUid: String? = null,
    @ColumnInfo(name = "reminder_type")          val reminderType: ReminderType = ReminderType.DAYS,
    @ColumnInfo(name = "reminder_weekdays")      val reminderWeekdays: String = "",
    @ColumnInfo(name = "remote_id")              val remoteId: Long? = null,
    @ColumnInfo(name = "sync_state", defaultValue = "SYNCED") val syncState: SyncState = SyncState.SYNCED,
    @ColumnInfo(name = "updated_at", defaultValue = "0")      val updatedAt: Long = 0L
) {
    fun isActiveOnDate(dateIso: String): Boolean = isMedicationScheduledOn(
        startDate = startDate,
        endDate = endDate,
        reminderType = reminderType,
        intervalDays = reminderIntervalDays,
        weekdays = reminderWeekdays,
        dateIso = dateIso
    )
}

fun isMedicationScheduledOn(
    startDate: String,
    endDate: String?,
    reminderType: ReminderType,
    intervalDays: Int,
    weekdays: String,
    dateIso: String
): Boolean {
    val date = dateIso.take(10)
    if (startDate.isNotBlank() && date < startDate) return false
    if (endDate != null && date > endDate) return false

    val dayList = weekdays.split(",")
        .mapNotNull { it.trim().toIntOrNull() }
        .filter { it in 1..7 }

    return when (reminderType) {
        ReminderType.DAYS ->
            DateUtils.daysBetween(startDate, date) % intervalDays.coerceAtLeast(1) == 0
        ReminderType.WEEKLY ->
            if (dayList.isEmpty()) DateUtils.daysBetween(startDate, date) % 7 == 0
            else LocalDate.parse(date).dayOfWeek.value in dayList
        ReminderType.WEEKDAYS ->
            dayList.isEmpty() || LocalDate.parse(date).dayOfWeek.value in dayList
        ReminderType.MONTHLY -> {
            val startDay = startDate.split("-").getOrNull(2)?.toIntOrNull() ?: 1
            val targetDay = intervalDays.takeIf { it in 1..31 } ?: startDay
            val day = LocalDate.parse(date)
            day.dayOfMonth == minOf(targetDay, day.lengthOfMonth())
        }
    }
}
