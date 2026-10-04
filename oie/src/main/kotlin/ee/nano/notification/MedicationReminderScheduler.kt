package ee.nano.notification

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationReminderTime

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import ee.nano.util.AppLog
import ee.nano.util.DateUtils

object MedicationReminderScheduler {

    private const val TAG = "MedReminderScheduler"

    fun scheduleReminder(
        context: Context,
        entry: MedicationEntry,
        medicationName: String,
        personName: String? = null,
        isCustom: Boolean
    ) {
        if (!entry.reminderEnabled) {
            cancelAlarm(context, entry)
            cancelSnooze(context, entry)
            return
        }
        val trigger = initialValidOccurrence(
            entry,
            System.currentTimeMillis(),
            ReminderFireLog.lastFired(context, entry.targetUid, alarmEntryId(entry))
        )
        if (trigger == null) {
            cancelAlarm(context, entry)
            return
        }
        setAlarm(context, entry, medicationName, trigger, personName, isCustom)
    }

    fun alarmEntryId(entry: MedicationEntry): Long = entry.remoteId ?: entry.id

    fun scheduleNextReminder(
        context:           Context,
        entry:             MedicationEntry,
        medicationName:    String,
        prevTriggerMillis: Long = System.currentTimeMillis(),
        personName:        String? = null,
        isCustom:          Boolean
    ) {
        if (!entry.reminderEnabled) return

        val nextTrigger = nextValidOccurrenceAfterTrigger(
            entry,
            prevTriggerMillis,
            System.currentTimeMillis()
        )
            ?: return
        setAlarm(context, entry, medicationName, nextTrigger, personName, isCustom)
    }

    internal fun initialValidOccurrence(
        entry: MedicationEntry,
        nowMillis: Long,
        lastFiredMillis: Long? = null
    ): Long? {
        if (nowMillis == Long.MAX_VALUE) return null
        val graceStart = nowMillis - MISSED_REMINDER_GRACE_MS
        val recentlyFired = lastFiredMillis
            ?.takeIf { it in graceStart..(nowMillis + MISSED_REMINDER_GRACE_MS) }
        return nextValidOccurrence(entry, maxOf(graceStart, recentlyFired?.plus(1) ?: graceStart))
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
        val reminderTime = (MedicationReminderTime.parseOrNull(
            MedicationReminderTime.normalize(entry.reminderTime)
        ) ?: LocalTime.of(8, 0)).withSecond(0).withNano(0)

        var date = Instant.ofEpochMilli(notBeforeMillis).atZone(DateUtils.APP_ZONE).toLocalDate()
        while (true) {
            val iso = date.toString()
            if (entry.endDate != null && iso > entry.endDate) return null
            val at = date.atTime(reminderTime).atZone(DateUtils.APP_ZONE).toInstant().toEpochMilli()
            if (at >= notBeforeMillis && isValidOccurrenceDate(entry, iso)) return at
            date = date.plusDays(1)
        }
    }

    internal fun isValidOccurrenceDate(entry: MedicationEntry, dateIso: String): Boolean =
        entry.isActiveOnDate(dateIso)

