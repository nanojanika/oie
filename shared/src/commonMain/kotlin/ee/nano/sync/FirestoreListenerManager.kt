package ee.nano.sync

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import ee.nano.util.AppLog

internal class FirestoreListenerManager {
    private val lock = SynchronizedObject()
    private val childListeners = mutableMapOf<String, ListenerRegistration>()
    private val dependentListeners = mutableMapOf<String, ListenerRegistration>()
    private val ownRemoteListeners = mutableMapOf<String, ListenerRegistration>()
    private val accountDeletionListeners = mutableMapOf<String, ListenerRegistration>()
    private val roleChangeRequestListeners = mutableMapOf<String, ListenerRegistration>()
    private val ownRoleChangeRequestListeners = mutableMapOf<String, ListenerRegistration>()

    private var messagesListener: ListenerRegistration? = null
    private var pairingCodeListener: ListenerRegistration? = null

    private val _settledKeys = MutableStateFlow<Set<String>>(emptySet())

    val settledKeys: StateFlow<Set<String>> = _settledKeys.asStateFlow()

    private val _failedKeys = MutableStateFlow<Set<String>>(emptySet())

    val failedKeys: StateFlow<Set<String>> = _failedKeys.asStateFlow()

    fun <T> listenToCollection(
        db: FirebaseFirestore,
        currentUid: String?,
        target: SyncTarget,
        collection: String,
        mapper: (DocumentSnapshot) -> T?,
        onError: (Throwable) -> Unit,
        onUpdate: (List<T>) -> Unit,
        onSnapshot: (fromServer: Boolean, docIds: Set<String>) -> Unit
    ): Boolean {
        val uid = currentUid ?: return false
        val key = "${target.logLabel()}:$collection"
        val root = when (target) {
            SyncTarget.Self -> db.marksRoot(uid, uid, isDependent = false)
            is SyncTarget.Child -> db.marksRoot(uid, target.uid, isDependent = false)
            is SyncTarget.Dependent -> db.marksRoot(uid, target.id, isDependent = true)
        }

        return synchronized(lock) {
            if (ownRemoteListeners.containsKey(key) || childListeners.containsKey(key) || dependentListeners.containsKey(key)) return@synchronized false
            forgetSettled { it == key }

            val thisReg = arrayOfNulls<ListenerRegistration>(1)
            val reg = root.collection(collection).addSnapshotListener { snap, err ->
                if (err != null) {
                    markSettledIfCurrent(key, thisReg[0], failed = true)
                    dropIfCurrent(collectionMapFor(target), key, thisReg[0])
                    onError(err)
                    return@addSnapshotListener
                }
                val items = snap?.documents?.mapNotNull { doc -> mapOrSkip(key, doc, mapper) } ?: emptyList()
                onUpdate(items)
                onSnapshot(snap?.metadata?.let { !it.isFromCache && !it.hasPendingWrites } == true, snap?.documents?.mapTo(HashSet()) { it.id }.orEmpty())
                markSettledIfCurrent(key, thisReg[0])
            }
            thisReg[0] = reg

            collectionMapFor(target)[key] = reg
            true
        }
    }

    private fun collectionMapFor(target: SyncTarget): MutableMap<String, ListenerRegistration> = when (target) {
        SyncTarget.Self -> ownRemoteListeners
        is SyncTarget.Child -> childListeners
        is SyncTarget.Dependent -> dependentListeners
    }

    fun listenToAccountDeletionRequest(
        db: FirebaseFirestore,
        childUid: String,
        listener: (DocumentSnapshot?, FirebaseFirestoreException?) -> Unit
    ) {
        listenToDocumentOnce(
            accountDeletionListeners,
            childUid,
            db.collection("accountDeletionRequests").document(childUid),
            listener
        )
    }

    fun removeAccountDeletionListener(childUid: String) {
        synchronized(lock) { accountDeletionListeners.remove(childUid)?.remove() }
    }

    fun listenToRoleChangeRequest(
        db: FirebaseFirestore,
        childUid: String,
        listener: (DocumentSnapshot?, FirebaseFirestoreException?) -> Unit
    ) {
        listenToDocumentOnce(
            roleChangeRequestListeners,
            childUid,
            db.collection("roleChangeRequests").document(childUid),
            listener
        )
    }

    fun removeRoleChangeRequestListener(childUid: String) {
        synchronized(lock) { roleChangeRequestListeners.remove(childUid)?.remove() }
    }

    fun listenToOwnRoleChangeRequest(
        db: FirebaseFirestore,
        ownUid: String,
        listener: (DocumentSnapshot?, FirebaseFirestoreException?) -> Unit
    ) {
        listenToDocumentOnce(
            ownRoleChangeRequestListeners,
            ownUid,
            db.collection("roleChangeRequests").document(ownUid),
            listener
        )
    }

