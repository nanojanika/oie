package ee.nano.sync

import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.FirebaseFirestoreException
import dev.gitlive.firebase.firestore.FirestoreExceptionCode
import dev.gitlive.firebase.firestore.Source
import dev.gitlive.firebase.firestore.WriteBatch
import ee.nano.data.remote.getString
import ee.nano.data.remote.getTextOrNull
import ee.nano.domain.model.*
import ee.nano.domain.enum.UserRole
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.domain.sync.GeneratedPairingCode
import ee.nano.sync.CommandOutcome.DONE
import ee.nano.sync.CommandOutcome.FAILED
import ee.nano.sync.CommandOutcome.QUEUED
import ee.nano.sync.CommandOutcome.SKIPPED
import ee.nano.data.remote.childMessageToFirestore
import ee.nano.data.remote.pairingCodeToFirestore
import ee.nano.data.remote.parentMessageToFirestore
import ee.nano.data.remote.profileCardToFirestore
import ee.nano.data.remote.relationRequestToFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart.UNDISPATCHED
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import ee.nano.util.AppLog

private val relationMonotonicOrigin = TimeSource.Monotonic.markNow()

class RelationSyncManager(
    private val scope: CoroutineScope,
    private val profileStore: ISyncProfileStore,
    private val nowMs: () -> Long = { relationMonotonicOrigin.elapsedNow().inWholeMilliseconds },
    private val newPairingCode: () -> String = ::securePairingCode
) {
    private val _roleChangeRequests = MutableStateFlow<List<RoleChangeRequest>>(emptyList())
    val roleChangeRequests: StateFlow<List<RoleChangeRequest>> = _roleChangeRequests.asStateFlow()

    private val _accountDeletionRequests = MutableStateFlow<List<AccountDeletionRequest>>(emptyList())
    val accountDeletionRequests: StateFlow<List<AccountDeletionRequest>> = _accountDeletionRequests.asStateFlow()

    private val _systemMessages = MutableStateFlow<List<SystemMessage>>(emptyList())
    val systemMessages: StateFlow<List<SystemMessage>> = _systemMessages.asStateFlow()

    private val _roleChangePending = MutableStateFlow(false)
    val roleChangePending: StateFlow<Boolean> = _roleChangePending.asStateFlow()

    fun updateRoleChangeRequests(transform: (List<RoleChangeRequest>) -> List<RoleChangeRequest>) { _roleChangeRequests.update(transform) }
    fun updateAccountDeletionRequests(transform: (List<AccountDeletionRequest>) -> List<AccountDeletionRequest>): List<AccountDeletionRequest> =
        _accountDeletionRequests.getAndUpdate(transform)
    fun setSystemMessages(list: List<SystemMessage>) { _systemMessages.value = list }

    fun clear() {
        _roleChangeRequests.value = emptyList()
        _accountDeletionRequests.value = emptyList()
        _systemMessages.value = emptyList()
        _roleChangePending.value = false
    }

    suspend fun generatePairingCode(db: FirebaseFirestore, currentUid: String, onLastError: (String?) -> Unit): GeneratedPairingCode? {
        val profile = profileStore.get()
        return try {
            val code = newPairingCode()

            db.collection("pairingCodes").document(code)
                .set(pairingCodeToFirestore(currentUid, profile.nickname, profile.avatar))
                .await()
            val createdAtMs = nowMs()

            try {
                publishPairingCodeInProfile(db, currentUid, profile, code)
            } catch (e: Exception) {
                withContext(NonCancellable) {
                    try {
                        db.collection("pairingCodes").document(code).delete().await()
                    } catch (cleanup: Exception) {
                        AppLog.w(TAG, "Withdrawing an unsaved pairing code failed", cleanup)
                    }
                }
                throw e
            }

            val prev = profileStore.get().pairingCode
            if (prev != null && prev != code) {
                try {
                    db.collection("pairingCodes").document(prev).delete().await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "Deleting the previous pairing code failed", e)
                }
            }

            profileStore.setPairingCode(code)
            GeneratedPairingCode(code, nowMs() - createdAtMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "generatePairingCode failed", e)
            onLastError("sync.error.code_generate_failed")
            null
        }
    }

    fun withdrawPairingCode(db: FirebaseFirestore, code: String) {
        scope.launch {
            try {
                db.collection("pairingCodes").document(code).delete().await()
                if (profileStore.get().pairingCode == code) profileStore.setPairingCode(null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Withdrawing the expired pairing code failed", e)
            }
        }
    }

    private suspend fun publishPairingCodeInProfile(db: FirebaseFirestore, currentUid: String, profile: UserProfile, code: String) {
        try {
            db.collection("users").document(currentUid)
                .collection("profile").document("data")
                .update("pairingCode", code)
                .await()
        } catch (e: FirebaseFirestoreException) {
            if (e.code != FirestoreExceptionCode.NOT_FOUND) throw e
            db.collection("users").document(currentUid)
                .collection("profile").document("data")
                .set(profileCardToFirestore(profile.nickname, profile.avatar, pairingCode = code), merge = true)
                .await()
        }
    }

    suspend fun previewChildByCode(
        db: FirebaseFirestore,
        parentUid: String,
        code: String,
        linkedChildren: List<LinkedChild>,
        onLastError: (String?) -> Unit
    ): ChildLinkPreview? {
        val upperCode = code.uppercase()
        return try {
            val codeDoc = try {
                db.collection("pairingCodes").document(upperCode)
                    .get()
                    .await()
            } catch (e: FirebaseFirestoreException) {
                if (e.code != FirestoreExceptionCode.PERMISSION_DENIED || parentUid.isBlank()) throw e
                AppLog.w(TAG, "The pairing code has expired", e)
                onLastError("sync.error.code_expired")
                return null
            }

            if (!codeDoc.exists) {
                onLastError("sync.error.code_not_found")
                return null
            }

            val childUid = codeDoc.getString("uid") ?: run {
                onLastError("sync.error.code_invalid")
                return null
            }

            if (childUid == parentUid) {
                onLastError("sync.error.code_self")
                return null
            }

            val linkedDocExists = db.collection("users").document(parentUid)
                .collection("linkedChildren").document(childUid)
                .get()
                .await()
                .exists
            val alreadyLinked = linkedDocExists || linkedChildren.any { it.uid == childUid }

            onLastError(null)
            ChildLinkPreview(
                code = upperCode,
                childUid = childUid,
                nickname = codeDoc.getTextOrNull("nickname") ?: "",
                avatar = codeDoc.getTextOrNull("avatar") ?: "🦊",
                isAlreadyLinked = alreadyLinked
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "previewChildByCode failed", e)
            onLastError("sync.error.code_check_failed")
            null
        }
    }

    suspend fun undoHalfLink(
        db: FirebaseFirestore,
        parentUid: String,
        preview: ChildLinkPreview,
        error: FirebaseFirestoreException,
        onLastError: (String?) -> Unit
    ) {
        AppLog.w(TAG, "The child's linkedParents refused the link", error)
        if (!preview.isAlreadyLinked) {
            withContext(NonCancellable) {
                try {
                    db.collection("users").document(parentUid).collection("linkedChildren").document(preview.childUid).delete().await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "Taking back the half-written link failed", e)
                }
            }
        }
        val expired = error.code == FirestoreExceptionCode.PERMISSION_DENIED
        onLastError(if (expired) "sync.error.code_expired" else "sync.error.link_failed")
    }

    suspend fun requestRoleChange(db: FirebaseFirestore, uid: String): CommandOutcome {
        if (uid.isBlank()) {
            AppLog.w(TAG, "Role change request skipped: not signed in")
            return SKIPPED
        }
        val profile = profileStore.get()
        return scope.async {
            val parentUids: List<String>
            var outcome = DONE
            try {
                parentUids = db.collection("users").document(uid)
                    .collection("linkedParents").get().await().documents.map { it.id }
                if (parentUids.isEmpty()) {
                    AppLog.w(TAG, "Role change request skipped: no linked parent")
                    return@async SKIPPED
                }
                val requestRef = db.collection("roleChangeRequests").document(uid)
                if (!requestRef.get().await().exists) {
                    val sent = sentOrQueued { requestRef.set(relationRequestToFirestore(profile.nickname, profile.avatar)) }
                    if (!sent) outcome = QUEUED
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Role change request failed", e)
                return@async FAILED
            }
            val wait = outcome == DONE
            parentUids.forEach { parentUid ->
                try {
                    val ref = roleRequestMessageRef(db, parentUid, uid)
                    sentOrQueued(wait) { ref.delete() }
                    sentOrQueued(wait) { ref.set(parentMessageToFirestore("role_request", uid, profile.nickname)) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "Role change request message failed", e)
                }
            }
            outcome
        }.await()
    }

    fun onOwnRoleChangeRequest(exists: Boolean) { _roleChangePending.value = exists }

    fun withdrawOrphanedRoleChangeRequest(db: FirebaseFirestore, uid: String) {
        if (uid.isBlank() || !_roleChangePending.value) return
        scope.launch {
            try {
                val parents = db.collection("users").document(uid)
                    .collection("linkedParents").get(Source.SERVER).await()
                if (parents.documents.isEmpty()) {
                    db.collection("roleChangeRequests").document(uid).delete().await()
                    AppLog.i(TAG) { "Orphaned role change request withdrawn" }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Withdrawing orphaned role change request failed", e)
            }
        }
    }

    fun withdrawOrphanedAccountDeletionRequest(db: FirebaseFirestore, uid: String) {
        if (uid.isBlank() || !profileStore.get().pendingDeletion) return
        scope.launch {
            try {
                val requestRef = db.collection("accountDeletionRequests").document(uid)
                if (!requestRef.get(Source.SERVER).await().exists) return@launch
                val parents = db.collection("users").document(uid)
                    .collection("linkedParents").get(Source.SERVER).await()
                if (parents.documents.isNotEmpty()) return@launch
                val batch = db.batch()
                batch.updateFields(db.collection("users").document(uid).collection("profile").document("data")) { "pendingDeletion" to false }
                batch.delete(requestRef)
                batch.commit().await()
                AppLog.i(TAG) { "Orphaned account deletion request withdrawn" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Withdrawing orphaned account deletion request failed", e)
            }
        }
    }

    suspend fun approveRoleChange(db: FirebaseFirestore, parentUid: String, childUid: String): CommandOutcome {
        if (parentUid.isBlank() || childUid.isBlank()) {
            AppLog.w(TAG, "Approve role change skipped: no user")
            return SKIPPED
        }
        return scope.async {
            try {
                if (!db.collection("roleChangeRequests").document(childUid).get().await().exists) {
                    AppLog.w(TAG, "Approve role change skipped: request already decided")
                    return@async SKIPPED
                }
                val batch = db.batch()
                val childProfileRef = db.collection("users").document(childUid)
                    .collection("profile").document("data")
                batch.update(childProfileRef, "role", UserRole.PARENT.key)
                batch.delete(db.collection("roleChangeRequests").document(childUid))
                batch.delete(db.collection("users").document(parentUid).collection("linkedChildren").document(childUid))
                batch.delete(db.collection("users").document(childUid).collection("linkedParents").document(parentUid))
                val otherParentsSnap = db.collection("users").document(childUid)
                    .collection("linkedParents").get().await()
                otherParentsSnap.documents.forEach { doc ->
                    if (doc.id != parentUid) {
                        batch.delete(doc.reference)
                        batch.delete(db.collection("users").document(doc.id).collection("linkedChildren").document(childUid))
                    }
                }
                withdrawRoleRequestMessages(db, batch, childUid, otherParentsSnap.documents.map { it.id } + parentUid)
                if (sentOrQueued { batch.commit() }) DONE else QUEUED
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Approve role change failed", e)
                FAILED
            }
        }.await()
    }

    suspend fun unlinkChild(db: FirebaseFirestore, parentUid: String, childUid: String): Boolean = try {
        commitUnlink(db, parentUid, childUid)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.w(TAG, "unlinkChild failed", e)
        false
    }

    private suspend fun commitUnlink(db: FirebaseFirestore, parentUid: String, childUid: String) {
        val ownLink = db.collection("users").document(parentUid).collection("linkedChildren").document(childUid)
        val childLink = db.collection("users").document(childUid).collection("linkedParents").document(parentUid)
        try {
            db.batch().apply {
                delete(ownLink)
                delete(childLink)
                set(db.collection("users").document(childUid).collection("messages").document, childMessageToFirestore("removal"))
            }.commit().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!e.isPermissionDenied()) throw e
            AppLog.i(TAG) { "The child already removed the link; unlinking without the message" }
            db.batch().apply {
                delete(ownLink)
                delete(childLink)
            }.commit().await()
        }
    }

    suspend fun denyRoleChange(db: FirebaseFirestore, parentUid: String, childUid: String): CommandOutcome {
        if (parentUid.isBlank() || childUid.isBlank()) {
            AppLog.w(TAG, "Deny role change skipped: no user")
            return SKIPPED
        }
        return scope.async {
            try {
                val requestRef = db.collection("roleChangeRequests").document(childUid)
                if (!requestRef.get().await().exists) {
                    AppLog.w(TAG, "Deny role change skipped: request already decided")
                    return@async SKIPPED
                }
                val parentUids = try {
                    db.collection("users").document(childUid).collection("linkedParents").get().await().documents.map { it.id }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "Deny role change: co-parents not read", e)
                    emptyList()
                }
                val batch = db.batch()
                batch.delete(requestRef)
                batch.set(
                    db.collection("users").document(childUid).collection("messages").document,
                    childMessageToFirestore("role_denied")
                )
                withdrawRoleRequestMessages(db, batch, childUid, parentUids + parentUid)
                if (sentOrQueued { batch.commit() }) DONE else QUEUED
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Deny role change failed", e)
                FAILED
            }
        }.await()
    }

    private fun withdrawRoleRequestMessages(db: FirebaseFirestore, batch: WriteBatch, childUid: String, parentUids: List<String>) {
        parentUids.distinct().forEach { batch.delete(roleRequestMessageRef(db, it, childUid)) }
    }

    private fun roleRequestMessageRef(db: FirebaseFirestore, parentUid: String, childUid: String) =
        db.collection("users").document(parentUid).collection("messages").document(roleRequestMessageId(childUid))

    suspend fun requestAccountDeletion(db: FirebaseFirestore, uid: String): CommandOutcome {
        if (uid.isBlank()) {
            AppLog.w(TAG, "Account deletion request skipped: not signed in")
            return SKIPPED
        }
        val profile = profileStore.get()
        return scope.async {
            val parentUids: List<String>
            val outcome: CommandOutcome
            try {
                parentUids = db.collection("users").document(uid)
                    .collection("linkedParents").get().await().documents.map { it.id }
                val reqRef = db.collection("accountDeletionRequests").document(uid)
                val batch = db.batch()
                batch.updateFields(db.collection("users").document(uid).collection("profile").document("data")) { "pendingDeletion" to true }
                if (!reqRef.get(Source.SERVER).await().exists) {
                    batch.set(reqRef, relationRequestToFirestore(profile.nickname, profile.avatar))
                }
                outcome = if (sentOrQueued { batch.commit() }) DONE else QUEUED
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Account deletion request failed", e)
                return@async FAILED
            }
            val wait = outcome == DONE
            parentUids.forEach { parentUid ->
                try {
                    val ref = accountMessageRef(db, parentUid, DELETE_REQUEST, uid)
                    sentOrQueued(wait) { ref.delete() }
                    sentOrQueued(wait) { ref.set(parentMessageToFirestore(DELETE_REQUEST, uid, profile.nickname)) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "Account deletion request message failed", e)
                }
            }
            outcome
        }.await()
    }

    suspend fun approveAccountDeletion(db: FirebaseFirestore, parentUid: String, childUid: String, childNickname: String?): CommandOutcome {
        if (parentUid.isBlank() || childUid.isBlank()) {
            AppLog.w(TAG, "Approve account deletion skipped: no user")
            return SKIPPED
        }
        return scope.async {
            try {
                val requestRef = db.collection("accountDeletionRequests").document(childUid)
                if (!requestRef.get(Source.SERVER).await().exists) {
                    AppLog.w(TAG, "Approve account deletion skipped: request already decided")
                    return@async SKIPPED
                }
                val parentUids = db.collection("users").document(childUid)
                    .collection("linkedParents").get().await().documents.map { it.id }
                val linkedParentUids = parentUids.filter { pUid ->
                    db.collection("users").document(pUid).collection("linkedChildren").document(childUid)
                        .get(Source.SERVER).await().exists
                }
                val coParents = linkedParentUids.filter { it != parentUid }
                coParents.forEach { pUid ->
                    try {
                        sentOrQueued {
                            accountMessageRef(db, pUid, CHILD_DELETION_APPROVED, childUid).delete()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLog.w(TAG, "Clearing an old approval message failed", e)
                    }
                }
                val batch = db.batch()
                val childProfileRef = db.collection("users").document(childUid)
                    .collection("profile").document("data")
                batch.update(childProfileRef, mapOf("isInactive" to true, "pendingDeletion" to true))
                linkedParentUids.forEach { pUid ->
                    val linkRef = db.collection("users").document(pUid)
                        .collection("linkedChildren").document(childUid)
                    batch.updateFields(linkRef) { "isInactive" to true }
                }
                batch.delete(requestRef)
                val msgRef = db.collection("users").document(childUid).collection("messages").document
                batch.set(msgRef, childMessageToFirestore("delete_approved"))
                coParents.forEach { pUid ->
                    batch.set(
                        accountMessageRef(db, pUid, CHILD_DELETION_APPROVED, childUid),
                        parentMessageToFirestore(CHILD_DELETION_APPROVED, childUid, childNickname?.takeIf { it.isNotBlank() })
                    )
                }
                (parentUids + parentUid).distinct().forEach { batch.delete(accountMessageRef(db, it, DELETE_REQUEST, childUid)) }
                if (sentOrQueued { batch.commit() }) DONE else QUEUED
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Approve account deletion failed", e)
                FAILED
            }
        }.await()
    }

    suspend fun denyAccountDeletion(db: FirebaseFirestore, parentUid: String, childUid: String): CommandOutcome {
        if (childUid.isBlank()) {
            AppLog.w(TAG, "Deny account deletion skipped: no user")
            return SKIPPED
        }
        return scope.async {
            try {
                val requestRef = db.collection("accountDeletionRequests").document(childUid)
                if (!requestRef.get(Source.SERVER).await().exists) {
                    AppLog.w(TAG, "Deny account deletion skipped: request already decided")
                    return@async SKIPPED
                }
                val parentUids = try {
                    db.collection("users").document(childUid).collection("linkedParents").get().await().documents.map { it.id }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "Deny account deletion: co-parents not read", e)
                    emptyList()
                }
                val batch = db.batch()
                val childProfileRef = db.collection("users").document(childUid)
                    .collection("profile").document("data")
                batch.updateFields(childProfileRef) { "pendingDeletion" to false }
                batch.delete(requestRef)
                (parentUids + parentUid).filter { it.isNotBlank() }.distinct()
                    .forEach { batch.delete(accountMessageRef(db, it, DELETE_REQUEST, childUid)) }
                if (sentOrQueued { batch.commit() }) DONE else QUEUED
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Deny account deletion failed", e)
                FAILED
            }
        }.await()
    }

    private suspend fun sentOrQueued(wait: Boolean = true, write: suspend () -> Unit): Boolean {
        if (!wait) {
            scope.issueWithoutWaiting(write)
            return false
        }
        return withTimeoutOrNull(WRITE_TIMEOUT) {
            write()
            true
        } ?: false
    }

    private fun accountMessageRef(db: FirebaseFirestore, inboxUid: String, type: String, childUid: String) =
        db.collection("users").document(inboxUid).collection("messages").document(childMessageId(type, childUid))

    fun deleteMessage(db: FirebaseFirestore, uid: String, messageId: String) {
        scope.launch {
            try {
                db.collection("users").document(uid)
                    .collection("messages").document(messageId).delete().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Delete message failed", e)
            }
        }
    }

    companion object {
        private const val TAG = "RelationSyncManager"
        internal val WRITE_TIMEOUT = 15.seconds

        fun roleRequestMessageId(childUid: String) = childMessageId("role_request", childUid)

        const val DELETE_REQUEST = "delete_request"
        const val CHILD_DELETION_APPROVED = "child_deletion_approved"

        val WITHDRAWN_ON_ACCOUNT_DELETION = listOf("role_request", DELETE_REQUEST)

        fun childMessageId(type: String, childUid: String) = "${type}_$childUid"
    }
}

internal fun CoroutineScope.issueWithoutWaiting(write: suspend () -> Unit) {
    var failure: Exception? = null
    launch(start = UNDISPATCHED) {
        try {
            write()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = e
        }
    }.cancel()
    failure?.let { throw it }
}
