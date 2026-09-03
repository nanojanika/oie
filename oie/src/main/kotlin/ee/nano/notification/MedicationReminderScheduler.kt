package ee.nano.notification

import ee.nano.data.local.DiaryDatabase
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationReminderTime

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

object MedicationReminderScheduler {

    private const val TAG = "MedReminderScheduler"

    fun scheduleReminder(
        context: Context,
        entry: MedicationEntry,
        medicationName: String,
        personName: String? = null
    ) {
        if (!entry.reminderEnabled) return
        val trigger = initialValidOccurrence(entry, System.currentTimeMillis())
            ?: return
        setAlarm(context, entry, medicationName, trigger, personName)
    }

    fun scheduleNextReminder(
        context:           Context,
        entry:             MedicationEntry,
        medicationName:    String,
        prevTriggerMillis: Long = System.currentTimeMillis(),
        personName:        String? = null
    ) {
        if (!entry.reminderEnabled) return

        val nextTrigger = nextValidOccurrenceAfterTrigger(
            entry,
            prevTriggerMillis,
            System.currentTimeMillis()
        )
            ?: return
        setAlarm(context, entry, medicationName, nextTrigger, personName)
    }

    internal fun initialValidOccurrence(entry: MedicationEntry, nowMillis: Long): Long? {
        if (nowMillis == Long.MAX_VALUE) return null
        return nextValidOccurrence(entry, nowMillis - GRACE_PERIOD_MS)
    }

    internal fun nextValidOccurrenceAfterTrigger(
        entry: MedicationEntry,
        prevTriggerMillis: Long,
        nowMillis: Long
    ): Long? = nextValidOccurrence(
        entry,
        maxOf(prevTriggerMillis + SCHEDULE_BUFFER_MS, nowMillis + SCHEDULE_BUFFER_MS)
    )

    internal fun nextValidOccurrence(entry: MedicationEntry, notBeforeMillis: Long): Long? {
        val reminderTime = MedicationReminderTime.parseOrNull(
            MedicationReminderTime.normalize(entry.reminderTime)
        ) ?: LocalTime.of(8, 0)
        val hour = reminderTime.hour
        val minute = reminderTime.minute
        
        val notBefore = Instant.ofEpochMilli(notBeforeMillis).atZone(ZoneId.systemDefault())
        var candidate = notBefore.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
        
        if (candidate.toInstant().toEpochMilli() < notBeforeMillis) {
            candidate = candidate.plusDays(1)
        }

        while (true) {
            val date = candidate.toLocalDate().toString()
            if (entry.endDate != null && date > entry.endDate) return null
            if (isValidOccurrenceDate(entry, date, candidate)) return candidate.toInstant().toEpochMilli()
            candidate = candidate.plusDays(1)
        }
    }

    internal fun isValidOccurrenceDate(
        entry: MedicationEntry,
        dateIso: String,
        dateTime: ZonedDateTime = LocalDate.parse(dateIso).atStartOfDay(ZoneId.systemDefault())
    ): Boolean {
        if (entry.startDate.isNotBlank() && dateIso < entry.startDate) return false
        if (entry.endDate != null && dateIso > entry.endDate) return false

        val weekdays = entry.reminderWeekdays.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..7 }
        val isoDay = dateTime.dayOfWeek.value
        