    private fun listenToDocumentOnce(
        listeners: MutableMap<String, ListenerRegistration>,
        key: String,
        ref: DocumentReference,
        listener: (DocumentSnapshot?, FirebaseFirestoreException?) -> Unit
    ) {
        synchronized(lock) {
            if (listeners.containsKey(key)) return
            val thisReg = arrayOfNulls<ListenerRegistration>(1)
            val reg = ref.addSnapshotListener { doc, err ->
                if (err != null) dropIfCurrent(listeners, key, thisReg[0])
                listener(doc, err)
            }
            thisReg[0] = reg
            listeners[key] = reg
        }
    }

    private fun dropIfCurrent(listeners: MutableMap<String, ListenerRegistration>, key: String, reg: ListenerRegistration?) {
        synchronized(lock) {
            if (reg == null || listeners[key] !== reg) return
            listeners.remove(key)
            reg.remove()
        }
    }

    private fun markSettledIfCurrent(key: String, reg: ListenerRegistration?, failed: Boolean = false) {
        synchronized(lock) {
            val current = ownRemoteListeners[key] ?: childListeners[key] ?: dependentListeners[key]
            if (reg == null || current !== reg) return
            if (key !in _settledKeys.value) _settledKeys.update { it + key }
            if (failed) _failedKeys.update { it + key } else if (key in _failedKeys.value) _failedKeys.update { it - key }
        }
    }

    private fun forgetSettled(predicate: (String) -> Boolean) {
        _settledKeys.update { keys -> keys.filterNot(predicate).toSet() }
        _failedKeys.update { keys -> keys.filterNot(predicate).toSet() }
    }

    private fun <T> mapOrSkip(key: String, doc: DocumentSnapshot, mapper: (DocumentSnapshot) -> T?): T? =
        try {
            mapper(doc)
        } catch (e: Exception) {
            AppLog.w(TAG, "Skipping a malformed document in ${key.substringAfterLast(':')}", e) { "$key/${doc.id}" }
            null
        }

    fun setPairingCodeListener(reg: ListenerRegistration?) {
        synchronized(lock) {
            pairingCodeListener?.remove()
            pairingCodeListener = reg
        }
    }

    fun clearPairingCodeListenerIf(reg: ListenerRegistration?) {
        synchronized(lock) {
            if (reg == null || pairingCodeListener !== reg) return
            reg.remove()
            pairingCodeListener = null
        }
    }

    fun setMessagesListener(reg: ListenerRegistration?) {
        synchronized(lock) {
            messagesListener?.remove()
            messagesListener = reg
        }
    }

    fun clearMessagesListenerIf(reg: ListenerRegistration?) {
        synchronized(lock) {
            if (reg == null || messagesListener !== reg) return
            reg.remove()
            messagesListener = null
        }
    }

    fun hasMessagesListener(): Boolean = synchronized(lock) { messagesListener != null }

    fun removeChildListeners(childUid: String) {
        val prefix = "child:$childUid:"
        synchronized(lock) {
            childListeners.filterKeys { it.startsWith(prefix) }.values.forEach { it.remove() }
            childListeners.keys.toList().filter { it.startsWith(prefix) }.forEach { childListeners.remove(it) }
            forgetSettled { it.startsWith(prefix) }
        }
    }

    fun removeDependentListeners(dependentId: String) {
        val prefix = "dependent:$dependentId:"
        synchronized(lock) {
            dependentListeners.filterKeys { it.startsWith(prefix) }.values.forEach { it.remove() }
            dependentListeners.keys.toList().filter { it.startsWith(prefix) }.forEach { dependentListeners.remove(it) }
            forgetSettled { it.startsWith(prefix) }
        }
    }

    fun removeOwnRemoteDataListeners() {
        synchronized(lock) {
            ownRemoteListeners.values.toList().forEach { it.remove() }
            ownRemoteListeners.clear()
            forgetSettled { it.startsWith("${SyncTarget.Self.logLabel()}:") }
        }
    }

    fun resetAll() {
        synchronized(lock) {
            pairingCodeListener?.remove()
            pairingCodeListener = null
            messagesListener?.remove()
            messagesListener = null
            childListeners.values.forEach { it.remove() }
            childListeners.clear()
            dependentListeners.values.forEach { it.remove() }
            dependentListeners.clear()
            ownRemoteListeners.values.forEach { it.remove() }
            ownRemoteListeners.clear()
            accountDeletionListeners.values.forEach { it.remove() }
            accountDeletionListeners.clear()
            roleChangeRequestListeners.values.forEach { it.remove() }
            roleChangeRequestListeners.clear()
            ownRoleChangeRequestListeners.values.forEach { it.remove() }
            ownRoleChangeRequestListeners.clear()
            _settledKeys.value = emptySet()
            _failedKeys.value = emptySet()
        }
    }

    private companion object {
        const val TAG = "FirestoreListenerManager"
    }
}
