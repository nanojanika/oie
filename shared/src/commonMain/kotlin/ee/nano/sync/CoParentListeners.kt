package ee.nano.sync

import dev.gitlive.firebase.firestore.FirebaseFirestore
import ee.nano.data.remote.FirestoreFields as F
import ee.nano.data.remote.getString
import ee.nano.domain.model.LinkedParent
import ee.nano.util.AppLog
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal class CoParentListeners(
    private val onFailed: (childUid: String) -> Unit = {},
    private val onDelivered: (childUid: String) -> Unit = {}
) {
    private val lock = SynchronizedObject()
    private val listeners = mutableMapOf<String, ListenerRegistration>()

    private val _parentsOfChildren = MutableStateFlow<Map<String, List<LinkedParent>>>(emptyMap())
    val parentsOfChildren: StateFlow<Map<String, List<LinkedParent>>> = _parentsOfChildren.asStateFlow()

    fun listen(db: FirebaseFirestore, childUid: String): Unit = synchronized(lock) {
        if (listeners.containsKey(childUid)) return
        val thisReg = arrayOfNulls<ListenerRegistration>(1)
        val reg = db.collection("users").document(childUid).collection("linkedParents").addSnapshotListener { snap, err ->
            if (err != null) {
                AppLog.w(TAG, "a child's linkedParents listener failed", err) { childUid }
                synchronized(lock) { if (listeners[childUid] === thisReg[0]) listeners.remove(childUid) }
                _parentsOfChildren.update { it - childUid }
                onFailed(childUid)
                return@addSnapshotListener
            }
            if (snap == null) return@addSnapshotListener
            onDelivered(childUid)
            val parents = snap.documents.map { doc ->
                LinkedParent(uid = doc.id, nickname = doc.getString(F.NICKNAME).orEmpty(), avatar = doc.getString(F.AVATAR) ?: DEFAULT_PARENT_AVATAR)
            }
            _parentsOfChildren.update { it + (childUid to parents) }
        }
        thisReg[0] = reg
        listeners[childUid] = reg
    }

    fun keepOnly(db: FirebaseFirestore?, childUids: Set<String>) {
        if (db == null) return clear()
        synchronized(lock) { listeners.keys - childUids }.forEach(::forget)
        childUids.forEach { listen(db, it) }
    }

    fun forget(childUid: String) {
        synchronized(lock) { listeners.remove(childUid) }?.remove()
        _parentsOfChildren.update { it - childUid }
    }

    fun clear() {
        synchronized(lock) { listeners.values.toList().also { listeners.clear() } }.forEach { it.remove() }
        _parentsOfChildren.value = emptyMap()
    }

    private companion object {
        const val TAG = "CoParentListeners"
        const val DEFAULT_PARENT_AVATAR = "👤"
    }
}
