package ee.nano.notification

import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.sync.SyncService
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MedicationReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TAKEN     -> handleTaken(context, intent)
            ACTION_DISMISSED -> handleDismissed(context, intent)
            else             -> handleAlarm(context, intent)
        }
    }

    private fun handleAlarm(context: Context, intent: Intent) {
        val entryId = intent.getLongExtra(EXTRA_ENTRY_ID, -1L)
        if (entryId < 0) return

        val pendingResult = goAsync()
        val scope = CoroutineScope(Dispatchers.IO)
        scope.launch {
            try {
                val db = DiaryDatabase.getInstance(context)
                val dao = db.diaryDao()
                val today = ee.nano.util.DateUtils.today()

                val entry = dao.getMedicationEntry(entryId)
                val targetUid = entry?.targetUid
                val takenLog = dao.getMedicationTakenLogForDate(entryId, today, targetUid)

                if (takenLog != null) {
                    Log.d(TAG, "Medication $entryId already taken today ($today), skipping notification.")
                    if (!intent.getBooleanExtra(EXTRA_IS_SNOOZE, false)) {
                        val triggerMs = intent.getLongExtra(EXTRA_TRIGGER_MS, System.currentTimeMillis())
                        val medName = intent.getStringExtra(EXTRA_MED_NAME) ?: ""
                        val targetName = intent.getStringExtra(EXTRA_TARGET_NAME)
                        if (entry != null) {
                            MedicationReminderScheduler.scheduleNextReminder(context, entry, medName, triggerMs, targetName)
                        }
                    }
                    return@launch
                }

                if (entry != null && !entry.isActiveOnDate(today) && !intent.getBooleanExtra(EXTRA_IS_SNOOZE, false)) {
                    Log.d(TAG, "Medication $entryId not active on $today, skipping notification.")
                    return@launch
                }

                val lang = if (context.resources.configuration.locales[0].language == "en") AppLanguage.EN else AppLanguage.ET
                val medName = intent.getStringExtra(EXTRA_MED_NAME) ?: AppStrings.get("notif.med_default_name", lang)
                val notes = intent.getStringExtra(EXTRA_NOTES) ?: ""
                val triggerMs = intent.getLongExtra(EXTRA_TRIGGER_MS, System.currentTimeMillis())
                val targetName = intent.getStringExtra(EXTRA_TARGET_NAME)
                val isSnooze = intent.getBooleanExtra(EXTRA_IS_SNOOZE, false)

                val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                ensureChannel(notifManager, lang)

                val takenIntent = Intent(context, MedicationReminderReceiver::class.java).apply {
                    action = ACTION_TAKEN
                    putExtra(EXTRA_ENTRY_ID, entryId)
                    putExtra(EXTRA_TARGET_UID, targetUid)
                }
                val takenPending = PendingIntent.getBroadcast(
                    context,
                    (entryId + 10_000).toInt(),
                    takenIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val dismissIntent = Intent(context, MedicationReminderReceiver::class.java).apply {
                    action = ACTION_DISMISSED
                    putExtra(EXTRA_ENTRY_ID, entryId)
                    putExtra(EXTRA_MED_NAME, medName)
                    putExtra(EXTRA_NOTES, notes)
                    putExtra(EXTRA_TARGET_UID, targetUid)
                    putExtra(EXTRA_TARGET_NAME, targetName)
                }
                val dismissPending = PendingIntent.getBroadcast(
                    context,
                    (entryId + 20_000).toInt(),
                    dismissIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val appLaunchPending = context.packageManager
                    .getLaunchIntentForPackage(context.packageName)
                    ?.apply {
                        putExtra(EXTRA_GOTO_DIARY_MED, true)
                        putExtra(EXTRA_TARGET_UID, targetUid)
                        putExtra(EXTRA_ENTRY_ID, entryId)
                        addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    ?.let { launchIntent ->
                        PendingIntent.getActivity(
                            context, entryId.toInt(), launchIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    }

                val bodyText = notes.ifBlank { ee.nano.util.AppStrings.get("notif.med_body_default", lang) }
                val displayMedName = ee.nano.util.AppStrings.translateMedicationName(medName, lang)

                val titleText = if (targetName != null) {
                    "$targetName: $displayMedName"
                } else {
                    displayMedName
                }

                val notification = androidx.core.app.NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_popup_reminder)
                    .setContentTitle(titleText)
                    .setContentText(bodyText)
                    .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(bodyText))
                    .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
                    .setCategory(androidx.core.app.NotificationCompat.CATEGORY_REMINDER)
                    .setVisibility(androidx.core.app.NotificationCompat.VISIBILITY_PUBLIC)
                    .setDefaults(androidx.core.app.NotificationCompat.DEFAULT_ALL)
                    .setAutoCancel(true)
                    .setDeleteIntent(dismissPending)
                    .apply { if (appLaunchPending != null) setContentIntent(appLaunchPending) }
                    .addAction(
                        android.R.drawable.checkbox_on_background,
                        ee.nano.util.AppStrings.get("notif.med_taken_btn", lang),
                        takenPending
                    )
                    .build()

                notifManager.notify(entryId.toInt(), notification)
                Log.d(TAG, "Notification shown for entry $entryId (isSnooze=$isSnooze)")

                if (!isSnooze) {
                    val reminderTypeStr = intent.getStringExtra(EXTRA_REMINDER_TYPE)
                    val reminderTime = intent.getStringExtra(EXTRA_REMINDER_TIME) ?: "08:00"
                    val intervalDays = intent.getIntExtra(EXTRA_INTERVAL_DAYS, 1)
                    val weekdays = intent.getStringExtra(EXTRA_WEEKDAYS) ?: ""
                    val medicationId = intent.getLongExtra(EXTRA_MEDICATION_ID, -1L)

                    if (reminderTypeStr != null && medicationId >= 0) {
                        val type = ee.nano.domain.enum.ReminderType.valueOf(reminderTypeStr)
                        val entryForNext = MedicationEntry(
                            id = entryId,
                            medicationId = medicationId,
                            startDate = "",
                            reminderEnabled = true,
                            reminderTime = reminderTime,
                            reminderIntervalDays = intervalDays,
                            reminderType = type,
                            reminderWeekdays = weekdays,
                            targetUid = targetUid,
                            notes = notes
                        )
                        MedicationReminderScheduler.scheduleNextReminder(context, entryForNext, medName, triggerMs, targetName)
                    } else {
                        if (entry != null) {
                            val records = dao.getAllMedicationsUnfilteredOnce().associateBy { it.id }
                            val name = records[entry.medicationId]?.name ?: medName
                            MedicationReminderScheduler.scheduleNextReminder(context, entry, name, triggerMs, targetName)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "handleAlarm failed: ${e.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun handleDismissed(context: Context, intent: Intent) {
        val entryId    = intent.getLongExtra(EXTRA_ENTRY_ID, -1L)
        val medName    = intent.getStringExtra(EXTRA_MED_NAME) ?: ""
        val notes      = intent.getStringExtra(EXTRA_NOTES) ?: ""
        val targetUid  = intent.getStringExtra(EXTRA_TARGET_UID)
        val targetName = intent.getStringExtra(EXTRA_TARGET_NAME)
        if (entryId < 0) return

        MedicationReminderScheduler.snoozeReminder(context, entryId, medName, notes, targetUid, targetName, minutes = 20)
    }

    private fun handleTaken(context: Context, intent: Intent) {
        val entryId   = intent.getLongExtra(EXTRA_ENTRY_ID, -1L)
        val targetUid = intent.getStringExtra(EXTRA_TARGET_UID)
        if (entryId < 0) return

        val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notifManager.cancel(entryId.toInt())

        MedicationReminderScheduler.cancelReminder(context, entryId)

        val scope = CoroutineScope(Dispatchers.IO)
        scope.launch {
            try {
                val db    = DiaryDatabase.getInstance(context)
                val dao   = db.diaryDao()
                val today = java.util.Calendar.getInstance().let { c ->
                    "%04d-%02d-%02d".format(
                        c.get(java.util.Calendar.YEAR),
                        c.get(java.util.Calendar.MONTH) + 1,
                        c.get(java.util.Calendar.DAY_OF_MONTH)
                    )
                }

                val entry = dao.getMedicationEntry(entryId)
                val targetUid = entry?.targetUid
                val existing = dao.getMedicationTakenLogForDate(entryId, today, targetUid)
                var logId = existing?.id ?: 0L
                if (existing == null) {
                    val log = MedicationTakenLog(medicationEntryId = entryId, date = today, takenByUid = targetUid)
                    logId = dao.insertMedicationTakenLog(log)
                    Log.d(TAG, "Marked entry $entryId as taken for $today (local)")
                }

                if (entry != null && entry.startDate == entry.endDate) {
                    dao.updateMedicationStatus(entryId, ee.nano.domain.enum.MedicationStatus.COMPLETED)
                    Log.d(TAG, "Single-day medication $entryId marked as COMPLETED")
                }

                try {
                    val profileStore = UserProfileStore(context)
                    val syncService = SyncService(context, CoroutineScope(Dispatchers.IO), profileStore, dao)
                    val currentUid  = syncService.currentUid.value
                    if (currentUid != null) {
                        val log = MedicationTakenLog(
                            id                = logId,
                            medicationEntryId = entryId,
                            date              = today,
                            takenByUid        = currentUid
                        )
                        syncService.uploadMedicationTakenLog(targetUid ?: currentUid, log)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Firestore sync after notification failed: ${e.message}")
                }

            } catch (e: Exception) {
                Log.w(TAG, "handleTaken failed: ${e.message}")
            }
        }
    }

    private fun ensureChannel(manager: NotificationManager, lang: AppLanguage = AppLanguage.ET) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        AppStrings.get("notif.med_channel_name", lang),
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = AppStrings.get("notif.med_channel_desc", lang)
                        enableLights(true)
                        enableVibration(true)
                        lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                    }
                )
            }
        }
    }

    companion object {
        private const val TAG = "MedReminderReceiver"

        const val CHANNEL_ID      = "medication_reminders"
        const val ACTION_TAKEN    = "ee.nano.MEDICATION_TAKEN"
        const val ACTION_DISMISSED = "ee.nano.MEDICATION_DISMISSED"

        const val EXTRA_ENTRY_ID   = "entryId"
        const val EXTRA_MED_NAME   = "medicationName"
        const val EXTRA_NOTES      = "notes"
        const val EXTRA_TRIGGER_MS = "triggerMs"
        const val EXTRA_TARGET_UID = "targetUid"
        const val EXTRA_TARGET_NAME = "targetName"
        const val EXTRA_IS_SNOOZE   = "isSnooze"
        const val EXTRA_GOTO_DIARY_MED = "gotoDiaryMed"
        
        const val EXTRA_REMINDER_TYPE = "reminderType"
        const val EXTRA_REMINDER_TIME = "reminderTime"
        const val EXTRA_INTERVAL_DAYS = "intervalDays"
        const val EXTRA_WEEKDAYS      = "weekdays"
        const val EXTRA_MEDICATION_ID = "medicationId"
    }
}