    private fun setAlarm(
        context:          Context,
        entry:            MedicationEntry,
        medicationName:   String,
        triggerAtMillis:  Long,
        personName:       String?,
        isCustom:         Boolean
    ) {
        cancelLegacyAlarm(context, entry.id)
        val alarmId = alarmEntryId(entry)
        if (alarmId != entry.id) cancelAlarmById(context, entry.id, entry.targetUid)

        if (isPastCourseEnd(entry, triggerAtMillis)) {
            AppLog.d(TAG) { "Not scheduling reminder for entry ${entry.id}: past end date ${entry.endDate}" }
            cancelAlarmById(context, alarmId, entry.targetUid)
            return
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, MedicationReminderReceiver::class.java).apply {
            putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID,   alarmId)
            putExtra(MedicationReminderReceiver.EXTRA_MED_NAME,   medicationName)
            putExtra(MedicationReminderReceiver.EXTRA_IS_CUSTOM,  isCustom)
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
            MedicationReminderIdentity.id(entry.targetUid, alarmId, MedicationReminderIdentity.Purpose.ALARM),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!alarmManager.canScheduleExactAlarms()) {
                AppLog.w(TAG, "Exact alarms not permitted, using inexact") { "entry ${entry.id}" }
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
            AppLog.d(TAG) { "Scheduled reminder for entry ${entry.id} at $triggerAtMillis" }
        } catch (e: SecurityException) {
            AppLog.w(TAG, "Exact alarm denied, using inexact", e) { "entry ${entry.id}" }
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
        }
    }

    private fun isPastCourseEnd(entry: MedicationEntry, triggerAtMillis: Long): Boolean {
        val endDate = entry.endDate ?: return false
        return try {
            val endOfLastDay = LocalDate.parse(endDate)
                .atTime(LocalTime.MAX)
                .atZone(DateUtils.APP_ZONE)
            triggerAtMillis > endOfLastDay.toInstant().toEpochMilli()
        } catch (_: Exception) {
            false
        }
    }

    fun cancelReminder(context: Context, entryId: Long, targetUid: String? = null) {
        try {
            val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            notifManager.cancel(MedicationReminderIdentity.id(targetUid, entryId, MedicationReminderIdentity.Purpose.NOTIFICATION))
        } catch (e: Exception) {
            AppLog.w(TAG, "Failed to dismiss a notification", e) { "entry $entryId" }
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
        AppLog.d(TAG) { "Cancelled reminder and dismissed notification for entry $entryId" }
    }

    fun cancelReminder(context: Context, entry: MedicationEntry) {
        val alarmId = alarmEntryId(entry)
        cancelReminder(context, alarmId, entry.targetUid)
        if (alarmId != entry.id) cancelReminder(context, entry.id, entry.targetUid)
    }

    private fun cancelSnooze(context: Context, entry: MedicationEntry) {
        val alarmId = alarmEntryId(entry)
        cancelSnoozeReminder(context, alarmId, entry.targetUid)
        if (alarmId != entry.id) cancelSnoozeReminder(context, entry.id, entry.targetUid)
    }

    private fun cancelAlarm(context: Context, entry: MedicationEntry) {
        val alarmId = alarmEntryId(entry)
        cancelAlarmById(context, alarmId, entry.targetUid)
        if (alarmId != entry.id) cancelAlarmById(context, entry.id, entry.targetUid)
    }

    private fun cancelAlarmById(context: Context, entryId: Long, targetUid: String?) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = PendingIntent.getBroadcast(
            context,
            MedicationReminderIdentity.id(targetUid, entryId, MedicationReminderIdentity.Purpose.ALARM),
            Intent(context, MedicationReminderReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) {
            alarmManager.cancel(pending)
            pending.cancel()
        }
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
            AppLog.w(TAG, "Failed to dismiss a legacy notification", e) { "entry $entryId" }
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
        minutes: Int = 20,
        isCustom: Boolean
    ) {
        val trigger = System.currentTimeMillis() + minutes * 60 * 1000L
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, MedicationReminderReceiver::class.java).apply {
            putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID,   entryId)
            putExtra(MedicationReminderReceiver.EXTRA_MED_NAME,   medicationName)
            putExtra(MedicationReminderReceiver.EXTRA_IS_CUSTOM,  isCustom)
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
            AppLog.w(TAG, "Exact snooze denied, using inexact", e) { "entry $entryId" }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, trigger, pending)
            }
        }
        AppLog.d(TAG) { "Snoozed reminder for entry $entryId for $minutes mins" }
    }

    fun cancelAndScheduleNext(
        context: Context,
        entry: MedicationEntry,
        medicationName: String,
        personName: String? = null,
        isCustom: Boolean
    ) {
        cancelReminder(context, entry)

        val reminderTime = MedicationReminderTime.parseOrNull(
            MedicationReminderTime.normalize(entry.reminderTime)
        ) ?: LocalTime.of(8, 0)

        val todayTrigger = LocalDate.now(DateUtils.APP_ZONE)
            .atTime(reminderTime)
            .atZone(DateUtils.APP_ZONE)
            .toInstant()
            .toEpochMilli()

        scheduleNextReminder(context, entry, medicationName, todayTrigger, personName, isCustom)
    }

    fun rescheduleAllReminders(context: Context) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                rescheduleAllRemindersGated(context.applicationContext)
            } catch (e: Exception) {
                AppLog.w(TAG, "rescheduleAllReminders failed", e)
            }
        }
    }

    internal suspend fun rescheduleAllRemindersGated(
        appContext: Context,
        open: (Context) -> Any? = { DatabaseUpdateNotice.openOrNotify(it) }
    ): Boolean {
        if (open(appContext) == null) return false
        rescheduleAllRemindersAndAwait(appContext)
        return true
    }

    suspend fun rescheduleAllRemindersAndAwait(context: Context) {
        val appContext = context.applicationContext
        val medications = ReminderMedications.repository
        val personCache = ReminderProfiles.personCache
        val entries = medications.getActiveMedicationEntries()
        val records = medications.getAllMedicationsUnfilteredOnce().associateBy { it.id }
        val enabledEntries = entries.filter { it.reminderEnabled }

        AppLog.d(TAG) { "Boot/Update: found ${entries.size} entries total, ${enabledEntries.size} with reminders" }

        enabledEntries.forEach { entry ->
            val record = records[entry.medicationId]
            val personName = personCache.getPersonName(entry.targetUid)
            scheduleReminder(appContext, entry, record?.name ?: "", personName, isCustom = record?.isCustom == true)
        }
        AppLog.i(TAG) { "Re-scheduled ${enabledEntries.size} reminders after Room lookup" }
    }

    private const val SCHEDULE_BUFFER_MS = 60_000L
    private const val MISSED_REMINDER_GRACE_MS = 60 * 60 * 1000L
}
