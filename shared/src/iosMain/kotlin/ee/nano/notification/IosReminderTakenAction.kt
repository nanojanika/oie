package ee.nano.notification

import ee.nano.domain.repository.MedicationChangeSignal
import ee.nano.di.runningApplicationScope
import ee.nano.domain.enum.MedicationStatus.COMPLETED
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.model.uploadsStatusChange
import ee.nano.domain.repository.IDiaryDatabaseOpener
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.domain.sync.SyncAuthState
import ee.nano.sync.AccountDeletionGuard
import ee.nano.sync.isPermissionDenied
import ee.nano.util.AppLanguage
import ee.nano.util.AppLog
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import ee.nano.util.NicknameKind
import ee.nano.util.NicknameKind.CHILD
import ee.nano.util.NicknameKind.PERSON
import ee.nano.util.displayNickname
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import ee.nano.di.metro.appGraph
import ee.nano.di.metro.appGraphOrNull

internal object ReminderEntryPoint {
    val scheduler: IosMedicationReminderScheduler get() = appGraph.iosReminderScheduler
    val medications: IMedicationRepository get() = appGraph.medicationRepository
    val profile: IUserProfileRepository get() = appGraph.userProfileRepository
    val clock: IClock get() = appGraph.clock
    val deletionGuard: AccountDeletionGuard get() = appGraph.accountDeletionGuard
    val personCache: IPersonCacheRepository get() = appGraph.personCacheRepository
    val medicationChanges: MedicationChangeSignal? get() = appGraphOrNull?.medicationChangeSignal
    val opener: IDiaryDatabaseOpener get() = appGraph.diaryDatabaseOpener
    val scope: CoroutineScope get() = runningApplicationScope()
}

internal object ReminderSyncRoles {
    val auth: SyncAuthState? get() = appGraphOrNull?.syncAuthState
    val linkedChildren: LinkedChildrenData? get() = appGraphOrNull?.linkedChildrenData
    val medicationWrites: MedicationRemoteWrites? get() = appGraphOrNull?.medicationRemoteWrites
    val remoteDeletes: RemoteDeleteQueue? get() = appGraphOrNull?.remoteDeleteQueue
    val account: AccountCommands? get() = appGraphOrNull?.accountCommands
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
    runTakenUnlessDeleting(sync.deletions, REMINDER_TAKEN_TAG) { recordTakenDose(course, targetUid, sync, doseDay) }
}

private suspend fun recordTakenDose(course: ReminderCourseRef, targetUid: String?, sync: TakenActionSync, doseDay: String) {
    val (entryId, remoteId) = course
    val syncAuth = sync.auth
    val profileStore = ReminderEntryPoint.profile
    if (ReminderEntryPoint.opener.open() != null) return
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
    val syncAuth = sync.auth
    val medicationWrites = sync.medicationWrites
    val remoteDeletes = sync.remoteDeletes
    if (deletionStartedSince(sync.deletions, REMINDER_TAKEN_TAG)) return
    remoteDeletes?.dropRemoteDelete(PendingRemoteCleanup.KIND_DELETE_MEDICATION_TAKEN_LOG, medicationTakenFactId(canonicalEntryId, today), targetUid)
    try {
        if (syncAuth != null && medicationWrites != null) {
            withTimeout(TAKEN_FACT_UPLOAD_TIMEOUT_MS) {
                val currentUid = syncAuth.awaitCurrentUid()
                    ?: error("Initialized user session unavailable")
                val log = MedicationTakenLog(
                    id                = medicationTakenFactId(canonicalEntryId, today),
                    medicationEntryId = canonicalEntryId,
                    date              = today,
                    takenAt           = takenAt,
                    takenByUid        = currentUid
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

private const val TAKEN_FACT_UPLOAD_TIMEOUT_MS = 6_000L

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
    }
}

private suspend fun isClosedChild(targetUid: String, linkedChildren: LinkedChildrenData?, personCache: IPersonCacheRepository): Boolean =
    linkedChildren?.isInactiveLinkedChild(targetUid) ?: personCache.isPersonInactive(targetUid)

private fun sameTarget(first: String?, second: String?): Boolean =
    first.orEmpty() == second.orEmpty()
