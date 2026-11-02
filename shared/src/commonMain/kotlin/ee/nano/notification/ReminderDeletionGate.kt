package ee.nano.notification

import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.sync.SyncAuthState
import ee.nano.sync.AccountDeletionGuard
import ee.nano.util.AppLog

internal fun droppedForAccountDeletion(deletions: AccountDeletionGuard.Since, tag: String, what: String): Boolean {
    if (deletions.isClear()) return false
    AppLog.i(tag) { "$what dropped: the account is being deleted" }
    return true
}

internal fun heldAfterRemoval(personCache: IPersonCacheRepository, targetUid: String?, tag: String, what: String? = null): Boolean {
    if (targetUid?.let(personCache::removedDependentHeldSince) == null) return false
    if (what != null) AppLog.i(tag) { "$what dropped: its dependent is held after a removal" }
    return true
}

internal fun deletionStartedSince(deletions: AccountDeletionGuard.Since?, tag: String): Boolean {
    if (deletions == null || deletions.isClear()) return false
    AppLog.i(tag) { "Taken action skipped: the account is being deleted" }
    return true
}

internal suspend fun runTakenUnlessDeleting(deletions: AccountDeletionGuard.Since?, tag: String, record: suspend () -> Unit) {
    if (deletions == null) record()
    else if (deletions.writeIfClear(record) == null) AppLog.i(tag) { "Taken action skipped: the account is being deleted" }
}

internal suspend fun sendUnlessDeleting(deletions: AccountDeletionGuard.Since?, tag: String, upload: suspend () -> Unit) {
    if (deletions == null) upload()
    else if (deletions.writeIfClear(upload) == null) AppLog.i(tag) { "Taken fact not sent: the account is being deleted" }
}

internal fun reminderAccountUid(auth: SyncAuthState?, storedUid: String?): String? = auth?.currentUid?.value ?: storedUid

internal fun takenActionForeign(shownForUid: String?, signedInNow: String?, deletions: AccountDeletionGuard.Since?, hasRoomCourse: Boolean): Boolean =
    when {
        deletions?.takenFactMaySend(hasRoomCourse = true) == false -> true
        shownForUid != null && signedInNow != null -> shownForUid != signedInNow
        else -> deletions?.takenFactMaySend(hasRoomCourse) == false
    }
