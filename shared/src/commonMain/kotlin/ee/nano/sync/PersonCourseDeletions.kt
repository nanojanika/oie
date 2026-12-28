package ee.nano.sync

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

import dev.gitlive.firebase.firestore.FirebaseFirestore
import ee.nano.data.remote.toMedicationEntry
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.OwnCourseIdentity
import ee.nano.domain.model.SweptTargetCourse
import ee.nano.domain.model.SyncState
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.sync.OwnCollection
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class PersonCourseDeletions(
    private val scope: CoroutineScope,
    private val wipe: ILocalDataWipe,
    private val medications: IMedicationRepository,
    private val reminders: IMedicationReminderScheduler,
    private val lock: Mutex,
    private val accountDeletion: AccountDeletionDocuments = AccountDeletionDocuments()
) {
    private val guard = SynchronizedObject()
    private var generation = 0
    private val people = HashMap<String, PersonCourses>()
    private val swept = SweptCourses()
    private val _courses = MutableStateFlow<Map<String, OwnCollection>>(emptyMap())

    val courses: StateFlow<Map<String, OwnCollection>> = _courses.asStateFlow()

    fun listen(listeners: FirestoreListenerManager, db: FirebaseFirestore, currentUid: String?, target: SyncTarget, source: PersonCourseSource) {
        val registration = Any()
        var delivered: List<MedicationEntry> = emptyList()
        val registered = listeners.listenToCollection(
            db,
            currentUid,
            target,
            COURSES,
            { it.toMedicationEntry() },
            onError = { err ->
                synchronized(guard) { if (people[source.uid]?.fail(registration) == true) _courses.update { it - source.uid } }
                AppLog.w(TAG, "A person's courses listener failed; their deletions wait for its next server list", err)
                if (target is SyncTarget.Child) source.diary.recordChildEvidenceError(source.uid, COURSES, err)
                source.onFailed()
            },
            onUpdate = { items ->
                delivered = items
                synchronized(guard) { personOf(source.uid, registration)?.delivering = items.mapTo(HashSet()) { it.remoteId ?: it.id } }
                source.publish(items)
            },
            onSnapshot = { fromServer, docIds ->
                if (target is SyncTarget.Child) source.diary.clearChildEvidenceError(source.uid, COURSES)
                note(source.uid, registration, fromServer, courseDocumentsOf(docIds, delivered, source.records(target).orEmpty()))
            }
        )
        if (registered) synchronized(guard) { personOf(source.uid, registration, restart = true) }
    }

    fun note(targetUid: String, registration: Any, fromServer: Boolean, docs: Map<Long, OwnCourseIdentity?>) {
        val sweepNow = synchronized(guard) {
            val person = personOf(targetUid, registration) ?: return
            person.note(fromServer, docs)
            _courses.update { it + (targetUid to OwnCollection(docs.keys, fromServer, docs.values.filterNotNull().toSet())) }
            fromServer && (person.removed.isNotEmpty() || person.checkRoom || swept.has(targetUid, docs.keys))
        }
        if (sweepNow) scope.launch { sweep() }
    }

    fun forget(targetUid: String) {
        synchronized(guard) {
            if (people.remove(targetUid) == null) return
            swept.forget(targetUid)
            _courses.update { it - targetUid }
        }
        AppLog.i(TAG) { "A person's courses are no longer listened to; nothing noted for them is deleted" }
    }

    fun clear() {
        synchronized(guard) {
            generation++
            people.clear()
            swept.clear()
            _courses.value = emptyMap()
        }
        AppLog.i(TAG) { "No person's courses are listened to any more" }
    }

    fun retry() {
        if (synchronized(guard) { people.values.any { it.removed.isNotEmpty() || it.checkRoom } }) scope.launch { sweep() }
    }

    suspend fun sweep() {
        lock.withLock {
            val (gen, targets) = synchronized(guard) { generation to people.keys.toList() }
            targets.forEach { targetUid ->
                restoreReturned(gen, targetUid)
                val checkRoom = synchronized(guard) { gen == generation && people[targetUid]?.takeRoomCheck(_courses.value[targetUid]) == true }
                if (checkRoom) noteRoomCopies(gen, targetUid)
                synchronized(guard) { people[targetUid]?.removed?.values?.toList() }.orEmpty().forEach { delete(gen, targetUid, it) }
            }
        }
    }

    private fun personOf(targetUid: String, registration: Any, restart: Boolean = false): PersonCourses? {
        val person = people.getOrPut(targetUid) { PersonCourses() }
        if (person.registration !== registration && (restart || person.registration == null)) person.restartWith(registration)
        return person.takeIf { it.registration === registration }
    }

    private suspend fun noteRoomCopies(gen: Int, targetUid: String) {
        val copies = try {
            medications.getAllMedicationEntriesTarget(targetUid).filter { it.syncState == SyncState.SYNCED && it.remoteId != null }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Reading a person's courses failed; compared at their next registration", e)
            return
        }
        synchronized(guard) {
            val person = people[targetUid] ?: return
            copies.forEach { row ->
                val remoteId = requireNotNull(row.remoteId)
                if (accountDeletion.has(targetUid, COURSES, remoteId)) return@forEach
                if (gen == generation && person.goneFrom(_courses.value[targetUid], remoteId) == true) {
                    if (remoteId !in person.removed) {
                        person.removed[remoteId] = OwnCourseIdentity(remoteId, row.createdAt, row.startDate, null)
                    }
                }
            }
        }
    }

    private suspend fun delete(gen: Int, targetUid: String, identity: OwnCourseIdentity) {
        val gone = if (accountDeletion.has(targetUid, COURSES, identity.docId)) false
        else synchronized(guard) { people[targetUid]?.takeIf { gen == generation }?.goneFrom(_courses.value[targetUid], identity.docId) }
        when (gone) {
            null -> return
            false -> {
                synchronized(guard) { people[targetUid]?.removed?.remove(identity.docId) }
                return
            }
            true -> Unit
        }
        try {
            val deleted = wipe.deleteSyncedTargetCourses(targetUid, listOf(identity))
            synchronized(guard) { deleted.forEach { swept.remember(targetUid, it) } }
            deleted.forEach { reminders.cancelDeletedReminder(it.course) }
            if (medications.getMedicationEntryByRemoteIdAndTarget(identity.docId, targetUid) == null) reminders.cancelDeletedReminder(identity.docId, targetUid)
            synchronized(guard) { people[targetUid]?.removed?.remove(identity.docId) }
            if (deleted.isNotEmpty()) restoreReturned(gen, targetUid)
            if (deleted.isNotEmpty()) AppLog.i(TAG) { "Removed a person's course deleted on another device" }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Removing a person's course deleted on another device failed", e)
        }
    }

    private suspend fun restoreReturned(gen: Int, targetUid: String) {
        val back = synchronized(guard) {
            val list = _courses.value[targetUid]?.takeIf { it.fromServer && gen == generation } ?: return
            swept.takeBack(targetUid, list)
        }
        back.forEach { course ->
            try {
                if (wipe.restoreSweptTargetCourse(course)) AppLog.i(TAG) { "Restored a person's course undone on another device" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Restoring a person's course undone on another device failed", e)
            }
        }
    }

    private companion object {
        const val TAG = "PersonCourseDeletions"
        const val COURSES = "medicationEntries"
    }
}

private class PersonCourses {
    var registration: Any? = null
    var seen: Map<Long, OwnCourseIdentity>? = null
    var delivering: Set<Long> = emptySet()
    var checkRoom = false
    val removed = HashMap<Long, OwnCourseIdentity>()

    fun restartWith(new: Any) {
        registration = new
        seen = null
        checkRoom = true
    }

    fun note(fromServer: Boolean, docs: Map<Long, OwnCourseIdentity?>) {
        removed.keys.removeAll(docs.keys)
        val earlier = seen
        val shown = docs.mapNotNull { (id, identity) -> identity?.let { id to it } }.toMap()
        if (fromServer) earlier?.forEach { (id, identity) -> if (id !in docs) removed[id] = identity }
        seen = if (fromServer || earlier == null) shown else earlier + shown
        delivering = emptySet()
    }

    fun fail(failed: Any): Boolean {
        if (registration !== failed) return false
        registration = null
        seen = null
        delivering = emptySet()
        return true
    }

    fun goneFrom(list: OwnCollection?, docId: Long): Boolean? =
        list?.takeIf { it.fromServer && registration != null }?.let { docId !in it.ids && docId !in delivering }

    fun takeRoomCheck(list: OwnCollection?): Boolean = (checkRoom && list?.fromServer == true).also { if (it) checkRoom = false }
}

private class SweptCourses {
    private val kept = LinkedHashMap<Pair<String, Long>, SweptTargetCourse>()

    fun remember(targetUid: String, course: SweptTargetCourse) {
        kept[targetUid to course.identity.docId] = course
        if (kept.size > KEPT) kept.remove(kept.keys.first())
    }

    fun has(targetUid: String, docIds: Set<Long>): Boolean = kept.keys.any { it.first == targetUid && it.second in docIds }

    fun takeBack(targetUid: String, list: OwnCollection): List<SweptTargetCourse> {
        val returned = list.identities.filterIsInstance<OwnCourseIdentity>()
        val back = kept.filter { (key, course) -> key.first == targetUid && returned.any { it.isSameCourse(course) } }
        kept.keys.removeAll(back.keys)
        return back.values.toList()
    }

    fun forget(targetUid: String) = kept.keys.removeAll { it.first == targetUid }

    fun clear() = kept.clear()

    private companion object {
        const val KEPT = 200
    }
}

private fun OwnCourseIdentity.isSameCourse(swept: SweptTargetCourse): Boolean =
    docId == swept.identity.docId && (
        createdAt == swept.course.createdAt ||
            (startDate == swept.course.startDate && medicationName != null && medicationName == swept.identity.medicationName)
        )

internal fun courseDocumentsOf(docIds: Set<String>, courses: List<MedicationEntry>, records: List<MedicationRecord>): Map<Long, OwnCourseIdentity?> {
    val names = records.associate { it.id to it.name }
    val byId = courses.associate { (it.remoteId ?: it.id) to courseIdentityOf(it, names) }
    return docIds.mapNotNull { it.toLongOrNull() }.associateWith { byId[it] }
}

internal class PersonCourseSource(
    val uid: String,
    val diary: DiarySyncManager,
    private val medication: MedicationSyncManager,
    val onFailed: () -> Unit = {},
    val publish: (List<MedicationEntry>) -> Unit
) {
    fun records(target: SyncTarget): List<MedicationRecord>? =
        (if (target is SyncTarget.Child) medication.childrenMedicationRecords else medication.dependentMedicationRecords).value[uid]
}
