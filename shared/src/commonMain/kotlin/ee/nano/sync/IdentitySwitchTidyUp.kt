package ee.nano.sync

import ee.nano.data.remote.profileCardToFirestore
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_DEPENDENT
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.domain.sync.OutboxFlush
import ee.nano.domain.sync.SyncAuthState
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration.Companion.seconds

class IdentitySwitchTidyUp(
    private val syncAuth: SyncAuthState,
    private val profileStore: ISyncProfileStore,
    private val outbox: IOutboxRepository,
    private val childCopies: PersonCopyRemoval,
    private val adoption: DependentAdoption,
    queues: TidyUpQueues,
) {
    private val outboxFlush = queues.outboxFlush
    private val deletionGuard = queues.deletionGuard
    private val deletedMarks = queues.deletedMarks

    private val lock = Mutex()

    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(syncAuth.currentUid, profileStore.profileFlow, deletionGuard.running) { signedIn, profile, deleting ->
                signedIn?.takeIf { it == profile.firebaseUid && !deleting }
            }
                .distinctUntilChanged()
                .collectLatest { uid -> if (uid != null) run(uid) }
        }
    }

    internal suspend fun run(uid: String) = lock.withLock {
        if (!tidiedUpLocally(uid)) return@withLock
        adoptDependents(uid)
        deletedMarks.run(uid) { syncAuth.currentUid.value == uid && profileStore.get().firebaseUid == uid }
    }

    private suspend fun tidiedUpLocally(uid: String): Boolean {
        var pause = FIRST_RETRY_PAUSE
        repeat(LOCAL_ATTEMPTS) { attempt ->
            try {
                tidyUpLocally(uid)
                return true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Identity switch tidy-up failed (attempt ${attempt + 1} of $LOCAL_ATTEMPTS)", e)
            }
            if (attempt < LOCAL_ATTEMPTS - 1) {
                delay(pause)
                pause *= 2
            }
        }
        return false
    }

    private suspend fun tidyUpLocally(uid: String) {
        val previous = profileStore.pendingIdentitySwitches()
        if (previous.isEmpty()) return
        val targets = outbox.rowTargets()
        val knownBefore = previous.flatMapTo(mutableSetOf()) { profileStore.getKnownDependentIds(it) }
        val dependents = previousDependents(targets, knownBefore, profileStore::getPersonType, profileStore::getPersonName) +
            profileStore.dependentsToAdopt() - uid
        val children = targets - dependents - uid
        AppLog.i(TAG) { "Uid switch: re-sending the own rows, adopting ${dependents.size} dependents, dropping ${children.size} linked children's copies" }
        profileStore.addDependentsToAdopt(dependents)
        outbox.requeueSyncedRows(null)
        dependents.filter { it in targets }.forEach { outbox.requeueSyncedRows(it) }
        children.forEach { child ->
            profileStore.clearPerson(child)
            childCopies.remove(child)
        }
        profileStore.finishIdentitySwitch(previous)
        outboxFlush.flushOutbox()
    }

    private suspend fun adoptDependents(uid: String) {
        var listedAny = false
        for (id in profileStore.dependentsToAdopt()) {
            if (syncAuth.currentUid.value != uid) return
            val listed = adoptOne(uid, id) ?: break
            if (listed) listedAny = true
        }
        if (listedAny) outboxFlush.flushOutbox()
    }

    private suspend fun adoptOne(uid: String, id: String): Boolean? {
        val deletions = deletionGuard.since()
        val present = profileStore.getPersonName(id) != null && profileStore.get().firebaseUid == uid
        val done = !present || try {
            deletions.writeIfClear {
                adoption.adopt(uid, id, profileStore.getPersonName(id).orEmpty(), profileStore.getPersonAvatar(id) ?: DEFAULT_AVATAR)
            } ?: return null
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Adopting a dependent failed; tried again at the next start", e)
            false
        }
        if (done) profileStore.removeDependentToAdopt(id)
        return done && present
    }

    companion object {
        private const val TAG = "IdentitySwitchTidyUp"

        internal const val DEFAULT_AVATAR = "👤"

        private const val LOCAL_ATTEMPTS = 4
        private val FIRST_RETRY_PAUSE = 2.seconds

        internal fun previousDependents(
            targets: Set<String>,
            knownBefore: Set<String>,
            personType: (String) -> String?,
            personName: (String) -> String?,
        ): Set<String> = (targets + knownBefore).filterTo(mutableSetOf()) { id ->
            val type = personType(id)
            val isDependent = type == TYPE_DEPENDENT || (type == null && id in knownBefore)
            isDependent && personName(id) != null
        }
    }
}

class TidyUpQueues(
    val outboxFlush: OutboxFlush,
    val deletionGuard: AccountDeletionGuard,
    val deletedMarks: DeletedMarksWriteBack = DeletedMarksWriteBack(null, deletionGuard, { _, _ -> WriteBackOutcome(0) }) { emptySet() },
)

fun interface PersonCopyRemoval {
    suspend fun remove(targetUid: String)
}

class LocalPersonCopyRemoval(
    private val reminders: IMedicationReminderScheduler,
    private val localDataWipe: ILocalDataWipe,
) : PersonCopyRemoval {
    override suspend fun remove(targetUid: String) =
        reminders.removePersonWithReminders(targetUid) { localDataWipe.deleteAllForTarget(targetUid) }
}

fun interface DependentAdoption {
    suspend fun adopt(parentUid: String, depId: String, nickname: String, avatar: String)
}

class FirestoreDependentAdoption(private val firebase: IFirebaseProvider) : DependentAdoption {
    override suspend fun adopt(parentUid: String, depId: String, nickname: String, avatar: String) {
        firebase.firestore.collection("users").document(parentUid)
            .collection("dependents").document(depId)
            .set(profileCardToFirestore(nickname, avatar), merge = true)
            .await()
    }
}
