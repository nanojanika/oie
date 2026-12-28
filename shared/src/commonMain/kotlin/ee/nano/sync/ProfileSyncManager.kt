@file:OptIn(ExperimentalAtomicApi::class, ExperimentalUuidApi::class)

package ee.nano.sync

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.Source
import ee.nano.data.remote.getBoolean
import ee.nano.data.remote.getString
import ee.nano.data.remote.getTextOrNull
import ee.nano.data.remote.FirestoreFields as F
import ee.nano.data.remote.ownProfileToFirestore
import ee.nano.data.remote.linkedParentToFirestore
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
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.IOException
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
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
    private val liveChildNames = mutableMapOf<String, Pair<String, String>>()
    private val listenerLock = SynchronizedObject()

    private val unlinkingHere = mutableSetOf<String>()
    private var lastListedChildren: List<LinkedChild> = emptyList()
    private var linkedChildrenDb: FirebaseFirestore? = null

    private val retry = ListenerRetry(scope)

    private var flaggedDependentIds: Set<String> = emptySet()
    private val deletionsInProgress = mutableSetOf<String>()
    private val sessionDependentIds = mutableSetOf<String>()
    private val seenFlaggedIds = mutableSetOf<String>()

    private val _linkedChildrenConfirmedFor = MutableStateFlow<String?>(null)
    val linkedChildrenConfirmedFor: StateFlow<String?> = _linkedChildrenConfirmedFor.asStateFlow()

    private val _deletingDependentIds = MutableStateFlow<Set<String>>(emptySet())
    val deletingDependentIds: StateFlow<Set<String>> = _deletingDependentIds.asStateFlow()

    fun clear() {
        _linkedChildrenConfirmedFor.value = null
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
            unlinkingHere.clear()
            lastListedChildren = emptyList()
        }
        publishDeletingIds()
    }

    fun dispose() {
        synchronized(listenerLock) {
            retry.cancelAll()
            linkedChildrenListener?.remove()
            linkedChildrenListener = null
            dependentsListener?.remove()
            dependentsListener = null
            linkedParentsListener?.remove()
            linkedParentsListener = null
            ownProfileListener?.remove()
            ownProfileListener = null
            linkedChildProfileListeners.values.forEach { it.remove() }
            linkedChildProfileListeners.clear()
            liveChildNames.clear()
            linkedChildrenDb = null
        }
    }

    fun retryStoppedListeners() = retry.retryNow()

    fun retryGivenUpListeners() = retry.restartGivenUp()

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
                profileRef.set(fields, merge = true).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!writeRole || !e.isPermissionDenied()) throw e
                AppLog.w(TAG, "Profile upload with the role refused; retrying without it", e)
                uploaded = profileStore.get()
                try {
                    profileRef.set(profileCardToFirestore(uploaded.nickname, uploaded.avatar), merge = true).await()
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
        val fields = linkedParentToFirestore(nickname, avatar)
        snapshot.documents.forEach { doc ->
            try {
                db.collection("users").document(doc.id)
                    .collection("linkedParents").document(uid)
                    .set(fields, merge = true)
                    .await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Linked profile copy failed", e) { doc.id }
            }
        }
    }

    fun listenToLinkedChildren(
        db: FirebaseFirestore,
        parentUid: String,
        onChildAdded: (String) -> Unit,
        onChildRequestsListen: (String) -> Unit,
        onChildRequestsListenerRemove: (String) -> Unit,
        onSnapshot: () -> Unit = {}
    ) {
        synchronized(listenerLock) {
            linkedChildrenDb = db
            linkedChildrenListener?.remove()
            var lastConfirmed: Boolean? = null
            val thisReg = arrayOfNulls<ListenerRegistration>(1)
            val reg = db.collection("users").document(parentUid)
                .collection("linkedChildren")
                .addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                    if (err != null) {
                        AppLog.w(TAG, "linkedChildren listener failed", err)
                        _linkedChildrenLoaded.value = true
                        retryIfCurrent(LINKED_CHILDREN, { linkedChildrenListener }, thisReg) {
                            listenToLinkedChildren(db, parentUid, onChildAdded, onChildRequestsListen, onChildRequestsListenerRemove, onSnapshot)
                        }
                        return@addSnapshotListener
                    }
                    if (snap == null) return@addSnapshotListener
                    val fromServer = !snap.metadata.isFromCache
                    if (fromServer) retry.delivered(LINKED_CHILDREN)
                    val confirmed = fromServer && !snap.metadata.hasPendingWrites
                    val previousConfirmed = lastConfirmed
                    lastConfirmed = confirmed
                    val metadataOnly = previousConfirmed != null && !(confirmed && !previousConfirmed) && snap.documentChanges.isEmpty()
                    if (metadataOnly) return@addSnapshotListener
                    val listed = snap.documents.map { it.toLinkedChild() }
                    val children = synchronized(listenerLock) {
                        lastListedChildren = listed
                        val kept = listed.filter { it.uid !in unlinkingHere }.map(::withLiveName)
                        val childIds = kept.map { it.uid }.toSet()
                        if (confirmed) {
                            linkedChildProfileListeners.keys.toList()
                                .filter { it !in childIds }
                                .forEach { removedUid ->
                                    retry.cancel(childProfileKey(removedUid))
                                    linkedChildProfileListeners.remove(removedUid)?.remove()
                                    liveChildNames.remove(removedUid)
                                    onChildRequestsListenerRemove(removedUid)
                                }
                        }
                        kept
                    }
                    _linkedChildren.value = children
                    _linkedChildrenLoaded.value = true
                    children.forEach {
                        onChildAdded(it.uid)
                        if (fromServer) retry.restartGivenUp(childProfileKey(it.uid))
                        listenToLinkedChildProfile(db, it.uid)
                        onChildRequestsListen(it.uid)
                    }
                    if (confirmed) _linkedChildrenConfirmedFor.value = parentUid
                    onSnapshot()
                }
            thisReg[0] = reg
            linkedChildrenListener = reg
        }
    }

    private fun withLiveName(child: LinkedChild): LinkedChild =
        liveChildNames[child.uid]?.let { (nickname, avatar) -> child.copy(nickname = nickname, avatar = avatar) } ?: child

    private fun listenToLinkedChildProfile(db: FirebaseFirestore, childUid: String): Unit = synchronized(listenerLock) {
        if (linkedChildProfileListeners.containsKey(childUid)) return
        val thisReg = arrayOfNulls<ListenerRegistration>(1)
        val reg = db.collection("users").document(childUid)
            .collection("profile").document("data")
            .addSnapshotListener { doc, err ->
                if (err != null) {
                    AppLog.w(TAG, "linkedChildProfile listener failed", err) { childUid }
                    retryIfCurrent(childProfileKey(childUid), { linkedChildProfileListeners[childUid] }, thisReg) {
                        if (_linkedChildren.value.none { it.uid == childUid }) return@retryIfCurrent
                        linkedChildProfileListeners.remove(childUid)?.remove()
                        listenToLinkedChildProfile(db, childUid)
                    }
                    return@addSnapshotListener
                }
                if (doc == null) return@addSnapshotListener
                if (!doc.metadata.isFromCache) retry.delivered(childProfileKey(childUid))
                if (!doc.exists) return@addSnapshotListener
                val nickname = doc.getTextOrNull(F.NICKNAME) ?: return@addSnapshotListener
                val avatar = doc.getTextOrNull(F.AVATAR) ?: "🦊"
                val isInactive = doc.getBoolean(F.IS_INACTIVE) ?: false
                synchronized(listenerLock) { if (linkedChildProfileListeners[childUid] === thisReg[0]) liveChildNames[childUid] = nickname to avatar }
                _linkedChildren.update { children ->
                    children.map { if (it.uid == childUid) it.copy(nickname = nickname, avatar = avatar, isInactive = isInactive) else it }
                }
            }
        thisReg[0] = reg
        linkedChildProfileListeners[childUid] = reg
    }

    private fun retryIfCurrent(key: String, current: () -> ListenerRegistration?, thisReg: Array<ListenerRegistration?>, register: () -> Unit) {
        synchronized(listenerLock) {
            val failed = thisReg[0]
            if (failed == null || current() !== failed) return
            retry.failed(key) {
                synchronized(listenerLock) { if (current() === failed) register() }
            }
        }
    }

    fun listenToLinkedParents(db: FirebaseFirestore, ownUid: String, onHasParents: (String) -> Unit, onNoParents: () -> Unit) {
        synchronized(listenerLock) {
            linkedParentsListener?.remove()
            val thisReg = arrayOfNulls<ListenerRegistration>(1)
            val reg = db.collection("users").document(ownUid)
                .collection("linkedParents")
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        AppLog.w(TAG, "linkedParents listener failed", err)
                        _linkedParentsSettled.value = true
                        retryIfCurrent(LINKED_PARENTS, { linkedParentsListener }, thisReg) {
                            listenToLinkedParents(db, ownUid, onHasParents, onNoParents)
                        }
                        return@addSnapshotListener
                    }
                    if (snap == null) return@addSnapshotListener
                    if (!snap.metadata.isFromCache) retry.delivered(LINKED_PARENTS)
                    val hasParents = snap.documents.isNotEmpty()
                    _hasLinkedParents.value = hasParents
                    _linkedParentsLoaded.value = true
                    _linkedParentsSettled.value = true
                    _linkedParentsList.value = snap.documents.map { it.toLinkedParent() }
                    if (hasParents) {
                        onHasParents(ownUid)
                    } else {
                        onNoParents()
                    }
                }
            thisReg[0] = reg
            linkedParentsListener = reg
        }
    }

    fun listenToOwnProfile(db: FirebaseFirestore, uid: String, onRoleChange: (Boolean) -> Unit) {
        synchronized(listenerLock) {
            ownProfileListener?.remove()
            val thisReg = arrayOfNulls<ListenerRegistration>(1)
            val reg = db.collection("users").document(uid)
                .collection("profile").document("data")
                .addSnapshotListener { doc, err ->
                    if (err != null) {
                        AppLog.w(TAG, "ownProfile listener failed", err)
                        retryIfCurrent(OWN_PROFILE, { ownProfileListener }, thisReg) { listenToOwnProfile(db, uid, onRoleChange) }
                        return@addSnapshotListener
                    }
                    if (doc == null) return@addSnapshotListener
                    if (!doc.metadata.isFromCache) retry.delivered(OWN_PROFILE)
                    val local = profileStore.get()
                    if (!doc.exists) {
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
                    if (pendingDeletion && !isInactive && !doc.metadata.isFromCache && !doc.metadata.hasPendingWrites) {
                        clearPendingDeletionWithoutRequest(db, uid, doc.reference)
                    }
                }
            thisReg[0] = reg
            ownProfileListener = reg
        }
    }

    private val pendingDeletionCheckRunning = AtomicBoolean(false)

    private fun clearPendingDeletionWithoutRequest(db: FirebaseFirestore, uid: String, profileRef: DocumentReference) {
        if (!pendingDeletionCheckRunning.compareAndSet(false, true)) return
        scope.launch {
            try {
                val request = db.collection("accountDeletionRequests").document(uid).get(Source.SERVER).await()
                if (!request.exists) {
                    profileRef.updateFields { "pendingDeletion" to false }.await()
                    AppLog.i(TAG) { "Cleared a pending deletion that had no request" }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Clearing a pending deletion without a request failed", e)
            } finally {
                pendingDeletionCheckRunning.store(false)
            }
        }
    }

    fun createDependent(db: FirebaseFirestore, parentUid: String, nickname: String, avatar: String, onLastError: (String) -> Unit) {
        val id = Uuid.random().toString()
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
        if (id in _deletingDependentIds.value) {
            AppLog.w(TAG, "updateDependent skipped: dependent is being deleted")
            return
        }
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
        db: FirebaseFirestore,
        parentUid: String,
        id: String,
        onLastError: (String) -> Unit,
        onRemoved: suspend (String) -> Unit
    ): Boolean = runDependentDeletion(db, parentUid, id, onLastError, clearFlagOnFailure = true, onRemoved)

    suspend fun resumeDependentDeletion(
        db: FirebaseFirestore,
        parentUid: String,
        id: String,
        onRemoved: suspend (String) -> Unit
    ): Boolean = runDependentDeletion(db, parentUid, id, { AppLog.w(TAG, "Resumed dependent deletion failed") }, clearFlagOnFailure = false, onRemoved)

    private suspend fun runDependentDeletion(
        db: FirebaseFirestore,
        parentUid: String,
        id: String,
        onLastError: (String) -> Unit,
        clearFlagOnFailure: Boolean,
        onRemoved: suspend (String) -> Unit
    ): Boolean {
        if (!synchronized(listenerLock) { deletionsInProgress.add(id) }) return false
        publishDeletingIds()
        try {
            val depDoc = db.collection("users").document(parentUid).collection("dependents").document(id)
            val depMarks = db.marksRoot(parentUid, id, isDependent = true)
            try {
                val docExists = try {
                    withTimeoutOrNull(DELETE_BATCH_TIMEOUT_MS) {
                        depDoc.updateFields { DELETING to true }.await()
                        true
                    }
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

    fun wasSeenDeleting(id: String): Boolean = synchronized(listenerLock) { id in seenFlaggedIds || id in deletionsInProgress }

    fun isDeletingHere(id: String): Boolean = synchronized(listenerLock) { id in deletionsInProgress }

    private suspend fun markRefs(depMarks: DocumentReference): List<DocumentReference> =
        retiredMarkRefs(depMarks) + MARK_COLLECTIONS.flatMap { coll -> depMarks.collection(coll).serverDocs().map { it.reference } }

    private suspend fun clearDeletingFlag(depDoc: DocumentReference) {
        try {
            withTimeoutOrNull(DELETE_BATCH_TIMEOUT_MS) { depDoc.updateFields { DELETING to false }.await() }
                ?: AppLog.w(TAG, "Clearing the deleting flag timed out")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Clearing the deleting flag failed", e)
        }
    }

    fun listenToDependents(
        db: FirebaseFirestore,
        parentUid: String,
        onDependentRemoved: (String) -> Unit = {},
        onDependentDeleting: (String) -> Unit = {},
        onDependentAdded: (String, String) -> Unit
    ) {
        synchronized(listenerLock) {
            dependentsListener?.remove()
            var lastFromCache: Boolean? = null
            val thisReg = arrayOfNulls<ListenerRegistration>(1)
            val reg = db.collection("users").document(parentUid)
                .collection("dependents")
                .addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                    if (err != null) {
                        AppLog.w(TAG, "dependents listener failed", err)
                        synchronized(listenerLock) { if (dependentsListener === thisReg[0]) _dependentsConfirmedFor.value = null }
                        _dependentsSettled.value = true
                        retryIfCurrent(DEPENDENTS, { dependentsListener }, thisReg) {
                            listenToDependents(db, parentUid, onDependentRemoved, onDependentDeleting, onDependentAdded)
                        }
                        return@addSnapshotListener
                    }
                    if (snap == null) return@addSnapshotListener
                    if (!snap.metadata.isFromCache) retry.delivered(DEPENDENTS)
                    val fromCache = snap.metadata.isFromCache
                    val previousFromCache = lastFromCache
                    lastFromCache = fromCache
                    val confirmsCache = previousFromCache == true && !fromCache
                    if (previousFromCache != null && !confirmsCache && snap.documentChanges.isEmpty()) return@addSnapshotListener
                    val flagged = snap.documents.filter { it.getBoolean(DELETING) == true }.map { it.id }.toSet()
                    val deps = snap.documents.filter { it.id !in flagged }.map { it.toDependentPerson() }
                    synchronized(listenerLock) {
                        flaggedDependentIds = flagged
                        seenFlaggedIds += flagged
                    }
                    publishDeletingIds()
                    _dependents.value = deps
                    if (!fromCache) _dependentsConfirmedFor.value = parentUid
                    _dependentsSettled.value = true
                    val removed = trackDependentIds(parentUid, snap.documents.map { it.id }.toSet(), fromCache)
                    deps.forEach { onDependentAdded(parentUid, it.id) }
                    removed.forEach(onDependentRemoved)
                    flagged.forEach(onDependentDeleting)
                }
            thisReg[0] = reg
            dependentsListener = reg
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
            unlinkingHere.add(uid)
            retry.cancel(childProfileKey(uid))
            linkedChildProfileListeners.remove(uid)?.remove()
        }
    }

    fun endUnlink(uid: String, failed: Boolean): Boolean = synchronized(listenerLock) {
        unlinkingHere.remove(uid)
        if (!failed) return false
        val child = lastListedChildren.find { it.uid == uid } ?: return false
        if (_linkedChildren.value.any { it.uid == uid }) return false
        _linkedChildren.update { list -> list + withLiveName(child) }
        linkedChildrenDb?.let { listenToLinkedChildProfile(it, uid) }
        true
    }

    companion object {
        private const val TAG = "ProfileSyncManager"
        internal const val DELETING = "deleting"
        private const val LINKED_CHILDREN = "linkedChildren"
        private const val LINKED_PARENTS = "linkedParents"
        private const val OWN_PROFILE = "ownProfile"
        private const val DEPENDENTS = "dependents"
        private fun childProfileKey(childUid: String) = "childProfile:$childUid"
    }
}

internal fun DocumentSnapshot.toLinkedChild(): LinkedChild =
    LinkedChild(
        uid = id,
        nickname = getTextOrNull(F.NICKNAME) ?: "",
        avatar = getTextOrNull(F.AVATAR) ?: "🦊",
        colorIndex = id.hashCode().absoluteValue % CHILD_COLOR_COUNT,
        isInactive = getBoolean(F.IS_INACTIVE) ?: false
    )

internal fun DocumentSnapshot.toLinkedParent(): LinkedParent =
    LinkedParent(uid = id, nickname = getTextOrNull(F.NICKNAME) ?: "", avatar = getTextOrNull(F.AVATAR) ?: "👤")

internal fun DocumentSnapshot.toDependentPerson(): DependentPerson =
    DependentPerson(
        id = id,
        nickname = getString(F.NICKNAME) ?: "",
        avatar = getString(F.AVATAR) ?: "👤",
        colorIndex = id.hashCode().absoluteValue % DEPENDENT_COLOR_COUNT
    )
