package ee.nano

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class ReminderType(val labelEt: String, val labelEn: String) {
    DAYS("Iga N päeva",    "Every N days"),
    WEEKLY("Iga nädal",    "Weekly"),
    MONTHLY("Iga kuu",     "Monthly"),
    WEEKDAYS("Nädalapäevad", "Weekdays");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt
}

enum class MedicationStatus(val labelEt: String, val labelEn: String) {
    COMPLETED("Lõpetatud",   "Completed"),
    ACTIVE("Aktiivne",       "Active"),
    PLANNED("Planeeritud",   "Planned");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt
}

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
    @ColumnInfo(name = "reminder_time")          val reminderTime: String = "08:00",
    @ColumnInfo(name = "target_uid")             val targetUid: String? = null,
    @ColumnInfo(name = "reminder_type")          val reminderType: ReminderType = ReminderType.DAYS,
    @ColumnInfo(name = "reminder_weekdays")      val reminderWeekdays: String = ""
)
