package ee.nano.sync

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlin.math.absoluteValue
import ee.nano.util.AppLog

class ProfileSyncManager(
    private val scope: CoroutineScope,
    private val profileStore: UserProfileStore
) {
    private val _linkedChildren = MutableStateFlow<List<LinkedChild>>(emptyList())
    val linkedChildren: StateFlow<List<LinkedChild>> = _linkedChildren

    private val _linkedChildrenLoaded = MutableStateFlow(false)
    val linkedChildrenLoaded: StateFlow<Boolean> = _linkedChildrenLoaded

    private val _linkedParentsList = MutableStateFlow<List<LinkedParent>>(emptyList())
    val linkedParentsList: StateFlow<List<LinkedParent>> = _linkedParentsList

    private val _hasLinkedParents = MutableStateFlow(false)
    val hasLinkedParents: StateFlow<Boolean> = _hasLinkedParents

    private val _linkedParentsLoaded = MutableStateFlow(false)
    val linkedParentsLoaded: StateFlow<Boolean> = _linkedParentsLoaded

    private val _dependents = MutableStateFlow<List<DependentPerson>>(emptyList())
    val dependents: StateFlow<List<DependentPerson>> = _dependents

    private val _dependentsLoaded = MutableStateFlow(false)
    val dependentsLoaded: StateFlow<Boolean> = _dependentsLoaded

    private val _linkedParentsSettled = MutableStateFlow(false)
    val linkedParentsSettled: StateFlow<Boolean> = _linkedParentsSettled
    private val _dependentsSettled = MutableStateFlow(false)
    val dependentsSettled: StateFlow<Boolean> = _dependentsSettled

    fun setLinkedChildren(list: List<LinkedChild>) { _linkedChildren.value = list }

    private var linkedChildrenListener: ListenerRegistration? = null
    private var dependentsListener: ListenerRegistration? = null
    private var linkedParentsListener: ListenerRegistration? = null
    private var ownProfileListener: ListenerRegistration? = null
    private val linkedChildProfileListeners = mutableMapOf<String, ListenerRegistration>()
    private val listenerLock = Any()

    fun clear() {
        _linkedChildren.value = emptyList()
        _linkedChildrenLoaded.value = false
        _linkedParentsList.value = emptyList()
        _hasLinkedParents.value = false
        _linkedParentsLoaded.value = false
        _dependents.value = emptyList()
        _dependentsLoaded.value = false
        _linkedParentsSettled.value = false
        _dependentsSettled.value = false
    }

    fun dispose() {
        linkedChildrenListener?.remove()
        linkedChildrenListener = null
        dependentsListener?.remove()
        dependentsListener = null
        linkedParentsListener?.remove()
        linkedParentsListener = null
        ownProfileListener?.remove()
        ownProfileListener = null
        synchronized(listenerLock) {
            linkedChildProfileListeners.values.forEach { it.remove() }
            linkedChildProfileListeners.clear()
        }
    }

    suspend fun uploadProfile(db: FirebaseFirestore, uid: String) {
        val profile = profileStore.get()
        try {
            val profileRef = db.collection("users").document(uid)
                .collection("profile").document("data")
            val writeRole = profileStore.isSetupComplete() && try {
                profileRef.get().await().getString("role") == null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Profile read before upload failed", e)
                false
            }
            val fields = mutableMapOf<String, Any>("nickname" to profile.nickname, "avatar" to profile.avatar)
            if (writeRole) fields["role"] = profile.role
            profileRef.set(fields, SetOptions.merge()).await()
            updateLinkedParentProfileCopies(db, uid, profile.nickname, profile.avatar)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Profile upload failed", e)
        }
    }

    private suspend fun updateLinkedParentProfileCopies(db: FirebaseFirestore, uid: String, nickname: String, avatar: String) {
        val snapshot = try {
            db.collection("users").document(uid)
                .collection("linkedChildren").get().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Linked profile copy update failed", e)
            return
        }
        val fields = mapOf("nickname" to nickname, "avatar" to avatar)
        snapshot.documents.forEach { doc ->
            try {
                db.collection("users").document(doc.id)
                    .collection("linkedParents").document(uid)
                    .set(fields, SetOptions.merge())
                    .await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Linked profile copy failed", e) { doc.id }
            }
        }
    }

    suspend fun loadProfileFromFirestore(db: FirebaseFirestore, uid: String): UserProfile? {
        return try {
            val doc = db.collection("users").document(uid)
                .collection("profile").document("data").get().await()
            if (!doc.exists()) return null
            UserProfile(
                nickname = doc.getString("nickname") ?: "",
                avatar = doc.getString("avatar") ?: "🦊",
                role = doc.getString("role") ?: UserProfile.ROLE_CHILD
            )
        } catch (e: Exception) {
            AppLog.w(TAG, "loadProfileFromFirestore failed", e)
            null
        }
    }

    fun listenToLinkedChildren(db: FirebaseFirestore, parentUid: String, onChildAdded: (String) -> Unit, onChildRequestsListen: (String) -> Unit, onChildRequestsListenerRemove: (String) -> Unit) {
        linkedChildrenListener?.remove()
        linkedChildrenListener = db.collection("users").document(parentUid)
            .collection("linkedChildren")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    AppLog.w(TAG, "linkedChildren listener failed", err)
                    _linkedChildrenLoaded.value = true
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener
                val children = snap.documents.map { doc ->
                    LinkedChild(
                        uid = doc.id,
                        nickname = doc.getString("nickname") ?: "Laps",
                        avatar = doc.getString("avatar") ?: "🦊",
                        colorIndex = doc.id.hashCode().absoluteValue % CHILD_PALETTE.size,
                        isInactive = doc.getBoolean("isInactive") ?: false
                    )
                }
                val childIds = children.map { it.uid }.toSet()
                synchronized(listenerLock) {
                    linkedChildProfileListeners.keys.toList()
                        .filter { it !in childIds }
                        .forEach { removedUid ->
                            linkedChildProfileListeners.remove(removedUid)?.remove()
                            onChildRequestsListenerRemove(removedUid)
                        }
                }
                _linkedChildren.value = children
                _linkedChildrenLoaded.value = true
                children.forEach {
                    onChildAdded(it.uid)
                    listenToLinkedChildProfile(db, it.uid)
                    onChildRequestsListen(it.uid)
                }
            }
    }

    private fun listenToLinkedChildProfile(db: FirebaseFirestore, childUid: String) {
        synchronized(listenerLock) {
            if (linkedChildProfileListeners.containsKey(childUid)) return
        }
        val reg = db.collection("users").document(childUid)
            .collection("profile").document("data")
            .addSnapshotListener { doc, err ->
                if (err != null) { AppLog.w(TAG, "linkedChildProfile listener failed", err) { childUid }; return@addSnapshotListener }
                if (doc == null || !doc.exists()) return@addSnapshotListener
                val nickname = doc.getString("nickname") ?: return@addSnapshotListener
                val avatar = doc.getString("avatar") ?: "🦊"
                val isInactive = doc.getBoolean("isInactive") ?: false
                _linkedChildren.value = _linkedChildren.value.map {
                    if (it.uid == childUid) it.copy(nickname = nickname, avatar = avatar, isInactive = isInactive) else it
                }
            }
        synchronized(listenerLock) { linkedChildProfileListeners[childUid] = reg }
    }

    fun listenToLinkedParents(db: FirebaseFirestore, ownUid: String, onHasParents: (String) -> Unit, onNoParents: () -> Unit) {
        linkedParentsListener?.remove()
        linkedParentsListener = db.collection("users").document(ownUid)
            .collection("linkedParents")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    AppLog.w(TAG, "linkedParents listener failed", err)
                    _linkedParentsSettled.value = true
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener
                val hasParents = snap.documents.isNotEmpty()
                _hasLinkedParents.value = hasParents
                _linkedParentsLoaded.value = true
                _linkedParentsSettled.value = true
                _linkedParentsList.value = snap.documents.map { doc ->
                    LinkedParent(
                        uid = doc.id,
                        nickname = doc.getString("nickname") ?: "Vanem",
                        avatar = doc.getString("avatar") ?: "👤"
                    )
                }
                if (hasParents) {
                    onHasParents(ownUid)
                } else {
                    onNoParents()
                }
            }
    }

    fun listenToOwnProfile(db: FirebaseFirestore, uid: String, onRoleChange: (Boolean) -> Unit) {
        ownProfileListener?.remove()
        ownProfileListener = db.collection("users").document(uid)
            .collection("profile").document("data")
            .addSnapshotListener { doc, err ->
                if (err != null) { AppLog.w(TAG, "ownProfile listener failed", err); return@addSnapshotListener }
                if (doc == null) return@addSnapshotListener
                val local = profileStore.get()
                if (!doc.exists()) {
                    if (!doc.metadata.isFromCache && (local.isInactive || local.pendingDeletion)) {
                        profileStore.save(local.copy(isInactive = false, pendingDeletion = false))
                    }
                    return@addSnapshotListener
                }
                val remoteRole = doc.getString("role") ?: local.role
                val isInactive = doc.getBoolean("isInactive") ?: false
                val pendingDeletion = doc.getBoolean("pendingDeletion") ?: false
                if (remoteRole != local.role || isInactive != local.isInactive || pendingDeletion != local.pendingDeletion) {
                    profileStore.save(local.copy(role = remoteRole, isInactive = isInactive, pendingDeletion = pendingDeletion))
                    if (remoteRole == UserProfile.ROLE_PARENT) onRoleChange(false)
                }
            }
    }

    fun createDependent(db: FirebaseFirestore, parentUid: String, nickname: String, avatar: String, onLastError: (String) -> Unit) {
        val id = java.util.UUID.randomUUID().toString()
        scope.launch {
            try {
                db.collection("users").document(parentUid)
                    .collection("dependents").document(id)
                    .set(mapOf("nickname" to nickname, "avatar" to avatar))
                    .await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "createDependent failed", e)
                onLastError("sync.error.dependent_create_failed")
            }
        }
    }

    fun updateDependent(db: FirebaseFirestore, parentUid: String, id: String, nickname: String, avatar: String, onLastError: (String) -> Unit) {
        scope.launch {
            try {
                db.collection("users").document(parentUid)
                    .collection("dependents").document(id)
                    .set(mapOf("nickname" to nickname, "avatar" to avatar))
                    .await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "updateDependent failed", e)
                onLastError("sync.error.dependent_update_failed")
            }
        }
    }

    suspend fun deleteDependent(
        db: FirebaseFirestore, parentUid: String, id: String,
        onLastError: (String) -> Unit, onRemoved: suspend (String) -> Unit
    ): Boolean {
        try {
            val depMarks = db.collection("marks").document(parentUid).collection("dependents").document(id)
            val refs = mutableListOf<DocumentReference>()
            MARK_COLLECTIONS.forEach { coll ->
                depMarks.collection(coll).serverDocs().forEach { refs.add(it.reference) }
            }
            refs.add(db.collection("users").document(parentUid).collection("dependents").document(id))
            deleteInBatches(db, refs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "deleteDependent failed", e)
            onLastError("sync.error.dependent_delete_failed")
            return false
        }
        onRemoved(id)
        _dependents.value = _dependents.value.filter { it.id != id }
        return true
    }

    fun listenToDependents(db: FirebaseFirestore, parentUid: String, onDependentAdded: (String, String) -> Unit) {
        dependentsListener?.remove()
        dependentsListener = db.collection("users").document(parentUid)
            .collection("dependents")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    AppLog.w(TAG, "dependents listener failed", err)
                    _dependentsSettled.value = true
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener
                val deps = snap.documents.map { doc ->
                    DependentPerson(
                        id = doc.id,
                        nickname = doc.getString("nickname") ?: "Isik",
                        avatar = doc.getString("avatar") ?: "👤",
                        colorIndex = doc.id.hashCode().absoluteValue % DEPENDENT_PALETTE.size
                    )
                }
                _dependents.value = deps
                _dependentsLoaded.value = true
                _dependentsSettled.value = true
                deps.forEach { onDependentAdded(parentUid, it.id) }
            }
    }

    fun removeLinkedChild(uid: String) {
        _linkedChildren.value = _linkedChildren.value.filter { it.uid != uid }
        synchronized(listenerLock) {
            linkedChildProfileListeners.remove(uid)?.remove()
        }
    }

    companion object {
        private const val TAG = "ProfileSyncManager"
    }
}
