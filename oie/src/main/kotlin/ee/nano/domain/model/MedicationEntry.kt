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
    indices = [Index("medication_id"), Index("start_date"), Index("end_date")]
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
    @ColumnInfo(name = "remote_id")              val remoteId: Long? = null
) {
    fun isActiveOnDate(dateIso: String): Boolean {
        if (dateIso < startDate) return false
        if (endDate != null && dateIso > endDate) return false

        return when (reminderType) {
            ReminderType.DAYS -> {
                val diffDays = DateUtils.daysBetween(startDate, dateIso)
                diffDays % reminderIntervalDays == 0
            }
            ReminderType.WEEKLY, ReminderType.WEEKDAYS -> {
                val dayList = reminderWeekdays.split(",")
                    .mapNotNull { it.trim().toIntOrNull() }
                
                if (dayList.isEmpty() && reminderType == ReminderType.WEEKLY) {
                    val diffDays = DateUtils.daysBetween(startDate, dateIso)
                    diffDays % 7 == 0
                } else {
                    val date = LocalDate.parse(dateIso)
                    val isoDow = date.dayOfWeek.value
                    dayList.contains(isoDow)
                }
            }
            ReminderType.MONTHLY -> {
                val targetDay = if (reminderIntervalDays in 1..31) reminderIntervalDays else startDate.split("-").last().toInt()
                val currentDay = dateIso.split("-").last().toInt()
                currentDay == targetDay
            }
        }
    }
}