        return when (entry.reminderType) {
            ReminderType.DAYS -> {
                val days = ChronoUnit.DAYS.between(LocalDate.parse(entry.startDate), LocalDate.parse(dateIso))
                days % entry.reminderIntervalDays.coerceAtLeast(1) == 0L
            }
            ReminderType.WEEKLY -> if (weekdays.isNotEmpty()) {
                isoDay in weekdays
            } else {
                val days = ChronoUnit.DAYS.between(LocalDate.parse(entry.startDate), LocalDate.parse(dateIso))
                days % 7 == 0L
            }
            ReminderType.WEEKDAYS -> weekdays.isEmpty() || isoDay in weekdays
            ReminderType.MONTHLY -> {
                val startDay = entry.startDate.split("-").getOrNull(2)?.toIntOrNull() ?: 1
                val targetDay = entry.reminderIntervalDays.takeIf { it in 1..31 } ?: startDay
                dateTime.dayOfMonth == targetDay
            }
        }
    }

    private fun calendarDaysBetween(startDate: String, endDate: String): Long {
        if (startDate.isBlank()) return 0L
        return ChronoUnit.DAYS.between(LocalDate.parse(startDate), LocalDate.parse(endDate))
    }

    private fun setAlarm(
        context:          Context,
        entry:            MedicationEntry,
        medicationName:   String,
        triggerAtMillis:  Long,
        personName:       String? = null
    ) {
        cancelLegacyAlarm(context, entry.id)

        val endDateStr = entry.endDate
        if (endDateStr != null) {
            try {
                val endDateTime = LocalDate.parse(endDateStr)
                    .atTime(LocalTime.MAX)
                    .atZone(ZoneId.systemDefault())
                if (triggerAtMillis > endDateTime.toInstant().toEpochMilli()) {
                    Log.d(TAG, "Not scheduling reminder for entry ${entry.id}: past end date $endDateStr")
                    return
                }
            } catch (_: Exception) {}
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, MedicationReminderReceiver::class.java).apply {
            putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID,   entry.id)
            putExtra(MedicationReminderReceiver.EXTRA_MED_NAME,   medicationName)
            putExtra(MedicationReminderReceiver.EXTRA_NOTES,      entry.notes)
            putExtra(MedicationReminderReceiver.EXTRA_TRIGGER_MS, triggerAtMillis)
            putExtra(MedicationReminderReceiver.EXTRA_TARGET_UID, entry.targetUid)
            putExtra(MedicationReminderReceiver.EXTRA_TARGET_NAME, personName)
            
            putExtra(MedicationReminderReceiver.EXTRA_REMINDER_TYPE, entry.reminderType.name)
            putExtra(
                MedicationReminderReceiver.EXTRA_REMINDER_TIME,
                MedicationReminderTime.normalize(entry.reminderTime)
            )
            putExtra(MedicationReminderReceiver.EXTRA_INTERVAL_DAYS, entry.reminderIntervalDays)
            putExtra(MedicationReminderReceiver.EXTRA_WEEKDAYS, entry.reminderWeekdays)
            putExtra(MedicationReminderReceiver.EXTRA_MEDICATION_ID, entry.medicationId)
            putExtra(MedicationReminderReceiver.EXTRA_START_DATE, entry.startDate)
            putExtra(MedicationReminderReceiver.EXTRA_END_DATE, entry.endDate)
            entry.remoteId?.let { putExtra(MedicationReminderReceiver.EXTRA_REMOTE_ID, it) }
        }
        val pending = PendingIntent.getBroadcast(
            context,
            MedicationReminderIdentity.id(entry.targetUid, entry.id, MedicationReminderIdentity.Purpose.ALARM),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!alarmManager.canScheduleExactAlarms()) {
                Log.w(TAG, "Exact alarms not permitted, using inexact for entry ${entry.id}")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
                } else {
                    alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
                }
                return
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, triggerAtMillis, pending
                )
            } else {
                alarmManager.setExact(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
            }
            Log.d(TAG, "Scheduled reminder for entry ${entry.id} at $triggerAtMillis")
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm denied, using inexact for entry ${entry.id}: ${e.message}")
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
        }
    }

    fun cancelReminder(context: Context, entryId: Long, targetUid: String? = null) {
        try {
            val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            notifManager.cancel(MedicationReminderIdentity.id(targetUid, entryId, MedicationReminderIdentity.Purpose.NOTIFICATION))
        } catch (e: Exception) {
            Log.w(TAG, "Failed to dismiss notification for $entryId: ${e.message}")
        }

        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        cancelLegacyAlarm(context, entryId)
        listOf(MedicationReminderIdentity.Purpose.ALARM, MedicationReminderIdentity.Purpose.SNOOZE).forEach { purpose ->
            val pending = PendingIntent.getBroadcast(
                context,
                MedicationReminderIdentity.id(targetUid, entryId, purpose),
                Intent(context, MedicationReminderReceiver::class.java),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pending != null) am.cancel(pending)
        }
        Log.d(TAG, "Cancelled reminder and dismissed notification for entry $entryId")
    }

    private fun cancelLegacyAlarm(context: Context, entryId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val legacy = PendingIntent.getBroadcast(
            context,
            entryId.toInt(),
            Intent(context, MedicationReminderReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (legacy != null) alarmManager.cancel(legacy)
        try {
            val notifications = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            notifications.cancel(entryId.toInt())
        } catch (e: Exception) {
            Log.w(TAG, "Failed to dismiss legacy notification for $entryId: ${e.message}")
        }
    }

    fun cancelSnoozeReminder(context: Context, entryId: Long, targetUid: String?) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = PendingIntent.getBroadcast(
            context,
            MedicationReminderIdentity.id(targetUid, entryId, MedicationReminderIdentity.Purpose.SNOOZE),
            Intent(context, MedicationReminderReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) alarmManager.cancel(pending)
    }

    fun snoozeReminder(
        context: Context,
        entryId: Long,
        medicationName: String,
        notes: String,
        targetUid: String?,
        personName: String? = null,
        remoteId: Long? = null,
        minutes: Int = 20
    ) {
        val trigger = System.currentTimeMillis() + minutes * 60 * 1000L
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, MedicationReminderReceiver::class.java).apply {
            putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID,   entryId)
            putExtra(MedicationReminderReceiver.EXTRA_MED_NAME,   medicationName)
            putExtra(MedicationReminderReceiver.EXTRA_NOTES,      notes)
            putExtra(MedicationReminderReceiver.EXTRA_TRIGGER_MS, trigger)
            putExtra(MedicationReminderReceiver.EXTRA_TARGET_UID, targetUid)
            putExtra(MedicationReminderReceiver.EXTRA_TARGET_NAME, personName)
            putExtra(MedicationReminderReceiver.EXTRA_IS_SNOOZE,   true)
            remoteId?.let { putExtra(MedicationReminderReceiver.EXTRA_REMOTE_ID, it) }
        }
        val pending = PendingIntent.getBroadcast(
            context,
            MedicationReminderIdentity.id(targetUid, entryId, MedicationReminderIdentity.Purpose.SNOOZE),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            alarmManager.set(AlarmManager.RTC_WAKEUP, trigger, pending)
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
            } else {
                alarmManager.setExact(AlarmManager.RTC_WAKEUP, trigger, pending)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact snooze denied, using inexact for entry $entryId: ${e.message}")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, trigger, pending)
            }
        }
        Log.d(TAG, "Snoozed reminder for entry $entryId for $minutes mins")
    }

    fun cancelAndScheduleNext(
        context: Context,
        entry: MedicationEntry,
        medicationName: String,
        personName: String? = null
    ) {
        cancelReminder(context, entry.id, entry.targetUid)
        
        val reminderTime = MedicationReminderTime.parseOrNull(
            MedicationReminderTime.normalize(entry.reminderTime)
        ) ?: LocalTime.of(8, 0)
        
        val todayTrigger = LocalDate.now()
            .atTime(reminderTime)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        
        scheduleNextReminder(context, entry, medicationName, todayTrigger, personName)
    }

    fun rescheduleAllReminders(context: Context) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                rescheduleAllRemindersAndAwait(context.applicationContext)
            } catch (e: Exception) {
                Log.w(TAG, "rescheduleAllReminders failed: ${e.message}")
            }
        }
    }

    suspend fun rescheduleAllRemindersAndAwait(context: Context) {
        val appContext = context.applicationContext
        val dao = DiaryDatabase.getInstance(appContext).diaryDao()
        val profileStore = ee.nano.data.local.UserProfileStore(appContext)
        val entries = dao.getActiveMedicationEntries()
        val records = dao.getAllMedicationsUnfilteredOnce().associateBy { it.id }
        val enabledEntries = entries.filter { it.reminderEnabled }

        Log.d(TAG, "Boot/Update: found ${entries.size} entries total, ${enabledEntries.size} with reminders")

        enabledEntries.forEach { entry ->
            val name = records[entry.medicationId]?.name ?: ""
            val personName = profileStore.getPersonName(entry.targetUid)
            scheduleReminder(appContext, entry, name, personName)
        }
        Log.i(TAG, "Re-scheduled ${enabledEntries.size} reminders after Room lookup")
    }

    private const val SCHEDULE_BUFFER_MS = 60_000L
    private const val GRACE_PERIOD_MS = 60 * 60 * 1000L
}
