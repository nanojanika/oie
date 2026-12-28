package ee.nano.notification

import ee.nano.shared.R
import ee.nano.domain.enum.MedicationStatus.COMPLETED
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.model.uploadsStatusChange
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.domain.sync.SyncAuthState
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.sync.AccountDeletionGuard
import ee.nano.sync.isPermissionDenied

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.VisibleForTesting
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import ee.nano.util.NicknameKind
import ee.nano.util.NicknameKind.CHILD
import ee.nano.util.NicknameKind.PERSON
import ee.nano.util.displayNickname
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import ee.nano.util.AppLog
import kotlin.time.Duration.Companion.seconds

@OptIn(DelicateCoroutinesApi::class)
class MedicationReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TAKEN     -> handleTaken(context, intent)
            ACTION_DISMISSED -> handleDismissed(intent)
            else             -> handleAlarm(context, intent)
        }
    }

    private fun handleAlarm(context: Context, intent: Intent) {
        val payload = ReminderPayload.from(intent, ReminderEntryPoint.clock.nowMillis()) ?: return
        val deletions = ReminderEntryPoint.deletionGuard.since()
        if (droppedForAccountDeletion(deletions, TAG, "Reminder ${payload.entryId}")) return

        val scope = ReminderEntryPoint.scope
        val pendingResult = goAsync()
        scope.launch(start = CoroutineStart.ATOMIC) {
            try {
                val today = DateUtils.today(ReminderEntryPoint.clock)
                val doseDay = payload.doseDay ?: today
                val validation = validateLocally(context, payload, today)
                if (droppedForAccountDeletion(deletions, TAG, "Reminder ${payload.entryId}")) return@launch
                if (heldAfterRemoval(ReminderEntryPoint.personCache, payload.targetUid, TAG, "Reminder ${payload.entryId}")) return@launch
                if (!payload.isSnooze) {
                    ReminderFireLog.record(context, payload.targetUid, payload.entryId, payload.triggerMillis)
                }
                val decision = decideReminderDelivery(validation, payload.isSnooze, today, doseDay)

                if (decision.advanceRecurrence) {
                    try {
                        val validatedEntry = (validation as? ReminderValidation.Available)?.entry
                        val schedulingEntry = validatedEntry?.copy(
                            id = payload.entryId,
                            targetUid = payload.targetUid,
                            remoteId = payload.remoteId
                        )
                            ?: payload.toMedicationEntry(today)
                        ReminderEntryPoint.scheduler.scheduleNextReminder(
                            schedulingEntry,
                            payload.medicationName,
                            payload.triggerMillis,
                            payload.targetName,
                            isCustom = payload.isCustom,
                            armedFor = payload.accountUid
                        )
                    } catch (e: Exception) {
                        AppLog.w(TAG, "Failed to advance a reminder", e) { "entry ${payload.entryId}" }
                    }
                }

                if (decision.displayNotification) {
                    if (hasNotificationPermission(context)) {
                        showNotification(context, payload.copy(doseDay = doseDay))
                    } else {
                        AppLog.i(TAG) { "Notification suppressed: permission missing for entry ${payload.entryId}" }
                    }
                } else {
                    AppLog.d(TAG) { "Suppressed reminder ${payload.entryId}; advance=${decision.advanceRecurrence}" }
                }
            } catch (e: CancellationException) {
                ensureActive()
                AppLog.w(TAG, "Failed to display a reminder", e) { "entry ${payload.entryId}" }
            } catch (e: Exception) {
                AppLog.w(TAG, "Failed to display a reminder", e) { "entry ${payload.entryId}" }
            } finally {
                pendingResult.finish()
            }
        }
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal suspend fun validateLocally(
        context: Context,
        payload: ReminderPayload,
        today: String
    ): ReminderValidation = try {
        val medications = DatabaseUpdateNotice.openOrNotify(context)?.let { ReminderEntryPoint.medications }
            ?: return ReminderValidation.Unavailable
        val localEntry = medications.getMedicationEntryByFlexibleId(
            payload.remoteId ?: payload.entryId,
            payload.targetUid
        ) ?: medications.findCourseByMatch(
            ReminderCourseRef(
                payload.entryId,
                payload.remoteId,
                payload.medicationId,
                payload.startDate,
                medicationName = payload.medicationName,
                isCustom = payload.isCustom
            ),
            payload.targetUid
        )
        val taken = localEntry?.let {
            medications.getMedicationTakenLogForDate(it.id, today, payload.targetUid) != null
        } ?: false
        val personRemoved = localEntry == null && payload.targetUid != null &&
            ReminderEntryPoint.personCache.getPersonType(payload.targetUid) == null
        if (personRemoved) ReminderValidation.PersonRemoved else ReminderValidation.Available(localEntry, taken)
    } catch (e: Exception) {
        if (e is CancellationException) currentCoroutineContext().ensureActive()
        AppLog.w(TAG, "Local validation unavailable; delivering the payload", e) { "entry ${payload.entryId}" }
        ReminderValidation.Unavailable
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal fun showNotification(context: Context, payload: ReminderPayload) {
        val lang = reminderLanguage()
        val medName = payload.medicationName.ifBlank { AppStrings.get("notif.med_default_name", lang) }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        NotificationChannels.ensureMedication(context, lang, renameExisting = false)

        val takenPending = PendingIntent.getBroadcast(
            context,
            MedicationReminderIdentity.id(payload.targetUid, payload.entryId, MedicationReminderIdentity.Purpose.TAKEN_ACTION),
            Intent(context, MedicationReminderReceiver::class.java).apply {
                action = ACTION_TAKEN
                putExtra(EXTRA_ENTRY_ID, payload.entryId)
                putExtra(EXTRA_TARGET_UID, payload.targetUid)
                payload.remoteId?.let { putExtra(EXTRA_REMOTE_ID, it) }
                putExtra(EXTRA_MEDICATION_ID, payload.medicationId)
                payload.startDate?.let { putExtra(EXTRA_START_DATE, it) }
                payload.doseDay?.let { putExtra(EXTRA_DOSE_DAY, it) }
                putExtra(EXTRA_MED_NAME, payload.medicationName)
                putExtra(EXTRA_IS_CUSTOM, payload.isCustom)
                putExtra(EXTRA_ACCOUNT_UID, TakenActionSync.shownFor(payload.accountUid))
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val dismissPending = PendingIntent.getBroadcast(
            context,
            MedicationReminderIdentity.id(payload.targetUid, payload.entryId, MedicationReminderIdentity.Purpose.DISMISS_ACTION),
            Intent(context, MedicationReminderReceiver::class.java).apply {
                action = ACTION_DISMISSED
                putReminderPayload(payload)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val appLaunchPending = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.apply {
                putExtra(EXTRA_GOTO_DIARY_MED, true)
                putExtra(EXTRA_TARGET_UID, payload.targetUid)
                putExtra(EXTRA_ENTRY_ID, payload.entryId)
                putExtra(EXTRA_ENTRY_ID_IS_REMOTE, payload.remoteId != null && payload.remoteId == payload.entryId)
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                AppLog.d(TAG) { "Configuring launch intent: targetUid=${payload.targetUid}, entryId=${payload.entryId}" }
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
        val displayName = AppStrings.translateMedicationName(medName, lang, payload.isCustom)
        val personType = payload.targetUid?.let { ReminderEntryPoint.personCache.getPersonType(it) }
        val personName = reminderPersonName(payload.targetUid, payload.targetName, personType, lang)
        val title = personName?.takeIf { it.isNotBlank() }?.let { "$it: $displayName" } ?: displayName
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(lockScreenVersion(context, lang))
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setDeleteIntent(dismissPending)
            .apply { if (appLaunchPending != null) setContentIntent(appLaunchPending) }
            .addAction(R.drawable.ic_notification_taken, AppStrings.get("notif.med_taken_btn", lang), takenPending)
            .build()

        manager.notify(
            MedicationReminderIdentity.id(payload.targetUid, payload.entryId, MedicationReminderIdentity.Purpose.NOTIFICATION),
            notification
        )
        AppLog.d(TAG) { "Notification shown for entry ${payload.entryId} (isSnooze=${payload.isSnooze})" }
    }

    private fun lockScreenVersion(context: Context, lang: AppLanguage) =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(AppStrings.get("notif.med_public_title", lang))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

    private fun handleDismissed(intent: Intent) {
        val shown = ReminderPayload.from(intent, ReminderEntryPoint.clock.nowMillis()) ?: return
        val legacyDoseDay = intent.takeIf { shown.doseDay == null && it.hasExtra(EXTRA_TRIGGER_MS) }
            ?.let { MedicationReminderScheduler.tallinnDate(shown.triggerMillis) }
        ReminderEntryPoint.scheduler.snoozeReminder(shown.copy(doseDay = shown.doseDay ?: legacyDoseDay))
    }

    private fun handleTaken(context: Context, intent: Intent) {
        val entryId = intent.getLongExtra(EXTRA_ENTRY_ID, -1L)
        val targetUid = intent.getStringExtra(EXTRA_TARGET_UID)
        val doseDay = intent.getStringExtra(EXTRA_DOSE_DAY)
        val remoteId = intent.takeIf { it.hasExtra(EXTRA_REMOTE_ID) }
            ?.getLongExtra(EXTRA_REMOTE_ID, -1L)
            ?.takeIf { it >= 0L }
        if (entryId < 0) return
        val course = ReminderCourseRef(
            entryId,
            remoteId,
            intent.getLongExtra(EXTRA_MEDICATION_ID, -1L),
            intent.getStringExtra(EXTRA_START_DATE),
            medicationName = intent.getStringExtra(EXTRA_MED_NAME).orEmpty(),
            isCustom = intent.getBooleanExtra(EXTRA_IS_CUSTOM, false)
        )

        val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notifManager.cancel(
            MedicationReminderIdentity.id(targetUid, entryId, MedicationReminderIdentity.Purpose.NOTIFICATION)
        )

        ReminderEntryPoint.scheduler.cancelSnoozeReminder(entryId, targetUid)

        val deletions = ReminderEntryPoint.deletionGuard.since()
        if (droppedForAccountDeletion(deletions, TAG, "Taken action for $entryId")) return

        val scope = ReminderEntryPoint.scope
        val pendingResult = goAsync()
        scope.launch(start = CoroutineStart.ATOMIC) {
            completeTakenAction(
                work = {
                    recordReminderTaken(
                        context = context,
                        course = course,
                        targetUid = targetUid,
                        doseDay = doseDay ?: DateUtils.today(ReminderEntryPoint.clock),
                        sync = TakenActionSync(
                            ReminderSyncRoles.auth,
                            ReminderSyncRoles.linkedChildren,
                            ReminderSyncRoles.medicationWrites,
                            ReminderSyncRoles.remoteDeletes,
                            deletions,
                            shownForUid = intent.getStringExtra(EXTRA_ACCOUNT_UID)
                        )
                    )
                },
                onFailure = { AppLog.w(TAG, "handleTaken failed", it) },
                finish = pendingResult::finish
            )
        }
    }

    private fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        private const val TAG = "MedReminderReceiver"

        const val CHANNEL_ID      = "medication_reminders"
        const val ACTION_TAKEN    = "ee.nano.MEDICATION_TAKEN"
        const val ACTION_DISMISSED = "ee.nano.MEDICATION_DISMISSED"

        const val EXTRA_ENTRY_ID   = "entryId"
        const val EXTRA_MED_NAME   = "medicationName"
        const val EXTRA_IS_CUSTOM  = "medicationIsCustom"
        const val EXTRA_NOTES      = "notes"
        const val EXTRA_TRIGGER_MS = "triggerMs"
        const val EXTRA_TARGET_UID = "targetUid"
        const val EXTRA_TARGET_NAME = "targetName"
        const val EXTRA_IS_SNOOZE   = "isSnooze"
        const val EXTRA_GOTO_DIARY_MED = "gotoDiaryMed"
        const val EXTRA_ENTRY_ID_IS_REMOTE = "entryIdIsRemote"

        const val EXTRA_REMINDER_TYPE = "reminderType"
        const val EXTRA_REMINDER_TIME = "reminderTime"
        const val EXTRA_INTERVAL_DAYS = "intervalDays"
        const val EXTRA_WEEKDAYS      = "weekdays"
        const val EXTRA_MEDICATION_ID = "medicationId"
        const val EXTRA_START_DATE    = "startDate"
        const val EXTRA_END_DATE      = "endDate"
        const val EXTRA_REMOTE_ID     = "remoteId"
        const val EXTRA_DOSE_DAY      = "doseDay"
        const val EXTRA_ACCOUNT_UID   = "accountUid"
        const val EXTRA_SNOOZE_COUNT  = "snoozeCount"
    }
}

internal suspend fun completeTakenAction(
    work: suspend () -> Unit,
    onFailure: (Throwable) -> Unit,
    finish: () -> Unit
) {
    try {
        work()
    } catch (cancelled: CancellationException) {
        currentCoroutineContext().ensureActive()
        onFailure(cancelled)
    } catch (error: Throwable) {
        onFailure(error)
    } finally {
        finish()
    }
}

internal fun reminderPersonName(targetUid: String?, targetName: String?, personType: String?, lang: AppLanguage): String? {
    if (targetUid == null || targetName == null) return targetName
    val kind = when (personType) {
        IPersonCacheRepository.TYPE_CHILD -> CHILD
        IPersonCacheRepository.TYPE_DEPENDENT -> PERSON
        else -> NicknameKind.entries.firstOrNull { it.legacyFallback == targetName.trim() } ?: PERSON
    }
    return displayNickname(targetName, kind, lang)
}

internal fun reminderLanguage(): AppLanguage = ReminderEntryPoint.profile.getLanguage()

internal suspend fun recordReminderTaken(
    context: Context,
    course: ReminderCourseRef,
    targetUid: String?,
    sync: TakenActionSync,
    doseDay: String = DateUtils.today(ReminderEntryPoint.clock)
) {
    val refused = when {
        ReminderEntryPoint.profile.get().isInactive ||
            (targetUid != null && isClosedChild(targetUid, sync.linkedChildren, ReminderEntryPoint.personCache)) -> {
            AppLog.w(REMINDER_TAKEN_TAG, "Taken action skipped: the account is closed")
            sync.medicationWrites?.reportWriteRejected()
            true
        }
        else -> deletionStartedSince(sync.deletions, REMINDER_TAKEN_TAG)
    }
    if (refused) return
    runTakenUnlessDeleting(sync.deletions, REMINDER_TAKEN_TAG) { recordTakenDose(context, course, targetUid, sync, doseDay) }
}

private suspend fun recordTakenDose(context: Context, course: ReminderCourseRef, targetUid: String?, sync: TakenActionSync, doseDay: String) {
    val (entryId, remoteId) = course
    val syncAuth = sync.auth
    val profileStore = ReminderEntryPoint.profile
    DatabaseUpdateNotice.openOrNotify(context) ?: return
    val medications = ReminderEntryPoint.medications
    val today = doseDay

    val byId = if (remoteId != null) {
        medications.getMedicationEntryByRemoteIdAndTarget(remoteId, targetUid)
    } else {
        medications.getMedicationEntryByFlexibleId(entryId, targetUid)
            ?.takeIf { sameTarget(it.targetUid, targetUid) }
    }
    val foreign = takenActionForeign(sync.shownForUid, TakenActionSync.signedInAccount(syncAuth), sync.deletions, hasRoomCourse = byId != null)
    val trustedEntry = byId ?: if (foreign) null else medications.findCourseByMatch(course, targetUid)
    val existing = trustedEntry?.let {
        medications.getMedicationTakenLogForDate(it.id, today, targetUid)
    }
    val takenAt = ReminderEntryPoint.clock.nowMillis()
    if (existing == null && trustedEntry != null) {
        val log = MedicationTakenLog(
            medicationEntryId = trustedEntry.id,
            date = today,
            takenAt = takenAt,
            takenByUid = syncAuth?.currentUid?.value
                ?: profileStore.get().firebaseUid
        )
        medications.insertMedicationTakenLog(log)
        AppLog.d(REMINDER_TAKEN_TAG) { "Marked entry ${trustedEntry.id} as taken for $today (local)" }
    }

    trustedEntry?.takeIf { it.startDate == it.endDate }?.let { completeSingleDayCourse(medications, it, targetUid, sync) }
    signalOpenDiary(trustedEntry)

    if (foreign) {
        AppLog.i(REMINDER_TAKEN_TAG) { "Taken fact not sent: the notification is another account's" }
        return
    }
    uploadReminderTakenFact(trustedEntry?.remoteId ?: remoteId ?: entryId, today, takenAt, targetUid, sync)
}

private fun signalOpenDiary(course: MedicationEntry?) {
    if (course != null) ReminderEntryPoint.medicationChanges?.notifyChanged()
}

private suspend fun completeSingleDayCourse(medications: IMedicationRepository, course: MedicationEntry, targetUid: String?, sync: TakenActionSync) {
    if (uploadsStatusChange(course, COMPLETED)) {
        val queue = sync.remoteDeletes
        if (queue == null) {
            AppLog.d(REMINDER_TAKEN_TAG) { "No sync roles: the completion of ${course.id} reaches Firestore with its next upload" }
        } else {
            val person = targetUid?.takeUnless { it.isBlank() || it == sync.auth?.currentUid?.value }
            queue.queueStatusChange(course.remoteId ?: course.id, COMPLETED, course.updatedAt, person)
        }
    }
    medications.updateMedicationStatus(course.id, COMPLETED)
    AppLog.d(REMINDER_TAKEN_TAG) { "Single-day medication ${course.id} marked as COMPLETED" }
}

private suspend fun uploadReminderTakenFact(canonicalEntryId: Long, today: String, takenAt: Long, targetUid: String?, sync: TakenActionSync) {
    val (syncAuth, _, medicationWrites, remoteDeletes) = sync
    if (deletionStartedSince(sync.deletions, REMINDER_TAKEN_TAG)) return
    remoteDeletes?.dropRemoteDelete(PendingRemoteCleanup.KIND_DELETE_MEDICATION_TAKEN_LOG, medicationTakenFactId(canonicalEntryId, today), targetUid)
    try {
        if (syncAuth != null && medicationWrites != null) {
            withTimeout(TAKEN_FACT_UPLOAD_TIMEOUT) {
                val currentUid = syncAuth.awaitCurrentUid()
                    ?: error("Initialized user session unavailable")
                val log = MedicationTakenLog(
                    id = medicationTakenFactId(canonicalEntryId, today),
                    medicationEntryId = canonicalEntryId,
                    date = today,
                    takenAt = takenAt,
                    takenByUid = currentUid
                )
                sendUnlessDeleting(sync.deletions, REMINDER_TAKEN_TAG) { medicationWrites.uploadMedicationTakenLogAwait(targetUid ?: currentUid, log) }
            }
        } else {
            AppLog.w(REMINDER_TAKEN_TAG, "Firestore sync skipped: initialized sync service unavailable")
        }
    } catch (e: Exception) {
        if (e is CancellationException) currentCoroutineContext().ensureActive()
        AppLog.w(REMINDER_TAKEN_TAG, "Firestore sync after notification failed", e)
        if (e.isPermissionDenied()) medicationWrites?.reportWriteRejected()
    }
}

private const val REMINDER_TAKEN_TAG = "MedReminderReceiver"

private val TAKEN_FACT_UPLOAD_TIMEOUT = 6.seconds

internal data class TakenActionSync(
    val auth: SyncAuthState? = null,
    val linkedChildren: LinkedChildrenData? = null,
    val medicationWrites: MedicationRemoteWrites? = null,
    val remoteDeletes: RemoteDeleteQueue? = null,
    val deletions: AccountDeletionGuard.Since? = null,
    val shownForUid: String? = null
) {
    companion object {
        fun signedInAccount(auth: SyncAuthState?): String? = reminderAccountUid(auth, ReminderEntryPoint.profile.get().firebaseUid)

        fun shownFor(armedFor: String?): String? = armedFor ?: signedInAccount(ReminderSyncRoles.auth)
    }
}

private suspend fun isClosedChild(targetUid: String, linkedChildren: LinkedChildrenData?, personCache: IPersonCacheRepository): Boolean =
    linkedChildren?.isInactiveLinkedChild(targetUid) ?: personCache.isPersonInactive(targetUid)

private fun sameTarget(first: String?, second: String?): Boolean =
    first.orEmpty() == second.orEmpty()
