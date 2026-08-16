package ee.nano.notification

import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.UserProfileStore
import ee.nano.app.OieApp
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.medicationTakenFactId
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
import kotlinx.coroutines.withTimeout

class MedicationReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TAKEN     -> handleTaken(context, intent)
            ACTION_DISMISSED -> handleDismissed(context, intent)
            else             -> handleAlarm(context, intent)
        }
    }

    private fun handleAlarm(context: Context, intent: Intent) {
        val payload = ReminderPayload.from(intent) ?: return

        val pendingResult = goAsync()
        val scope = CoroutineScope(Dispatchers.IO)
        scope.launch {
            try {
                val today = ee.nano.util.DateUtils.today()
                val validation = validateLocally(context, payload, today)
                val decision = decideReminderDelivery(validation, payload.isSnooze, today)

                if (decision.advanceRecurrence) {
                    try {
                        val validatedEntry = (validation as? ReminderValidation.Available)?.entry
                        val schedulingEntry = validatedEntry?.copy(
                            id = payload.entryId,
                            targetUid = payload.targetUid,
                            remoteId = payload.remoteId
                        )
                            ?: payload.toMedicationEntry(today)
                        MedicationReminderScheduler.scheduleNextReminder(
                            context,
                            schedulingEntry,
                            payload.medicationName,
                            payload.triggerMillis,
                            payload.targetName
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to advance reminder ${payload.entryId}: ${e.message}")
                    }
                }

                if (decision.displayNotification) {
                    if (hasNotificationPermission(context)) {
                        showNotification(context, payload)
                    } else {
                        Log.i(TAG, "Notification suppressed: permission missing for entry ${payload.entryId}")
                    }
                } else {
                    Log.d(TAG, "Suppressed reminder ${payload.entryId}; advance=${decision.advanceRecurrence}")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to display reminder ${payload.entryId}: ${e.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun validateLocally(
        context: Context,
        payload: ReminderPayload,
        today: String
    ): ReminderValidation = try {
        val dao = DiaryDatabase.getInstance(context).diaryDao()
        val localEntry = if (payload.remoteId != null) {
            dao.getMedicationEntryByRemoteIdAndTarget(payload.remoteId, payload.targetUid)
        } else {
            dao.getMedicationEntry(payload.entryId)
                ?.takeIf { sameTarget(it.targetUid, payload.targetUid) }
        }
        val taken = localEntry?.let {
            dao.getMedicationTakenLogForDate(it.id, today, payload.targetUid) != null
        } ?: false
        ReminderValidation.Available(localEntry, taken)
    } catch (e: Exception) {
        Log.w(TAG, "Local validation unavailable for ${payload.entryId}; delivering payload: ${e.message}")
        ReminderValidation.Unavailable
    }

    private fun showNotification(context: Context, payload: ReminderPayload) {
        val lang = if (context.resources.configuration.locales[0].language == "en") AppLanguage.EN else AppLanguage.ET
        val medName = payload.medicationName.ifBlank { AppStrings.get("notif.med_default_name", lang) }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel(manager, lang)

        val takenPending = PendingIntent.getBroadcast(
            context,
            MedicationReminderIdentity.id(payload.targetUid, payload.entryId, MedicationReminderIdentity.Purpose.TAKEN_ACTION),
            Intent(context, MedicationReminderReceiver::class.java).apply {
                action = ACTION_TAKEN
                putExtra(EXTRA_ENTRY_ID, payload.entryId)
                putExtra(EXTRA_TARGET_UID, payload.targetUid)
                payload.remoteId?.let { putExtra(EXTRA_REMOTE_ID, it) }
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val dismissPending = PendingIntent.getBroadcast(
            context,
            MedicationReminderIdentity.id(payload.targetUid, payload.entryId, MedicationReminderIdentity.Purpose.DISMISS_ACTION),
            Intent(context, MedicationReminderReceiver::class.java).apply {
                action = ACTION_DISMISSED
                putExtra(EXTRA_ENTRY_ID, payload.entryId)
                putExtra(EXTRA_MED_NAME, medName)
                putExtra(EXTRA_NOTES, payload.notes)
                putExtra(EXTRA_TARGET_UID, payload.targetUid)
                putExtra(EXTRA_TARGET_NAME, payload.targetName)
                payload.remoteId?.let { putExtra(EXTRA_REMOTE_ID, it) }
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val appLaunchPending = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.apply {
                putExtra(EXTRA_GOTO_DIARY_MED, true)
                putExtra(EXTRA_TARGET_UID, payload.targetUid)
                putExtra(EXTRA_ENTRY_ID, payload.entryId)
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                Log.d(TAG, "Configuring launch intent: targetUid=${payload.targetUid}, entryId=${payload.entryId}")
            }
            ?.let {
                PendingIntent.getActivity(
                    context,
                    MedicationReminderIdentity.id(payload.targetUid, payload.entryId, MedicationReminderIdentity.Purpose.CONTENT_ACTION),
                    it,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

        val body = payload.notes.ifBlank { AppStrings.get("notif.med_body_default", lang) }
        val displayName = AppStrings.translateMedicationName(medName, lang)
        val title = payload.targetName?.let { "$it: $displayName" } ?: displayName
        val notification = androidx.core.app.NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
            .setCategory(androidx.core.app.NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(androidx.core.app.NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(androidx.core.app.NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setDeleteIntent(dismissPending)
            .apply { if (appLaunchPending != null) setContentIntent(appLaunchPending) }
            .addAction(android.R.drawable.checkbox_on_background, AppStrings.get("notif.med_taken_btn", lang), takenPending)
            .build()

        manager.notify(
            MedicationReminderIdentity.id(payload.targetUid, payload.entryId, MedicationReminderIdentity.Purpose.NOTIFICATION),
            notification
        )
        Log.d(TAG, "Notification shown for entry ${payload.entryId} (isSnooze=${payload.isSnooze})")
    }

    private fun handleDismissed(context: Context, intent: Intent) {
        val entryId    = intent.getLongExtra(EXTRA_ENTRY_ID, -1L)
        val medName    = intent.getStringExtra(EXTRA_MED_NAME) ?: ""
        val notes      = intent.getStringExtra(EXTRA_NOTES) ?: ""
        val targetUid  = intent.getStringExtra(EXTRA_TARGET_UID)
        val targetName = intent.getStringExtra(EXTRA_TARGET_NAME)
        if (entryId < 0) return

        val remoteId = intent.takeIf { it.hasExtra(EXTRA_REMOTE_ID) }
            ?.getLongExtra(EXTRA_REMOTE_ID, -1L)
            ?.takeIf { it >= 0L }
        MedicationReminderScheduler.snoozeReminder(
            context,
            entryId,
            medName,
            notes,
            targetUid,
            targetName,
            remoteId,
            minutes = 20
        )
    }

    private fun handleTaken(context: Context, intent: Intent) {
        val entryId   = intent.getLongExtra(EXTRA_ENTRY_ID, -1L)
        val targetUid = intent.getStringExtra(EXTRA_TARGET_UID)
        val remoteId = intent.takeIf { it.hasExtra(EXTRA_REMOTE_ID) }
            ?.getLongExtra(EXTRA_REMOTE_ID, -1L)
            ?.takeIf { it >= 0L }
        if (entryId < 0) return

        val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notifManager.cancel(
            MedicationReminderIdentity.id(targetUid, entryId, MedicationReminderIdentity.Purpose.NOTIFICATION)
        )

        MedicationReminderScheduler.cancelSnoozeReminder(context, entryId, targetUid)

        val pendingResult = goAsync()
        val scope = CoroutineScope(Dispatchers.IO)
        scope.launch {
            completeTakenAction(
                work = {
                val db    = DiaryDatabase.getInstance(context)
                val dao   = db.diaryDao()
                val today = ee.nano.util.DateUtils.today()
                val syncService = (context.applicationContext as? OieApp)?.syncService

                val trustedEntry = if (remoteId != null) {
                    dao.getMedicationEntryByRemoteIdAndTarget(remoteId, targetUid)
                } else {
                    dao.getMedicationEntry(entryId)
                        ?.takeIf { sameTarget(it.targetUid, targetUid) }
                }
                val existing = trustedEntry?.let {
                    dao.getMedicationTakenLogForDate(it.id, today, targetUid)
                }
                if (existing == null && trustedEntry != null) {
                    val log = MedicationTakenLog(
                        medicationEntryId = trustedEntry.id,
                        date = today,
                        takenByUid = syncService?.currentUid?.value
                            ?: UserProfileStore(context).get().firebaseUid
                    )
                    dao.insertMedicationTakenLog(log)
                    Log.d(TAG, "Marked entry ${trustedEntry.id} as taken for $today (local)")
                }

                if (trustedEntry != null && trustedEntry.startDate == trustedEntry.endDate) {
                    dao.updateMedicationStatus(trustedEntry.id, ee.nano.domain.enum.MedicationStatus.COMPLETED)
                    Log.d(TAG, "Single-day medication ${trustedEntry.id} marked as COMPLETED")
                }

                try {
                    if (syncService != null) {
                        val canonicalEntryId = trustedEntry?.remoteId ?: remoteId ?: entryId
                        withTimeout(8_000L) {
                            val currentUid = syncService.awaitCurrentUid()
                                ?: error("Initialized user session unavailable")
                            val log = MedicationTakenLog(
                                id                = medicationTakenFactId(canonicalEntryId, today),
                                medicationEntryId = canonicalEntryId,
                                date              = today,
                                takenByUid        = currentUid
                            )
                            syncService.uploadMedicationTakenLogAwait(targetUid ?: currentUid, log)
                        }
                    } else {
                        Log.w(TAG, "Firestore sync skipped: initialized sync service unavailable")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Firestore sync after notification failed: ${e.message}")
                }

                },
                onFailure = { Log.w(TAG, "handleTaken failed: ${it.message}") },
                finish = pendingResult::finish
            )
        }
    }

    private fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.POST_NOTIFICATIONS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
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
        const val EXTRA_START_DATE    = "startDate"
        const val EXTRA_END_DATE      = "endDate"
        const val EXTRA_REMOTE_ID     = "remoteId"
    }
}

internal suspend fun completeTakenAction(
    work: suspend () -> Unit,
    onFailure: (Throwable) -> Unit,
    finish: () -> Unit
) {
    try {
        work()
    } catch (error: Throwable) {
        onFailure(error)
    } finally {
        finish()
    }
}

internal sealed interface ReminderValidation {
    data object Unavailable : ReminderValidation
    data class Available(val entry: MedicationEntry?, val takenToday: Boolean) : ReminderValidation
}

internal data class ReminderDeliveryDecision(
    val displayNotification: Boolean,
    val advanceRecurrence: Boolean
)

internal fun decideReminderDelivery(
    validation: ReminderValidation,
    isSnooze: Boolean,
    today: String
): ReminderDeliveryDecision {
    if (validation is ReminderValidation.Unavailable) {
        return ReminderDeliveryDecision(displayNotification = true, advanceRecurrence = !isSnooze)
    }
    validation as ReminderValidation.Available
    if (validation.takenToday) {
        return ReminderDeliveryDecision(displayNotification = false, advanceRecurrence = !isSnooze)
    }
    if (isSnooze) return ReminderDeliveryDecision(displayNotification = true, advanceRecurrence = false)

    val entry = validation.entry
        ?: return ReminderDeliveryDecision(displayNotification = true, advanceRecurrence = true)
    if (entry.status == MedicationStatus.COMPLETED) {
        return ReminderDeliveryDecision(displayNotification = false, advanceRecurrence = false)
    }
    if (!MedicationReminderScheduler.isValidOccurrenceDate(entry, today)) {
        val courseEnded = entry.endDate?.let { today > it } == true
        return ReminderDeliveryDecision(displayNotification = false, advanceRecurrence = !courseEnded)
    }
    return ReminderDeliveryDecision(displayNotification = true, advanceRecurrence = true)
}

private fun sameTarget(first: String?, second: String?): Boolean =
    first.orEmpty() == second.orEmpty()

private data class ReminderPayload(
    val entryId: Long,
    val medicationId: Long,
    val medicationName: String,
    val notes: String,
    val triggerMillis: Long,
    val targetUid: String?,
    val targetName: String?,
    val isSnooze: Boolean,
    val reminderType: ReminderType,
    val reminderTime: String,
    val intervalDays: Int,
    val weekdays: String,
    val startDate: String?,
    val endDate: String?,
    val remoteId: Long?
) {
    fun toMedicationEntry(fallbackStartDate: String) = MedicationEntry(
        id = entryId,
        medicationId = medicationId,
        startDate = startDate?.takeIf { it.isNotBlank() } ?: fallbackStartDate,
        endDate = endDate,
        reminderEnabled = true,
        reminderTime = reminderTime,
        reminderIntervalDays = intervalDays,
        reminderType = reminderType,
        reminderWeekdays = weekdays,
        targetUid = targetUid,
        notes = notes,
        remoteId = remoteId
    )

    companion object {
        fun from(intent: Intent): ReminderPayload? {
            val entryId = intent.getLongExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, -1L)
            if (entryId < 0) return null
            val reminderType = intent.getStringExtra(MedicationReminderReceiver.EXTRA_REMINDER_TYPE)
                ?.let { runCatching { ReminderType.valueOf(it) }.getOrNull() }
                ?: ReminderType.DAYS
            return ReminderPayload(
                entryId = entryId,
                medicationId = intent.getLongExtra(MedicationReminderReceiver.EXTRA_MEDICATION_ID, -1L),
                medicationName = intent.getStringExtra(MedicationReminderReceiver.EXTRA_MED_NAME).orEmpty(),
                notes = intent.getStringExtra(MedicationReminderReceiver.EXTRA_NOTES).orEmpty(),
                triggerMillis = intent.getLongExtra(MedicationReminderReceiver.EXTRA_TRIGGER_MS, System.currentTimeMillis()),
                targetUid = intent.getStringExtra(MedicationReminderReceiver.EXTRA_TARGET_UID),
                targetName = intent.getStringExtra(MedicationReminderReceiver.EXTRA_TARGET_NAME),
                isSnooze = intent.getBooleanExtra(MedicationReminderReceiver.EXTRA_IS_SNOOZE, false),
                reminderType = reminderType,
                reminderTime = intent.getStringExtra(MedicationReminderReceiver.EXTRA_REMINDER_TIME) ?: "08:00",
                intervalDays = intent.getIntExtra(MedicationReminderReceiver.EXTRA_INTERVAL_DAYS, 1),
                weekdays = intent.getStringExtra(MedicationReminderReceiver.EXTRA_WEEKDAYS).orEmpty(),
                startDate = intent.getStringExtra(MedicationReminderReceiver.EXTRA_START_DATE),
                endDate = intent.getStringExtra(MedicationReminderReceiver.EXTRA_END_DATE),
                remoteId = intent.takeIf { it.hasExtra(MedicationReminderReceiver.EXTRA_REMOTE_ID) }
                    ?.getLongExtra(MedicationReminderReceiver.EXTRA_REMOTE_ID, -1L)
                    ?.takeIf { it >= 0L }
            )
        }
    }
}
