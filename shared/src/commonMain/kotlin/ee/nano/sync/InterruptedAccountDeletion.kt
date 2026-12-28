package ee.nano.sync

import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.sync.AccountDeletionMarker.Phase.AUTH
import ee.nano.sync.AccountDeletionMarker.Phase.LOCAL
import ee.nano.sync.AccountDeletionMarker.Phase.REMOTE
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

internal class InterruptedAccountDeletion(
    private val guard: AccountDeletionGuard,
    private val localDataWipe: ILocalDataWipe,
    private val medications: IMedicationRepository,
    private val reminders: IMedicationReminderScheduler,
    private val session: Session,
) {
    interface Session {
        fun initFirebase(): Boolean

        fun signedInUid(): String?

        fun start()

        suspend fun closeDeleted(uid: String)

        fun clearDeletedProfile()

        fun reportLocalDataLeft()
    }

    suspend fun finish(state: AccountDeletionMarker.State) {
        val available = session.initFirebase()
        val uid = state.uid
        val phase = if (uid != null && state.phase == REMOTE && available && remoteHadFinished(uid)) LOCAL else state.phase
        if (phase == REMOTE || uid == null) {
            if (available) session.start() else if (uid != null) guard.markers.keptForLater = true
            return
        }
        val wiped = phase == AUTH || wipe(uid)
        if (available) {
            closeSession(uid)
            if (wiped) guard.markers.finished()
        }
        if (!wiped) session.reportLocalDataLeft()
    }

    private suspend fun closeSession(uid: String) {
        when (session.signedInUid()) {
            uid -> session.closeDeleted(uid)
            null -> session.clearDeletedProfile().also { session.start() }
            else -> session.start()
        }
    }

    private fun remoteHadFinished(uid: String): Boolean {
        val signedIn = session.signedInUid()
        val finished = signedIn != null && signedIn != uid
        if (finished) {
            AppLog.w(TAG, "The interrupted deletion's remote part had finished; finishing its wipe")
            guard.interruptedPastRemote(uid)
        }
        return finished
    }

    private suspend fun wipe(uid: String): Boolean {
        val wiped = withTimeoutOrNull(WIPE_TIMEOUT) {
            cancelRoomReminders()
            localDataWipe.clearAllUserDataRetrying()
        } == true
        if (wiped) guard.localWiped(uid) else guard.localWipeFailed()
        return wiped
    }

    private suspend fun cancelRoomReminders() {
        try {
            medications.getUncompletedMedicationEntries().forEach { reminders.cancelReminder(it) }
            reminders.forgetAllReminders()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Cancelling the reminders before the interrupted wipe failed", e)
        }
    }

    companion object {
        private const val TAG = "InterruptedDeletion"

        internal val WIPE_TIMEOUT = 30.seconds
    }
}
