package ee.nano.sync

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import ee.nano.data.remote.FirestoreFields as F
import ee.nano.data.remote.ownProfileToFirestore
import ee.nano.data.remote.profileCardToFirestore
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.*
import ee.nano.domain.repository.ISyncProfileStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.absoluteValue
import ee.nano.util.AppLog

class ProfileSyncManager(
    private val scope: CoroutineScope,
    private val profileStore: ISyncProfileStore
) {
    private val _linkedChildren = MutableStateFlow<List<LinkedChild>>(emptyList())
    val linkedChildren: StateFlow<List<LinkedChild>> = _linkedChildren.asStateFlow()

    private val _linkedChildrenLoaded = MutableStateFlow(false)
    val linkedChildrenLoaded: StateFlow<Boolean> = _linkedChildrenLoaded.asStateFlow()

    private val _linkedParentsList = MutableStateFlow<List<LinkedParent>>(emptyList())
    val linkedParentsList: StateFlow<List<LinkedParent>> = _linkedParentsList.asStateFlow()

    private val _hasLinkedParents = MutableStateFlow(false)
    val hasLinkedParents: StateFlow<Boolean> = _hasLinkedParents.asStateFlow()

    private val _linkedParentsLoaded = MutableStateFlow(false)
    val linkedParentsLoaded: StateFlow<Boolean> = _linkedParentsLoaded.asStateFlow()

    private val _dependents = MutableStateFlow<List<DependentPerson>>(emptyList())
    val dependents: StateFlow<List<DependentPerson>> = _dependents.asStateFlow()

    private val _dependentsConfirmedFor = MutableStateFlow<String?>(null)
    val dependentsConfirmedFor: StateFlow<String?> = _dependentsConfirmedFor.asStateFlow()

    private val _linkedParentsSettled = MutableStateFlow(false)
    val linkedParentsSettled: StateFlow<Boolean> = _linkedParentsSettled.asStateFlow()
    private val _dependentsSettled = MutableStateFlow(false)
    val dependentsSettled: StateFlow<Boolean> = _dependentsSettled.asStateFlow()

    fun updateLinkedChildren(transform: (List<LinkedChild>) -> List<LinkedChild>) { _linkedChildren.update(transform) }

    private var linkedChildrenListener: ListenerRegistration? = null
    private var dependentsListener: ListenerRegistration? = null
    private var linkedParentsListener: ListenerRegistration? = null
    private var ownProfileListener: ListenerRegistration? = null
    private val linkedChildProfileListeners = mutableMapOf<String, ListenerRegistration>()
    private val listenerLock = Any()

    private var flaggedDependentIds: Set<String> = emptySet()
    private val deletionsInProgress = mutableSetOf<String>()
    private val sessionDependentIds = mutableSetOf<String>()

    private val _deletingDependentIds = MutableStateFlow<Set<String>>(emptySet())
    val deletingDependentIds: StateFlow<Set<String>> = _deletingDependentIds.asStateFlow()

    fun clear() {
        _linkedChildren.value = emptyList()
        _linkedChildrenLoaded.value = false
        _linkedParentsList.value = emptyList()
        _hasLinkedParents.value = false
        _linkedParentsLoaded.value = false
        _dependentsConfirmedFor.value = null
        _dependents.value = emptyList()
        _linkedParentsSettled.value = false
        _dependentsSettled.value = false
        synchronized(listenerLock) {
            flaggedDependentIds = emptySet()
            sessionDependentIds.clear()
        }
        publishDeletingIds()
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
            val fields = ownProfileToFirestore(profile.nickname, profile.avatar, profile.role.takeIf { writeRole })
            var uploaded = profile
            try {
                profileRef.set(fields, SetOptions.merge()).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!writeRole || !e.isPermissionDenied()) throw e
                AppLog.w(TAG, "Profile upload with the role refused; retrying without it", e)
                uploaded = profileStore.get()
                try {
                    profileRef.set(profileCardToFirestore(uploaded.nickname, uploaded.avatar), SetOptions.merge()).await()
                } catch (retry: CancellationException) {
                    throw retry
                } catch (retry: Exception) {
                    retry.addSuppressed(e)
                    throw retry
                }
            }
            updateLinkedParentProfileCopies(db, uid, uploaded.nickname, uploaded.avatar)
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
        val fields = profileCardToFirestore(nickname, avatar)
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

    fun listenToLinkedChildren(
        db: FirebaseFirestore, parentUid: String, onChildAdded: (String) -> Unit, onChildRequestsListen: (String) -> Unit,
        onChildRequestsListenerRemove: (String) -> Unit, onSnapshot: () -> Unit = {}
    ) {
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
                val children = snap.documents.map { it.toLinkedChild() }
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
                onSnapshot()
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
                val nickname = doc.getString(F.NICKNAME) ?: return@addSnapshotListener
                val avatar = doc.getString(F.AVATAR) ?: "🦊"
                val isInactive = doc.getBoolean(F.IS_INACTIVE) ?: false
                _linkedChildren.update { children ->
                    children.map { if (it.uid == childUid) it.copy(nickname = nickname, avatar = avatar, isInactive = isInactive) else it }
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
                        nickname = doc.getString(F.NICKNAME) ?: "",
                        avatar = doc.getString(F.AVATAR) ?: "👤"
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
                val remoteRole = UserRole.fromKeyOrNull(doc.getString("role")) ?: local.role
                val isInactive = doc.getBoolean(F.IS_INACTIVE) ?: false
                val pendingDeletion = doc.getBoolean("pendingDeletion") ?: false
                if (remoteRole != local.role || isInactive != local.isInactive || pendingDeletion != local.pendingDeletion) {
                    profileStore.save(local.copy(role = remoteRole, isInactive = isInactive, pendingDeletion = pendingDeletion))
                    if (remoteRole == UserRole.PARENT) onRoleChange(false)
                }
                if (pendingDeletion && !isInactive && !doc.metadata.isFromCache && !doc.metadata.hasPendingWrites()) {
                    clearPendingDeletionWithoutRequest(db, uid, doc.reference)
                }
            }
    }

    private val pendingDeletionCheckRunning = AtomicBoolean(false)

    private fun clearPendingDeletionWithoutRequest(db: FirebaseFirestore, uid: String, profileRef: DocumentReference) {
        if (!pendingDeletionCheckRunning.compareAndSet(false, true)) return
        scope.launch {
            try {
                val request = db.collection("accountDeletionRequests").document(uid).get(Source.SERVER).await()
                if (!request.exists()) {
                    profileRef.update("pendingDeletion", false).await()
                    AppLog.i(TAG) { "Cleared a pending deletion that had no request" }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Clearing a pending deletion without a request failed", e)
            } finally {
                pendingDeletionCheckRunning.set(false)
            }
        }
    }

    fun createDependent(db: FirebaseFirestore, parentUid: String, nickname: String, avatar: String, onLastError: (String) -> Unit) {
        val id = java.util.UUID.randomUUID().toString()
        scope.launch {
            try {
                db.collection("users").document(parentUid)
                    .collection("dependents").document(id)
                    .set(profileCardToFirestore(nickname, avatar))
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
        if (id in _deletingDependentIds.value) { AppLog.w(TAG, "updateDependent skipped: dependent is being deleted"); return }
        scope.launch {
            try {
                db.collection("users").document(parentUid)
                    .collection("dependents").document(id)
                    .update(profileCardToFirestore(nickname, avatar))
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
    ): Boolean = runDependentDeletion(db, parentUid, id, onLastError, clearFlagOnFailure = true, onRemoved)

    suspend fun resumeDependentDeletion(
        db: FirebaseFirestore, parentUid: String, id: String, onRemoved: suspend (String) -> Unit
    ): Boolean = runDependentDeletion(db, parentUid, id, { AppLog.w(TAG, "Resumed dependent deletion failed") }, clearFlagOnFailure = false, onRemoved)

    private suspend fun runDependentDeletion(
        db: FirebaseFirestore, parentUid: String, id: String,
        onLastError: (String) -> Unit, clearFlagOnFailure: Boolean, onRemoved: suspend (String) -> Unit
    ): Boolean {
        if (!synchronized(listenerLock) { deletionsInProgress.add(id) }) return false
        publishDeletingIds()
        try {
            val depDoc = db.collection("users").document(parentUid).collection("dependents").document(id)
            val depMarks = db.marksRoot(parentUid, id, isDependent = true)
            try {
                val docExists = try {
                    withTimeoutOrNull(DELETE_BATCH_TIMEOUT_MS) { depDoc.update(DELETING, true).await(); true }
                        ?: throw IOException("Deleting flag timed out")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (!e.isNotFound()) throw e
                    false
                }
                deleteInBatches(db, markRefs(depMarks) + listOfNotNull(depDoc.takeIf { docExists }))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "deleteDependent failed", e)
                if (clearFlagOnFailure) clearDeletingFlag(depDoc)
                onLastError("sync.error.dependent_delete_failed")
                return false
            }
            try {
                deleteInBatches(db, markRefs(depMarks))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Dependent mark re-sweep failed", e)
            }
            forgetKnownDependent(parentUid, id)
            onRemoved(id)
            _dependents.update { list -> list.filter { it.id != id } }
            return true
        } finally {
            synchronized(listenerLock) { deletionsInProgress.remove(id) }
            publishDeletingIds()
        }
    }

    fun isDeletingHere(id: String): Boolean = synchronized(listenerLock) { id in deletionsInProgress }

    private suspend fun markRefs(depMarks: DocumentReference): List<DocumentReference> =
        MARK_COLLECTIONS.flatMap { coll -> depMarks.collection(coll).serverDocs().map { it.reference } }

    private suspend fun clearDeletingFlag(depDoc: DocumentReference) {
        try {
            withTimeoutOrNull(DELETE_BATCH_TIMEOUT_MS) { depDoc.update(DELETING, false).await() }
                ?: AppLog.w(TAG, "Clearing the deleting flag timed out")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Clearing the deleting flag failed", e)
        }
    }

    fun listenToDependents(
        db: FirebaseFirestore, parentUid: String,
        onDependentRemoved: (String) -> Unit = {},
        onDependentDeleting: (String) -> Unit = {},
        onDependentAdded: (String, String) -> Unit
    ) {
        dependentsListener?.remove()
        var lastFromCache: Boolean? = null
        dependentsListener = db.collection("users").document(parentUid)
            .collection("dependents")
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                if (err != null) {
                    AppLog.w(TAG, "dependents listener failed", err)
                    _dependentsSettled.value = true
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener
                val fromCache = snap.metadata.isFromCache
                val previousFromCache = lastFromCache
                lastFromCache = fromCache
                val confirmsCache = previousFromCache == true && !fromCache
                if (previousFromCache != null && !confirmsCache && snap.documentChanges.isEmpty()) return@addSnapshotListener
                val flagged = snap.documents.filter { it.getBoolean(DELETING) == true }.map { it.id }.toSet()
                val deps = snap.documents.filter { it.id !in flagged }.map { it.toDependentPerson() }
                synchronized(listenerLock) { flaggedDependentIds = flagged }
                publishDeletingIds()
                _dependents.value = deps
                if (!fromCache) _dependentsConfirmedFor.value = parentUid
                _dependentsSettled.value = true
                val removed = trackDependentIds(parentUid, snap.documents.map { it.id }.toSet(), fromCache)
                deps.forEach { onDependentAdded(parentUid, it.id) }
                removed.forEach(onDependentRemoved)
                flagged.forEach(onDependentDeleting)
            }
    }

    private fun trackDependentIds(parentUid: String, ids: Set<String>, fromCache: Boolean): Set<String> =
        synchronized(listenerLock) {
            if (fromCache) {
                sessionDependentIds += ids
                return@synchronized emptySet()
            }
            val known = sessionDependentIds + profileStore.getKnownDependentIds(parentUid).toSet()
            val gone = known - ids
            sessionDependentIds.clear()
            sessionDependentIds += ids + gone
            profileStore.setKnownDependentIds(parentUid, ids + gone)
            gone - deletionsInProgress
        }

    fun rememberRemovedDependent(parentUid: String, id: String) {
        synchronized(listenerLock) {
            sessionDependentIds += id
            profileStore.setKnownDependentIds(parentUid, profileStore.getKnownDependentIds(parentUid).toSet() + id)
        }
    }

    fun forgetKnownDependent(parentUid: String, id: String) {
        synchronized(listenerLock) {
            sessionDependentIds -= id
            val known = profileStore.getKnownDependentIds(parentUid).toSet()
            if (id in known) profileStore.setKnownDependentIds(parentUid, known - id)
        }
    }

    private fun publishDeletingIds() {
        synchronized(listenerLock) { _deletingDependentIds.value = flaggedDependentIds + deletionsInProgress }
    }

    fun removeLinkedChild(uid: String) {
        _linkedChildren.update { list -> list.filter { it.uid != uid } }
        synchronized(listenerLock) {
            linkedChildProfileListeners.remove(uid)?.remove()
        }
    }

    companion object {
        private const val TAG = "ProfileSyncManager"
        internal const val DELETING = "deleting"
    }
}

internal fun DocumentSnapshot.toLinkedChild(): LinkedChild =
    LinkedChild(
        uid = id,
        nickname = getString(F.NICKNAME) ?: "",
        avatar = getString(F.AVATAR) ?: "🦊",
        colorIndex = id.hashCode().absoluteValue % CHILD_COLOR_COUNT,
        isInactive = getBoolean(F.IS_INACTIVE) ?: false
    )

internal fun DocumentSnapshot.toDependentPerson(): DependentPerson =
    DependentPerson(
        id = id,
        nickname = getString(F.NICKNAME) ?: "",
        avatar = getString(F.AVATAR) ?: "👤",
        colorIndex = id.hashCode().absoluteValue % DEPENDENT_COLOR_COUNT
    )
