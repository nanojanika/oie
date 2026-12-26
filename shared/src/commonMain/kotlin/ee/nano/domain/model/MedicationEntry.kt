package ee.nano.domain.model

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.enum.ReminderType.DAYS
import ee.nano.domain.enum.ReminderType.MONTHLY
import ee.nano.domain.enum.ReminderType.WEEKDAYS
import ee.nano.domain.enum.ReminderType.WEEKLY
import ee.nano.util.DateUtils
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.yearMonth
import kotlin.time.Clock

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
    @ColumnInfo(name = "start_date")            override val startDate: String,
    @ColumnInfo(name = "end_date")              override val endDate: String? = null,
    @ColumnInfo(name = "status")                val status: MedicationStatus = MedicationStatus.ACTIVE,
    @ColumnInfo(name = "notes")                 val notes: String = "",
    @ColumnInfo(name = "created_at")            val createdAt: Long = Clock.System.now().toEpochMilliseconds(),
    @ColumnInfo(name = "reminder_enabled")       val reminderEnabled: Boolean = false,
    @ColumnInfo(name = "reminder_interval_days") override val reminderIntervalDays: Int = 1,
    @ColumnInfo(name = "reminder_time")          val reminderTime: String = MedicationReminderTime.DEFAULT,
    @ColumnInfo(name = "target_uid")             val targetUid: String? = null,
    @ColumnInfo(name = "reminder_type")          override val reminderType: ReminderType = DAYS,
    @ColumnInfo(name = "reminder_weekdays")      override val reminderWeekdays: String = "",
    @ColumnInfo(name = "remote_id")              val remoteId: Long? = null,
    @ColumnInfo(name = "sync_state", defaultValue = "SYNCED") val syncState: SyncState = SyncState.SYNCED,
    @ColumnInfo(name = "updated_at", defaultValue = "0")      val updatedAt: Long = 0L,
    @ColumnInfo(name = "author_uid")             val authorUid: String? = null
) : MedicationSchedule

val MedicationEntry.courseKey: Long get() = remoteId ?: id

interface MedicationSchedule {
    val startDate: String
    val endDate: String?
    val reminderType: ReminderType
    val reminderIntervalDays: Int
    val reminderWeekdays: String

    fun isActiveOnDate(dateIso: String): Boolean {
        val (start, end) = dayKeyedBounds() ?: return false
        return isMedicationScheduledOn(start, end, reminderType, reminderIntervalDays, reminderWeekdays, dateIso)
    }
}

fun MedicationSchedule.dayKeyedBounds(): Pair<String, String?>? {
    val start = DateUtils.dayKey(startDate)
    val end = endDate?.let(DateUtils::dayKey)
    return (start to end).takeIf { isIsoDay(start) && (end == null || isIsoDay(end)) }
}

private fun isIsoDay(text: String): Boolean = text.length == ISO_DAY_LENGTH && try {
    LocalDate.parse(text, DateUtils.isoFormatter)
    true
} catch (_: IllegalArgumentException) {
    false
}

private const val ISO_DAY_LENGTH = 10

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

    val dayList = ReminderWeekdays.parse(weekdays)

    return when (reminderType) {
        DAYS ->
            DateUtils.daysBetween(startDate, date) % intervalDays.coerceAtLeast(1) == 0
        WEEKLY ->
            if (dayList.isEmpty()) DateUtils.daysBetween(startDate, date) % 7 == 0
            else LocalDate.parse(date).dayOfWeek.isoDayNumber in dayList
        WEEKDAYS ->
            dayList.isEmpty() || LocalDate.parse(date).dayOfWeek.isoDayNumber in dayList
        MONTHLY -> {
            val startDay = startDate.split("-").getOrNull(2)?.toIntOrNull() ?: 1
            val targetDay = intervalDays.takeIf { it in 1..31 } ?: startDay
            val day = LocalDate.parse(date)
            day.day == minOf(targetDay, day.yearMonth.numberOfDays)
        }
    }
}
