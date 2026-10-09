package ee.nano.sync

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.*
import ee.nano.domain.enum.UserRole
import ee.nano.util.AppStrings
import ee.nano.util.AppLanguage
import ee.nano.data.remote.getSafeTimestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.absoluteValue
import ee.nano.util.AppLog

class RelationSyncManager(
    private val scope: CoroutineScope,
    private val profileStore: UserProfileStore,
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

    suspend fun generatePairingCode(db: FirebaseFirestore, currentUid: String, onLastError: (String?) -> Unit): String? {
        val profile = profileStore.get()
        return try {
            val code = newPairingCode()

            db.collection("pairingCodes").document(code)
                .set(mapOf(
                    "uid"      to currentUid,
                    "nickname" to profile.nickname,
                    "avatar"   to profile.avatar
                ))
                .await()

            try {
                publishPairingCodeInProfile(db, currentUid, profile, code)
            } catch (e: Exception) {
                withContext(NonCancellable) {
                    try { db.collection("pairingCodes").document(code).delete().await() }
                    catch (cleanup: Exception) { AppLog.w(TAG, "Withdrawing an unsaved pairing code failed", cleanup) }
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
            code
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "generatePairingCode failed", e)
            onLastError("sync.error.code_generate_failed")
            null
        }
    }

    private suspend fun publishPairingCodeInProfile(db: FirebaseFirestore, currentUid: String, profile: UserProfile, code: String) {
        try {
            db.collection("users").document(currentUid)
                .collection("profile").document("data")
                .update("pairingCode", code)
                .await()
        } catch (e: FirebaseFirestoreException) {
            if (e.code != FirebaseFirestoreException.Code.NOT_FOUND) throw e
            db.collection("users").document(currentUid)
                .collection("profile").document("data")
                .set(mapOf(
                    "nickname"    to profile.nickname,
                    "avatar"      to profile.avatar,
                    "pairingCode" to code
                ), SetOptions.merge())
                .await()
        }
    }

    suspend fun previewChildByCode(db: FirebaseFirestore, parentUid: String, code: String, linkedChildren: List<LinkedChild>, onLastError: (String?) -> Unit): ChildLinkPreview? {
        val upperCode = code.uppercase(Locale.ROOT)
        return try {
            val codeDoc = db.collection("pairingCodes").document(upperCode)
                .get()
                .await()

            if (!codeDoc.exists()) {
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
                .exists()
            val alreadyLinked = linkedDocExists || linkedChildren.any { it.uid == childUid }

            onLastError(null)
            ChildLinkPreview(
                code = upperCode,
                childUid = childUid,
                nickname = codeDoc.getString("nickname") ?: "",
                avatar = codeDoc.getString("avatar") ?: "🦊",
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

    fun requestRoleChange(db: FirebaseFirestore, uid: String) {
        if (uid.isBlank()) { AppLog.w(TAG, "Role change request skipped: not signed in"); return }
        val profile = profileStore.get()
        scope.launch {
            val parentUids: List<String>
            try {
                parentUids = db.collection("users").document(uid)
                    .collection("linkedParents").get().await().documents.map { it.id }
                if (parentUids.isEmpty()) {
                    AppLog.w(TAG, "Role change request skipped: no linked parent")
                    return@launch
                }
                val requestRef = db.collection("roleChangeRequests").document(uid)
                if (!requestRef.get().await().exists()) {
                    requestRef.set(mapOf(
                        "nickname" to profile.nickname,
                        "avatar" to profile.avatar,
                        "timestamp" to FieldValue.serverTimestamp()
                    )).await()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Role change request failed", e)
                return@launch
            }
            parentUids.forEach { parentUid ->
                try {
                    val ref = roleRequestMessageRef(db, parentUid, uid)
                    ref.delete().await()
                    ref.set(mapOf(
                        "type" to "role_request",
                        "childUid" to uid,
                        "childNickname" to profile.nickname,
                        "timestamp" to FieldValue.serverTimestamp()
                    )).await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "Role change request message failed", e)
                }
            }
        }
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

    fun approveRoleChange(db: FirebaseFirestore, parentUid: String, childUid: String) {
        if (parentUid.isBlank() || childUid.isBlank()) { AppLog.w(TAG, "Approve role change skipped: no user"); return }
        scope.launch {
            try {
                if (!db.collection("roleChangeRequests").document(childUid).get().await().exists()) {
                    AppLog.w(TAG, "Approve role change skipped: request already decided")
                    return@launch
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
                batch.commit().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Approve role change failed", e)
            }
        }
    }

    fun denyRoleChange(db: FirebaseFirestore, parentUid: String, childUid: String) {
        if (parentUid.isBlank() || childUid.isBlank()) { AppLog.w(TAG, "Deny role change skipped: no user"); return }
        scope.launch {
            try {
                val requestRef = db.collection("roleChangeRequests").document(childUid)
                if (!requestRef.get().await().exists()) {
                    AppLog.w(TAG, "Deny role change skipped: request already decided")
                    return@launch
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
                    db.collection("users").document(childUid).collection("messages").document(),
                    mapOf("type" to "role_denied", "timestamp" to FieldValue.serverTimestamp())
                )
                withdrawRoleRequestMessages(db, batch, childUid, parentUids + parentUid)
                batch.commit().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Deny role change failed", e)
            }
        }
    }

    private fun withdrawRoleRequestMessages(db: FirebaseFirestore, batch: WriteBatch, childUid: String, parentUids: List<String>) {
        parentUids.distinct().forEach { batch.delete(roleRequestMessageRef(db, it, childUid)) }
    }

    private fun roleRequestMessageRef(db: FirebaseFirestore, parentUid: String, childUid: String) =
        db.collection("users").document(parentUid).collection("messages").document(roleRequestMessageId(childUid))

    fun requestAccountDeletion(db: FirebaseFirestore, uid: String) {
        if (uid.isBlank()) { AppLog.w(TAG, "Account deletion request skipped: not signed in"); return }
        val profile = profileStore.get()
        scope.launch {
            val parentUids: List<String>
            try {
                parentUids = db.collection("users").document(uid)
                    .collection("linkedParents").get().await().documents.map { it.id }
                val reqRef = db.collection("accountDeletionRequests").document(uid)
                val batch = db.batch()
                batch.update(db.collection("users").document(uid).collection("profile").document("data"), "pendingDeletion", true)
                if (!reqRef.get(Source.SERVER).await().exists()) {
                    batch.set(reqRef, mapOf(
                        "nickname" to profile.nickname,
                        "avatar" to profile.avatar,
                        "timestamp" to FieldValue.serverTimestamp()
                    ))
                }
                batch.commit().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Account deletion request failed", e)
                return@launch
            }
            parentUids.forEach { parentUid ->
                try {
                    val ref = accountMessageRef(db, parentUid, DELETE_REQUEST, uid)
                    ref.delete().await()
                    ref.set(mapOf(
                        "type" to DELETE_REQUEST,
                        "childUid" to uid,
                        "childNickname" to profile.nickname,
                        "timestamp" to FieldValue.serverTimestamp()
                    )).await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "Account deletion request message failed", e)
                }
            }
        }
    }

    fun approveAccountDeletion(db: FirebaseFirestore, parentUid: String, childUid: String, childNickname: String?) {
        if (parentUid.isBlank() || childUid.isBlank()) { AppLog.w(TAG, "Approve account deletion skipped: no user"); return }
        scope.launch {
            try {
                val requestRef = db.collection("accountDeletionRequests").document(childUid)
                if (!requestRef.get(Source.SERVER).await().exists()) {
                    AppLog.w(TAG, "Approve account deletion skipped: request already decided")
                    return@launch
                }
                val parentUids = db.collection("users").document(childUid)
                    .collection("linkedParents").get().await().documents.map { it.id }
                val linkedParentUids = parentUids.filter { pUid ->
                    db.collection("users").document(pUid).collection("linkedChildren").document(childUid)
                        .get(Source.SERVER).await().exists()
                }
                val coParents = linkedParentUids.filter { it != parentUid }
                coParents.forEach { pUid ->
                    try { accountMessageRef(db, pUid, CHILD_DELETION_APPROVED, childUid).delete().await() }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { AppLog.w(TAG, "Clearing an old approval message failed", e) }
                }
                val batch = db.batch()
                val childProfileRef = db.collection("users").document(childUid)
                    .collection("profile").document("data")
                batch.update(childProfileRef, mapOf(
                    "isInactive" to true,
                    "pendingDeletion" to true
                ))
                linkedParentUids.forEach { pUid ->
                    val linkRef = db.collection("users").document(pUid)
                        .collection("linkedChildren").document(childUid)
                    batch.update(linkRef, "isInactive", true)
                }
                batch.delete(requestRef)
                val msgRef = db.collection("users").document(childUid).collection("messages").document()
                batch.set(msgRef, mapOf("type" to "delete_approved", "timestamp" to FieldValue.serverTimestamp()))
                coParents.forEach { pUid ->
                    batch.set(accountMessageRef(db, pUid, CHILD_DELETION_APPROVED, childUid), buildMap {
                        put("type", CHILD_DELETION_APPROVED)
                        put("childUid", childUid)
                        childNickname?.takeIf { it.isNotBlank() }?.let { put("childNickname", it) }
                        put("timestamp", FieldValue.serverTimestamp())
                    })
                }
                (parentUids + parentUid).distinct().forEach { batch.delete(accountMessageRef(db, it, DELETE_REQUEST, childUid)) }
                batch.commit().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Approve account deletion failed", e)
            }
        }
    }

    fun denyAccountDeletion(db: FirebaseFirestore, parentUid: String, childUid: String) {
        if (childUid.isBlank()) { AppLog.w(TAG, "Deny account deletion skipped: no user"); return }
        scope.launch {
            try {
                val requestRef = db.collection("accountDeletionRequests").document(childUid)
                if (!requestRef.get(Source.SERVER).await().exists()) {
                    AppLog.w(TAG, "Deny account deletion skipped: request already decided")
                    return@launch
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
                batch.update(childProfileRef, "pendingDeletion", false)
                batch.delete(requestRef)
                (parentUids + parentUid).filter { it.isNotBlank() }.distinct()
                    .forEach { batch.delete(accountMessageRef(db, it, DELETE_REQUEST, childUid)) }
                batch.commit().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Deny account deletion failed", e)
            }
        }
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

        fun roleRequestMessageId(childUid: String) = childMessageId("role_request", childUid)

        const val DELETE_REQUEST = "delete_request"
        const val CHILD_DELETION_APPROVED = "child_deletion_approved"

        val WITHDRAWN_ON_ACCOUNT_DELETION = listOf("role_request", DELETE_REQUEST)

        fun childMessageId(type: String, childUid: String) = "${type}_$childUid"
    }
}
