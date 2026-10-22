package ee.nano.notification

import java.time.DateTimeException
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.dayKeyedBounds
import ee.nano.domain.model.MedicationReminderTime

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.sync.AccountDeletionGuard
import ee.nano.util.IClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import ee.nano.util.AppLog
import ee.nano.util.DateUtils

class MedicationReminderScheduler(
    context: Context,
    private val medications: IMedicationRepository,
    private val personCache: IPersonCacheRepository,
    private val clock: IClock,
    private val scope: CoroutineScope,
    private val deletionGuard: AccountDeletionGuard = AccountDeletionGuard()
) : IMedicationReminderScheduler {

    private val context: Context = context.applicationContext

    private val replanLock = Mutex()

    private fun nowMillis(): Long = clock.nowInstant().toEpochMilli()

    override fun scheduleReminder(
        entry: MedicationEntry,
        medicationName: String,
        personName: String?,
        isCustom: Boolean
    ) {
        if (!entry.reminderEnabled) {
            cancelAlarm(entry)
            cancelSnooze(entry)
            return
        }
        val trigger = initialValidOccurrence(
            entry,
            nowMillis(),
            ReminderFireLog.lastFired(context, entry.targetUid, alarmEntryId(entry))
        )
        if (trigger == null) {
            cancelAlarm(entry)
            return
        }
        if (tallinnDate(trigger) == tallinnDate(nowMillis()) && !deletionGuard.running.value) cancelSnooze(entry)
        setAlarm(entry, medicationName, trigger, personName, isCustom)
    }

    fun scheduleNextReminder(
        entry:             MedicationEntry,
        medicationName:    String,
        prevTriggerMillis: Long = nowMillis(),
        personName:        String? = null,
        isCustom:          Boolean
    ) {
        if (!entry.reminderEnabled) return

        val nextTrigger = nextValidOccurrenceAfterTrigger(
            entry,
            prevTriggerMillis,
            nowMillis()
        )
            ?: return
        setAlarm(entry, medicationName, nextTrigger, personName, isCustom)
    }

    private fun setAlarm(
        entry:            MedicationEntry,
        medicationName:   String,
        triggerAtMillis:  Long,
        personName:       String?,
        isCustom:         Boolean
    ) {
        cancelLegacyAlarm(entry.id)
        val alarmId = alarmEntryId(entry)
        if (alarmId != entry.id) cancelAlarmById(entry.id, entry.targetUid)

        if (isPastCourseEnd(entry, triggerAtMillis)) {
            AppLog.d(TAG) { "Not scheduling reminder for entry ${entry.id}: past end date ${entry.endDate}" }
            cancelAlarmById(alarmId, entry.targetUid)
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
        if (setWakeAlarm(alarmManager, triggerAtMillis, pending, entry.id)) {
            AppLog.d(TAG) { "Scheduled reminder for entry ${entry.id} at $triggerAtMillis" }
        }
    }

    private fun setWakeAlarm(
        alarmManager: AlarmManager,
        triggerAtMillis: Long,
        pending: PendingIntent,
        entryId: Long
    ): Boolean {
        val armed = !deletionGuard.running.value
        if (armed) armWakeAlarm(alarmManager, triggerAtMillis, pending, entryId)
        else AppLog.i(TAG) { "Not arming entry $entryId: the account is being deleted" }
        return armed
    }

    private fun armWakeAlarm(alarmManager: AlarmManager, triggerAtMillis: Long, pending: PendingIntent, entryId: Long) {
        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        ExactAlarmGrant.record(context, exactAllowed)
        if (!exactAllowed) {
            AppLog.w(TAG, "Exact alarms not permitted, using inexact") { "entry $entryId" }
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
            return
        }
        try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
        } catch (e: SecurityException) {
            AppLog.w(TAG, "Exact alarm denied, using inexact", e) { "entry $entryId" }
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
        }
    }

    override fun cancelReminder(entryId: Long, targetUid: String?) {
        try {
            val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            notifManager.cancel(MedicationReminderIdentity.id(targetUid, entryId, MedicationReminderIdentity.Purpose.NOTIFICATION))
        } catch (e: Exception) {
            AppLog.w(TAG, "Failed to dismiss a notification", e) { "entry $entryId" }
        }

        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        cancelLegacyAlarm(entryId)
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

    override fun cancelReminder(entry: MedicationEntry) {
        val alarmId = alarmEntryId(entry)
        cancelReminder(alarmId, entry.targetUid)
        if (alarmId != entry.id) cancelReminder(entry.id, entry.targetUid)
    }

    override fun cancelDeletedReminder(entryId: Long, targetUid: String?) {
        cancelReminder(entryId, targetUid)
        ReminderFireLog.forget(context, targetUid, entryId)
    }

    override fun cancelDeletedReminder(entry: MedicationEntry) {
        val alarmId = alarmEntryId(entry)
        cancelDeletedReminder(alarmId, entry.targetUid)
        if (alarmId != entry.id) cancelDeletedReminder(entry.id, entry.targetUid)
    }

    override fun cancelRemovedPersonReminders(targetUid: String, entryIds: Set<Long>) {
        entryIds.forEach { cancelReminder(it, targetUid) }
        ReminderFireLog.forgetPerson(context, targetUid)
    }

    override fun forgetAllReminders() = ReminderFireLog.clear(context)

    override suspend fun removePersonWithReminders(targetUid: String, removeRows: suspend () -> Unit): Unit = replanLock.withLock {
        val ids = medications.getAllMedicationEntriesTarget(targetUid).flatMapTo(mutableSetOf()) { listOfNotNull(it.id, it.remoteId) }
        cancelRemovedPersonReminders(targetUid, ids)
        removeRows()
    }

    private fun cancelSnooze(entry: MedicationEntry) {
        val alarmId = alarmEntryId(entry)
        cancelSnoozeReminder(alarmId, entry.targetUid)
        if (alarmId != entry.id) cancelSnoozeReminder(entry.id, entry.targetUid)
    }

    private fun cancelAlarm(entry: MedicationEntry) {
        val alarmId = alarmEntryId(entry)
        cancelAlarmById(alarmId, entry.targetUid)
        if (alarmId != entry.id) cancelAlarmById(entry.id, entry.targetUid)
    }

    private fun cancelAlarmById(entryId: Long, targetUid: String?) {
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

    private fun cancelLegacyAlarm(entryId: Long) {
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

    fun cancelSnoozeReminder(entryId: Long, targetUid: String?) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = PendingIntent.getBroadcast(
            context,
            MedicationReminderIdentity.id(targetUid, entryId, MedicationReminderIdentity.Purpose.SNOOZE),
            Intent(context, MedicationReminderReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) alarmManager.cancel(pending)
    }

    internal fun snoozeReminder(shown: ReminderPayload): Boolean {
        val now = nowMillis()
        val doseDay = shown.doseDay ?: tallinnDate(now)
        val trigger = snoozeTrigger(now, doseDay, shown.snoozeCount)
        if (trigger == null) {
            AppLog.d(TAG) { "Not snoozing entry ${shown.entryId}: snooze ${shown.snoozeCount} of $MAX_SNOOZES on $doseDay" }
            return false
        }
        val snooze = shown.copy(isSnooze = true, triggerMillis = trigger, doseDay = doseDay, snoozeCount = shown.snoozeCount + 1)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, MedicationReminderReceiver::class.java).putReminderPayload(snooze)
        val pending = PendingIntent.getBroadcast(
            context,
            MedicationReminderIdentity.id(shown.targetUid, shown.entryId, MedicationReminderIdentity.Purpose.SNOOZE),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val armed = setWakeAlarm(alarmManager, trigger, pending, shown.entryId)
        if (armed) AppLog.d(TAG) { "Snoozed reminder for entry ${shown.entryId} for $SNOOZE_MINUTES mins (${snooze.snoozeCount} of $MAX_SNOOZES)" }
        return armed
    }

    override fun cancelAndScheduleNext(
        entry: MedicationEntry,
        medicationName: String,
        personName: String?,
        isCustom: Boolean
    ) {
        cancelReminder(entry)

        val reminderTime = MedicationReminderTime.parseOrNull(
            MedicationReminderTime.normalize(entry.reminderTime)
        ) ?: DEFAULT_REMINDER_TIME

        val todayTrigger = clock.nowInstant().atZone(DateUtils.APP_ZONE).toLocalDate()
            .atTime(reminderTime)
            .atZone(DateUtils.APP_ZONE)
            .toInstant()
            .toEpochMilli()

        scheduleNextReminder(entry, medicationName, todayTrigger, personName, isCustom)
    }

    override fun rescheduleAllReminders() {
        scope.launch {
            try {
                rescheduleAllRemindersGated()
            } catch (e: CancellationException) {
                ensureActive()
                AppLog.w(TAG, "rescheduleAllReminders failed", e)
            } catch (e: Exception) {
                AppLog.w(TAG, "rescheduleAllReminders failed", e)
            }
        }
    }

    internal suspend fun rescheduleAllRemindersGated(
        open: (Context) -> Any? = { DatabaseUpdateNotice.openOrNotify(it) }
    ): Boolean {
        if (deletionGuard.running.value || open(context) == null) return false
        rescheduleAllRemindersAndAwait()
        return true
    }

    override suspend fun replanAllReminders(): Boolean = rescheduleAllRemindersGated()

    suspend fun rescheduleAllRemindersAndAwait(): Unit = replanLock.withLock {
        val deletions = deletionGuard.since()
        val entries = medications.getActiveMedicationEntries(DateUtils.today(clock))
        val records = medications.getAllMedicationsUnfilteredOnce().associateBy { it.id }
        val enabledEntries = entries.filter { it.reminderEnabled && it.targetUid?.let(personCache::removedDependentHeldSince) == null }

        AppLog.d(TAG) { "Boot/Update: found ${entries.size} entries total, ${enabledEntries.size} with reminders" }

        enabledEntries.forEach { entry ->
            if (!deletions.isClear()) return@withLock
            if (entry.targetUid?.let(personCache::removedDependentHeldSince) != null) return@forEach
            val record = records[entry.medicationId]
            val personName = personCache.getPersonName(entry.targetUid)
            scheduleReminder(entry, record?.name ?: "", personName, isCustom = record?.isCustom == true)
        }
        AppLog.i(TAG) { "Re-scheduled ${enabledEntries.size} reminders after Room lookup" }
    }

    companion object {
        private const val TAG = "MedReminderScheduler"

        private val DEFAULT_REMINDER_TIME: LocalTime = LocalTime.of(8, 0)

        fun alarmEntryId(entry: MedicationEntry): Long = entry.remoteId ?: entry.id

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

        internal fun nextValidOccurrence(entry: MedicationEntry, notBeforeMillis: Long): Long? =
            entry.dayKeyedBounds()?.let { (_, end) -> nextOccurrenceUntil(entry, end, notBeforeMillis) }

        private fun nextOccurrenceUntil(entry: MedicationEntry, end: String?, notBeforeMillis: Long): Long? {
            val reminderTime = (MedicationReminderTime.parseOrNull(
                MedicationReminderTime.normalize(entry.reminderTime)
            ) ?: DEFAULT_REMINDER_TIME).withSecond(0).withNano(0)

            var date = Instant.ofEpochMilli(notBeforeMillis).atZone(DateUtils.APP_ZONE).toLocalDate()
            while (true) {
                val iso = date.toString()
                if (end != null && iso > end) return null
                val at = date.atTime(reminderTime).atZone(DateUtils.APP_ZONE).toInstant().toEpochMilli()
                if (at >= notBeforeMillis && isValidOccurrenceDate(entry, iso)) return at
                date = date.plusDays(1)
            }
        }

        internal fun isValidOccurrenceDate(entry: MedicationEntry, dateIso: String): Boolean =
            entry.isActiveOnDate(dateIso)

        private fun isPastCourseEnd(entry: MedicationEntry, triggerAtMillis: Long): Boolean {
            val endDate = entry.endDate ?: return false
            return try {
                val endOfLastDay = LocalDate.parse(endDate)
                    .atTime(LocalTime.MAX)
                    .atZone(DateUtils.APP_ZONE)
                triggerAtMillis > endOfLastDay.toInstant().toEpochMilli()
            } catch (_: DateTimeException) {
                false
            }
        }

        const val MAX_SNOOZES = 3
        const val SNOOZE_MINUTES = 20L

        internal fun snoozeTrigger(nowMillis: Long, doseDay: String, snoozesSoFar: Int): Long? {
            if (snoozesSoFar >= MAX_SNOOZES) return null
            val trigger = nowMillis + TimeUnit.MINUTES.toMillis(SNOOZE_MINUTES)
            return trigger.takeIf { tallinnDate(it) == doseDay }
        }

        internal fun tallinnDate(millis: Long): String =
            Instant.ofEpochMilli(millis).atZone(DateUtils.APP_ZONE).toLocalDate().toString()

        private const val SCHEDULE_BUFFER_MS = 60_000L
        private val MISSED_REMINDER_GRACE_MS = TimeUnit.HOURS.toMillis(1)
    }
}
