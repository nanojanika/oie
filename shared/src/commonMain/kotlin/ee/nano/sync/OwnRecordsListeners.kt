package ee.nano.sync

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.FirebaseFirestore
import ee.nano.data.remote.toDiaryEntryWithDetails
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.OwnCourseIdentity
import ee.nano.domain.model.OwnDocIdentity
import ee.nano.domain.model.OwnEntryIdentity
import ee.nano.domain.model.OwnMarkIdentity
import ee.nano.domain.model.OwnTakenIdentity
import ee.nano.domain.sync.OwnCollection
import ee.nano.data.remote.toMedicationEntry
import ee.nano.data.remote.toMedicationRecord
import ee.nano.data.remote.toMedicationTakenLog
import ee.nano.data.remote.toSymptomMark
import ee.nano.util.AppLog
import ee.nano.util.IClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

internal class OwnRecordsListeners(
    private val scope: CoroutineScope,
    private val listeners: FirestoreListenerManager,
    private val db: () -> FirebaseFirestore,
    private val mirror: OwnMirror,
    private val install: OwnInstall,
    parents: Flow<Boolean?>
) {
    private val lock = SynchronizedObject()
    private val retry = ListenerRetry(scope)
    private var generation = 0
    private var session = 0
    private var uid: String? = null
    private var parents: Boolean? = null
    private var otherDevice: Boolean? = null
    private var listening = false
    private var devicesListener: ListenerRegistration? = null
    private val snapshots = OwnSnapshots()
    private var courseIdentities: Map<Long, OwnCourseIdentity> = emptyMap()
    private var recordNames: Map<Long, String> = emptyMap()

    private val _listened = MutableStateFlow<Boolean?>(null)

    val listened: StateFlow<Boolean?> = _listened.asStateFlow()

    val collections: StateFlow<Map<String, OwnCollection>> = snapshots.collections

    val removedDocuments: StateFlow<Map<String, Set<Long>>> = snapshots.removedDocuments

    init {
        scope.launch {
            parents.collect { known ->
                synchronized(lock) { this@OwnRecordsListeners.parents = known }
                evaluate()
            }
        }
    }

    fun start(ownUid: String, today: String) {
        synchronized(lock) {
            uid = ownUid
            registerDevicesListener(ownUid, generation)
        }
        registerInstall(scope, db, install.record, ownUid, today)
        evaluate()
    }

    fun reset() {
        synchronized(lock) {
            generation++
            session++
            retry.cancelAll()
            devicesListener?.remove()
            devicesListener = null
            uid = null
            parents = null
            otherDevice = null
            listening = false
            _listened.value = null
            snapshots.clear()
        }
        mirror.clear()
    }

    fun reattach(ownUid: String) {
        synchronized(lock) {
            if (!listening || uid != ownUid) return
            COLLECTIONS.forEach { if (!retry.isStopped(keyOf(it))) listenTo(ownUid, it, generation) }
        }
    }

    fun takeRemoved(ready: (OwnDocIdentity) -> Boolean): List<OwnDocIdentity> = synchronized(lock) { if (listening) snapshots.take(ready) else emptyList() }

    val forSweep = SweepAccess()

    fun forgetRegistration() = install.record.markRegistered("")

    fun retry(givenUpOnly: Boolean) = if (givenUpOnly) retry.restartGivenUp() else retry.retryNow()

    inner class SweepAccess {
        fun session(): Pair<Int, String>? = synchronized(lock) { uid?.takeIf { listening }?.let { session to it } }

        fun latestServerList(session: Int, collection: String): OwnCollection? = synchronized(lock) {
            snapshots.collections.value[collection]?.takeIf { it.fromServer && listening && this@OwnRecordsListeners.session == session }
        }

        fun latestList(session: Int, collection: String): OwnCollection? = synchronized(lock) {
            snapshots.collections.value[collection]?.takeIf { listening && this@OwnRecordsListeners.session == session }
        }

        fun roomCheckDue(): Boolean = synchronized(lock) { listening && snapshots.roomCheckDue() }

        fun takeRoomCheck(session: Int): OwnCollection? = synchronized(lock) {
            if (listening && this@OwnRecordsListeners.session == session) snapshots.takeRoomCheck() else null
        }

        fun roomCheckAgain(session: Int) = synchronized(lock) {
            if (listening && this@OwnRecordsListeners.session == session) snapshots.rearmRoomCheck()
        }

        fun deliveredCourses(): Map<Long, OwnCourseIdentity> = synchronized(lock) { courseIdentities }
    }

    private fun evaluate() {
        val detach = synchronized(lock) {
            val wanted = wanted(parents, otherDevice)
            val ownUid = uid ?: return
            _listened.value = wanted
            when {
                wanted == true && !listening -> {
                    listening = true
                    session++
                    COLLECTIONS.forEach { listenTo(ownUid, it, generation) }
                    false
                }
                wanted == false && listening -> {
                    listening = false
                    session++
                    COLLECTIONS.forEach { retry.cancel(keyOf(it)) }
                    listeners.removeOwnRemoteDataListeners()
                    snapshots.clear()
                    true
                }
                else -> false
            }
        }
        if (detach) {
            AppLog.i(TAG) { "No linked parent and no other device: the own records are no longer listened to" }
            mirror.clear()
        }
    }

    private fun listenTo(ownUid: String, collection: String, gen: Int) {
        if (gen != generation || uid != ownUid || !listening) {
            AppLog.d(TAG) { "Own $collection listener not registered: its session or reason has ended" }
            return
        }
        val diary = mirror.diary
        val medication = mirror.medication
        when (collection) {
            "symptomMarks" -> listen(
                ownUid,
                collection,
                gen,
                OwnKind({ it.toSymptomMark() }, { OwnMarkIdentity(it.id, it.date, it.createdAt) }) {
                    diary.setOwnSymptomMarks(it)
                }
            )
            "medicationEntries" -> listen(
                ownUid,
                collection,
                gen,
                OwnKind({ it.toMedicationEntry() }, { courseIdentityOf(it, recordNames) }) { courses ->
                    synchronized(lock) { courseIdentities = courses.associate { (it.remoteId ?: it.id) to courseIdentityOf(it, recordNames) } }
                    medication.setOwnMedicationEntries(courses)
                }
            )
            "medicationRecords" -> listen(
                ownUid,
                collection,
                gen,
                OwnKind({ it.toMedicationRecord() }, { null }) { records ->
                    synchronized(lock) { recordNames = records.associate { it.id to it.name } }
                    medication.setOwnMedicationRecords(records)
                }
            )
            "medicationTakenLogs" -> listen(
                ownUid,
                collection,
                gen,
                OwnKind({ it.toMedicationTakenLog() }, { log ->
                    courseIdentities[log.medicationEntryId]?.let { OwnTakenIdentity(log.id, it, log.date) }
                }) { medication.setOwnMedicationTakenLogs(it) }
            )
            else -> listen(
                ownUid,
                collection,
                gen,
                OwnKind({ it.toDiaryEntryWithDetails() }, {
                    OwnEntryIdentity(it.entry.id, it.entry.date, it.entry.createdAt)
                }) { diary.setOwnDiaryDetails(it) }
            )
        }
    }

    private fun <T> listen(ownUid: String, collection: String, gen: Int, kind: OwnKind<T>) {
        val key = keyOf(collection)
        var delivered: List<T> = emptyList()
        val registered = listeners.listenToCollection(
            db(),
            ownUid,
            SyncTarget.Self,
            collection,
            kind.mapper,
            onError = {
                synchronized(lock) { if (gen == generation) snapshots.failed(collection) }
                retry.failed(key) { synchronized(lock) { listenTo(ownUid, collection, gen) } }
            },
            onUpdate = { items ->
                delivered = items
                kind.publish(items)
            },
            onSnapshot = { fromServer, docIds ->
                if (fromServer) retry.delivered(key)
                synchronized(lock) {
                    if (gen == generation && listening) snapshots.note(collection, fromServer, documentsOf(docIds, delivered, kind.identify))
                }
            }
        )
        if (registered) snapshots.restart(collection)
    }

    private fun registerDevicesListener(ownUid: String, gen: Int) {
        if (gen != generation || uid != ownUid || devicesListener != null) return
        val thisReg = arrayOfNulls<ListenerRegistration>(1)
        val reg = db().collection("users").document(ownUid).collection(DEVICES)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                val current = synchronized(lock) { gen == generation && devicesListener === thisReg[0] }
                if (!current) return@addSnapshotListener
                if (err != null) {
                    AppLog.w(TAG, "devices listener failed", err)
                    synchronized(lock) {
                        devicesListener?.remove()
                        devicesListener = null
                        if (otherDevice == null) otherDevice = false
                        retry.failed(DEVICES) { synchronized(lock) { registerDevicesListener(ownUid, gen) } }
                    }
                    evaluate()
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener
                val fromServer = !snap.metadata.isFromCache
                if (fromServer) retry.delivered(DEVICES)
                val seen = install.anotherSeenIn(snap.documents)
                if (!seen && !fromServer) return@addSnapshotListener
                synchronized(lock) { otherDevice = seen }
                evaluate()
            }
        thisReg[0] = reg
        devicesListener = reg
    }

    companion object {
        private const val TAG = "OwnRecordsListeners"
        internal const val DEVICES = "devices"
        internal const val LAST_SEEN = "lastSeen"
        internal const val OTHER_DEVICE_DAYS = 60L
        private val COLLECTIONS = MARK_COLLECTIONS

        fun linkedParents(settled: StateFlow<Boolean>, has: StateFlow<Boolean>): Flow<Boolean?> =
            combine(settled, has) { isSettled, hasParent -> if (isSettled) hasParent else null }
    }
}

