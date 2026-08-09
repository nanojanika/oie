package ee.nano.notification

import ee.nano.data.local.DiaryDatabase
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

object MedicationReminderScheduler {

    private const val TAG = "MedReminderScheduler"

    fun scheduleReminder(
        context: Context,
        entry: MedicationEntry,
        medicationName: String,
        personName: String? = null
    ) {
        if (!entry.reminderEnabled) return
        val timeParts = entry.reminderTime.split(":")
        val hour      = timeParts.getOrNull(0)?.toIntOrNull() ?: 8
        val minute    = timeParts.getOrNull(1)?.toIntOrNull() ?: 0
        val now       = Calendar.getInstance()
        val nowMs     = now.timeInMillis

        val trigger: Long = when (entry.reminderType) {
            ReminderType.DAYS, ReminderType.WEEKLY -> {
                Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE,      minute)
                    set(Calendar.SECOND,      0)
                    set(Calendar.MILLISECOND, 0)
                    if (timeInMillis <= nowMs + 60_000L) add(Calendar.DAY_OF_YEAR, 1)
                }.timeInMillis
            }
            ReminderType.MONTHLY -> {
                Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE,      minute)
                    set(Calendar.SECOND,      0)
                    set(Calendar.MILLISECOND, 0)
                    if (timeInMillis <= nowMs + 60_000L) add(Calendar.MONTH, 1)
                }.timeInMillis
            }
            ReminderType.WEEKDAYS -> {
                nextWeekdayTrigger(entry.reminderWeekdays, hour, minute, fromMillis = nowMs)
            }
        }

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

        val nextTrigger: Long = when (entry.reminderType) {
            ReminderType.DAYS -> {
                val intervalMillis = entry.reminderIntervalDays.toLong() * 24 * 60 * 60 * 1000L
                prevTriggerMillis + intervalMillis
            }
            ReminderType.WEEKLY -> {
                prevTriggerMillis + 7L * 24 * 60 * 60 * 1000L
            }
            ReminderType.MONTHLY -> {
                Calendar.getInstance().apply {
                    timeInMillis = prevTriggerMillis
                    add(Calendar.MONTH, 1)
                }.timeInMillis
            }
            ReminderType.WEEKDAYS -> {
                val timeParts = entry.reminderTime.split(":")
                val hour      = timeParts.getOrNull(0)?.toIntOrNull() ?: 8
                val minute    = timeParts.getOrNull(1)?.toIntOrNull() ?: 0
                nextWeekdayTrigger(entry.reminderWeekdays, hour, minute, fromMillis = prevTriggerMillis + 60_000L)
            }
        }

        setAlarm(context, entry, medicationName, nextTrigger, personName)
    }

    private fun nextWeekdayTrigger(
        weekdaysStr: String,
        hour:        Int,
        minute:      Int,
        fromMillis:  Long
    ): Long {
        val days = weekdaysStr.split(",").mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..7 }
        if (days.isEmpty()) {
            return Calendar.getInstance().apply {
                timeInMillis = fromMillis
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE,      minute)
                set(Calendar.SECOND,      0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }
        val candidate = Calendar.getInstance().apply {
            timeInMillis = fromMillis
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE,      minute)
            set(Calendar.SECOND,      0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= fromMillis) add(Calendar.DAY_OF_YEAR, 1)
        }
        repeat(7) {
            val calDow = candidate.get(Calendar.DAY_OF_WEEK)
            val isoDow = if (calDow == Calendar.SUNDAY) 7 else calDow - 1
            if (isoDow in days) return candidate.timeInMillis
            candidate.add(Calendar.DAY_OF_YEAR, 1)
        }
        return candidate.timeInMillis
    }

    private fun setAlarm(
        context:          Context,
        entry:            MedicationEntry,
        medicationName:   String,
        triggerAtMillis:  Long,
        personName:       String? = null
    ) {
        val endDate = entry.endDate
        if (endDate != null) {
            val parts = endDate.split("-")
            if (parts.size == 3) {
                val endCal = Calendar.getInstance().apply {
                    set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt(), 23, 59, 59)
                    set(Calendar.MILLISECOND, 999)
                }
                if (triggerAtMillis > endCal.timeInMillis) {
                    Log.d(TAG, "Not scheduling reminder for entry ${entry.id}: past end date $endDate")
                    return
                }
            }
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
            putExtra(MedicationReminderReceiver.EXTRA_REMINDER_TIME, entry.reminderTime)
            putExtra(MedicationReminderReceiver.EXTRA_INTERVAL_DAYS, entry.reminderIntervalDays)
            putExtra(MedicationReminderReceiver.EXTRA_WEEKDAYS, entry.reminderWeekdays)
            putExtra(MedicationReminderReceiver.EXTRA_MEDICATION_ID, entry.medicationId)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            entry.id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!alarmManager.canScheduleExactAlarms()) {
                Log.w(TAG, "Exact alarms not permitted, using inexact for entry ${entry.id}")
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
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

    fun cancelReminder(context: Context, entryId: Long) {
        try {
            val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            notifManager.cancel(entryId.toInt())
        } catch (e: Exception) {
            Log.w(TAG, "Failed to dismiss notification for $entryId: ${e.message}")
        }

        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent  = Intent(context, MedicationReminderReceiver::class.java)
        val pending = PendingIntent.getBroadcast(
            context,
            entryId.toInt(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        am.cancel(pending)
        Log.d(TAG, "Cancelled reminder and dismissed notification for entry $entryId")
    }

    fun snoozeReminder(
        context: Context,
        entryId: Long,
        medicationName: String,
        notes: String,
        targetUid: String?,
        personName: String? = null,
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
        }
        val pending = PendingIntent.getBroadcast(
            context,
            entryId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
        } else {
            alarmManager.setExact(AlarmManager.RTC_WAKEUP, trigger, pending)
        }
        Log.d(TAG, "Snoozed reminder for entry $entryId for $minutes mins")
    }

    fun cancelAndScheduleNext(
        context: Context,
        entry: MedicationEntry,
        medicationName: String,
        personName: String? = null
    ) {
        cancelReminder(context, entry.id)
        
        val timeParts = entry.reminderTime.split(":")
        val hour      = timeParts.getOrNull(0)?.toIntOrNull() ?: 8
        val minute    = timeParts.getOrNull(1)?.toIntOrNull() ?: 0
        
        val todayTrigger = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE,      minute)
            set(Calendar.SECOND,      0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        
        scheduleNextReminder(context, entry, medicationName, todayTrigger, personName)
    }

    fun rescheduleAllReminders(context: Context) {
        val scope = CoroutineScope(Dispatchers.IO)
        scope.launch {
            try {
                val db      = DiaryDatabase.getInstance(context)
                val dao     = db.diaryDao()
                val profileStore = ee.nano.data.local.UserProfileStore(context)
                val entries = dao.getActiveMedicationEntries()
        val records = dao.getAllMedicationsUnfilteredOnce().associateBy { it.id }
                entries.filter { it.reminderEnabled }.forEach { entry ->
                    val name = records[entry.medicationId]?.name ?: ""
                    val personName = profileStore.getPersonName(entry.targetUid)
                    scheduleReminder(context, entry, name, personName)
                }
                Log.d(TAG, "Re-scheduled ${entries.count { it.reminderEnabled }} reminders")
            } catch (e: Exception) {
                Log.w(TAG, "rescheduleAllReminders failed: ${e.message}")
            }
        }
    }
}
