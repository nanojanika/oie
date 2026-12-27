package ee.nano.sync

import ee.nano.domain.model.OwnCourseIdentity
import ee.nano.domain.model.OwnDocIdentity
import ee.nano.domain.model.OwnEntryIdentity
import ee.nano.domain.model.OwnMarkIdentity
import ee.nano.domain.model.OwnQuickMarkIdentity
import ee.nano.domain.model.OwnTakenIdentity
import ee.nano.domain.model.SweptOwnRecord
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.sync.OwnCollection
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.yield

internal class OwnDeletionSweep(
    scope: CoroutineScope,
    private val own: OwnRecordsListeners,
    private val wipe: ILocalDataWipe,
    private val reminders: IMedicationReminderScheduler,
    private val lock: Mutex,
    holds: OwnSweepHolds
) {
    private val accountDeletion = holds.accountDeletion
    private val identitySwitchPending = holds.identitySwitchPending
    private val sweepable = own.forSweep
    private val swept = LinkedHashMap<OwnDocIdentity, SweptOwnRecord>()
    private val _rowsChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val rowsChanged: SharedFlow<Unit> = _rowsChanged.asSharedFlow()

    init {
        scope.launch { own.removedDocuments.collect { if (it.isNotEmpty()) sweep() } }
        scope.launch {
            own.collections.collect {
                restore(it)
                if (own.removedDocuments.value.isNotEmpty() || sweepable.roomCheckDue()) sweep()
            }
        }
    }

    suspend fun sweep() = lock.withLock {
        val (session, ownUid) = sweepable.session() ?: return@withLock
        val latest = own.collections.value
        val gone = own.takeRemoved { latest[it.collection]?.fromServer == true }.filter { identity ->
            latest[identity.collection]?.let { identity.docId !in it.ids } == true && !deletedByAccountDeletion(ownUid, identity)
        }
        if (gone.isNotEmpty()) {
            try {
                wipe.deleteSyncedOwnRecords(gone).onEach(::removed).also { if (it.isNotEmpty()) _rowsChanged.tryEmit(Unit) }
                AppLog.i(TAG) { "Removed records deleted on another device: ${gone.size} checked" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Removing records deleted on another device failed", e)
            }
        }
        val removedAny = adoptedCoursesGone(session, ownUid).count { deleteAdoptedCourse(session, it) } > 0
        if (removedAny) {
            _rowsChanged.tryEmit(Unit)
            restoreReturned(own.collections.value)
        }
    }

    private suspend fun adoptedCoursesGone(session: Int, ownUid: String): List<OwnCourseIdentity> {
        val ready = sweepable.roomCheckDue() && sweepable.latestServerList(session, OWN_COURSE_COLLECTION) != null && !identitySwitchPending()
        val copies = if (!ready) null else try {
            wipe.syncedAdoptedOwnCourses()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Reading the own courses failed; compared at the next server list", e)
            null
        }
        val list = copies?.let { sweepable.takeRoomCheck(session) } ?: return emptyList()
        return copies.filter { list.lacks(it.docId) && !isDelivered(it) && !deletedByAccountDeletion(ownUid, it) }
    }

    private fun deletedByAccountDeletion(ownUid: String, identity: OwnDocIdentity): Boolean =
        accountDeletion.has(ownUid, identity.collection, identity.docId)

    private suspend fun deleteAdoptedCourse(session: Int, identity: OwnCourseIdentity): Boolean {
        yield()
        val stillGone = sweepable.latestServerList(session, OWN_COURSE_COLLECTION)?.lacks(identity.docId) == true && !isDelivered(identity)
        val record = if (!stillGone) null else try {
            wipe.deleteSyncedAdoptedOwnCourse(identity)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            sweepable.roomCheckAgain(session)
            AppLog.w(TAG, "Removing a course deleted on another device failed", e)
            null
        }
        record?.let {
            removed(it)
            AppLog.i(TAG) { "Removed a course deleted on another device while this app was not listening" }
        }
        return record != null
    }

    private fun isDelivered(course: OwnCourseIdentity): Boolean {
        val delivered = sweepable.deliveredCourses()
        return course.docId in delivered || delivered.values.any { it.isSameCourseAs(course) }
    }

    private fun removed(record: SweptOwnRecord) {
        record.course?.let { reminders.cancelReminder(it) }
        if (record.mark != null || record.quickMark != null || record.entry != null || record.course != null) remember(record)
    }

    private suspend fun restore(collections: Map<String, OwnCollection>) = lock.withLock { restoreReturned(collections) }

    private suspend fun restoreReturned(collections: Map<String, OwnCollection>) {
        if (swept.isEmpty()) return
        val returned = collections.values.filter { it.fromServer }.flatMap { it.identities }.toSet()
        swept.values.filter { it.isBackIn(returned) }.forEach { record ->
            swept.remove(record.identity)
            try {
                if (wipe.restoreSweptOwnRecord(record)) {
                    _rowsChanged.tryEmit(Unit)
                    AppLog.i(TAG) { "Restored a record undone on another device" }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Restoring a record undone on another device failed", e)
            }
        }
    }

    private fun remember(record: SweptOwnRecord) {
        swept[record.identity] = record
        if (swept.size > KEPT) swept.remove(swept.keys.first())
    }

    private companion object {
        const val TAG = "OwnDeletionSweep"
        const val KEPT = 200
    }
}

internal class OwnSweepHolds(
    val accountDeletion: AccountDeletionDocuments = AccountDeletionDocuments(),
    val identitySwitchPending: () -> Boolean,
)

private fun OwnCollection.lacks(docId: Long): Boolean = docId !in ids && identities.none { it.docId == docId }

private fun OwnCourseIdentity.isSameCourseAs(other: OwnCourseIdentity): Boolean =
    createdAt == other.createdAt || (startDate == other.startDate && medicationName != null && medicationName == other.medicationName)

private fun SweptOwnRecord.isBackIn(returned: Set<OwnDocIdentity>): Boolean {
    val course = course ?: return identity in returned
    val name = (identity as? OwnCourseIdentity)?.medicationName
    return returned.any {
        it is OwnCourseIdentity && it.docId == identity.docId &&
            (it.createdAt == course.createdAt || (it.startDate == course.startDate && name != null && it.medicationName == name))
    }
}

private val OwnDocIdentity.collection: String
    get() = when (this) {
        is OwnMarkIdentity -> "symptomMarks"
        is OwnQuickMarkIdentity -> "quickMarks"
        is OwnEntryIdentity -> "diaryEntries"
        is OwnCourseIdentity -> "medicationEntries"
        is OwnTakenIdentity -> "medicationTakenLogs"
    }