internal class OwnMirror(val diary: DiarySyncManager, val medication: MedicationSyncManager) {
    fun clear() {
        diary.clearOwn()
        medication.clearOwn()
    }
}

private class OwnKind<T>(
    val mapper: (DocumentSnapshot) -> T?,
    val identify: (T) -> OwnDocIdentity?,
    val publish: (List<T>) -> Unit
)

private fun <T> documentsOf(docIds: Set<String>, items: List<T>, identify: (T) -> OwnDocIdentity?): Map<Long, OwnDocIdentity?> {
    val byId = items.mapNotNull(identify).associateBy { it.docId }
    return docIds.mapNotNull { it.toLongOrNull() }.associateWith { byId[it] }
}

internal fun courseIdentityOf(course: MedicationEntry, recordNames: Map<Long, String>) =
    OwnCourseIdentity(course.remoteId ?: course.id, course.createdAt, course.startDate, recordNames[course.medicationId])

internal class OwnInstall(val record: InstallRecord, private val clock: IClock) {
    fun anotherSeenIn(devices: List<DocumentSnapshot>): Boolean {
        val since = clock.nowMillis() - OwnRecordsListeners.OTHER_DEVICE_DAYS * DAY_MILLIS
        return devices.any { it.id != record.installId && (lastSeenOf(it) ?: Long.MAX_VALUE) >= since }
    }
}

private const val DAY_MILLIS = 86_400_000L

private fun wanted(parents: Boolean?, otherDevice: Boolean?): Boolean? = when {
    parents == true || otherDevice == true -> true
    parents != null && otherDevice != null -> false
    else -> null
}

private fun lastSeenOf(doc: DocumentSnapshot): Long? = doc.getTimestampMillis(OwnRecordsListeners.LAST_SEEN)

private fun keyOf(collection: String) = "${SyncTarget.Self.logLabel()}:$collection"

private fun registerInstall(scope: CoroutineScope, db: () -> FirebaseFirestore, install: InstallRecord, ownUid: String, today: String) {
    val stamp = "$ownUid@$today"
    if (install.registeredOn() == stamp) return
    scope.launch {
        try {
            db().collection("users").document(ownUid).collection(OwnRecordsListeners.DEVICES).document(install.installId)
                .set(mapOf(OwnRecordsListeners.LAST_SEEN to FieldValue.serverTimestamp)).await()
            install.markRegistered(stamp)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w("OwnRecordsListeners", "Registering this install failed", e)
        }
    }
}
