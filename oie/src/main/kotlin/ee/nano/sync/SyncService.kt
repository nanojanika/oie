package ee.nano.sync

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
import ee.nano.data.local.DiaryDao
import ee.nano.data.local.UserProfileStore
import ee.nano.data.remote.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.notification.MedicationReminderScheduler
import ee.nano.notification.ReminderSyncManager
import ee.nano.util.AppStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.absoluteValue

class SyncService(
    private val context: Context,
    private val scope: CoroutineScope,
    private val profileStore: UserProfileStore,
    private val dao: DiaryDao
) {
    private val authManager = AuthSyncManager(scope, profileStore)
    private val profileManager = ProfileSyncManager(scope, profileStore)
    private val _writeRejected = MutableStateFlow(false)
    private val diaryManager = DiarySyncManager(scope) { _writeRejected.value = true }
    private val medicationManager = MedicationSyncManager(scope) { _writeRejected.value = true }
    private val relationManager = RelationSyncManager(scope, profileStore)

    val isAvailable: StateFlow<Boolean> = authManager.isAvailable
    val currentUid: StateFlow<String?> = authManager.currentUid
    val linkedChildren: StateFlow<List<LinkedChild>> = profileManager.linkedChildren
    val childrenQuickMarks: StateFlow<Map<String, List<QuickMark>>> = diaryManager.childrenQuickMarks
    val childrenDiaryEntries: StateFlow<Map<String, List<DiaryEntry>>> = diaryManager.childrenDiaryEntries
    val childrenDiaryDetails: StateFlow<Map<String, List<DiaryEntryWithDetails>>> = diaryManager.childrenDiaryDetails
    val childrenSymptomMarks: StateFlow<Map<String, List<SymptomMark>>> = diaryManager.childrenSymptomMarks
    val childrenMedicationEntries: StateFlow<Map<String, List<MedicationEntry>>> = medicationManager.childrenMedicationEntries
    val childrenMedicationRecords: StateFlow<Map<String, List<MedicationRecord>>> = medicationManager.childrenMedicationRecords
    val childrenMedicationTakenLogs: StateFlow<Map<String, List<MedicationTakenLog>>> = medicationManager.childrenMedicationTakenLogs
    val childrenEvidenceErrors: StateFlow<Map<String, Map<String, String>>> = diaryManager.childrenEvidenceErrors
    val hasLinkedParents: StateFlow<Boolean> = profileManager.hasLinkedParents
    val linkedParentsList: StateFlow<List<LinkedParent>> = profileManager.linkedParentsList
    val remoteOwnSymptomMarks: StateFlow<List<SymptomMark>> = diaryManager.remoteOwnSymptomMarks
    val remoteOwnMedicationEntries: StateFlow<List<MedicationEntry>> = medicationManager.remoteOwnMedicationEntries
    val remoteOwnMedicationRecords: StateFlow<List<MedicationRecord>> = medicationManager.remoteOwnMedicationRecords
    val remoteOwnMedicationTakenLogs: StateFlow<List<MedicationTakenLog>> = medicationManager.remoteOwnMedicationTakenLogs
    val remoteOwnQuickMarks: StateFlow<List<QuickMark>> = diaryManager.remoteOwnQuickMarks
    val remoteOwnDiaryEntries: StateFlow<List<DiaryEntry>> = diaryManager.remoteOwnDiaryEntries
    val remoteOwnDiaryDetails: StateFlow<List<DiaryEntryWithDetails>> = diaryManager.remoteOwnDiaryDetails
    val dependents: StateFlow<List<DependentPerson>> = profileManager.dependents
    val dependentSymptomMarks: StateFlow<Map<String, List<SymptomMark>>> = diaryManager.dependentSymptomMarks
    val dependentQuickMarks: StateFlow<Map<String, List<QuickMark>>> = diaryManager.dependentQuickMarks
    val dependentDiaryDetails: StateFlow<Map<String, List<DiaryEntryWithDetails>>> = diaryManager.dependentDiaryDetails
    val dependentMedicationEntries: StateFlow<Map<String, List<MedicationEntry>>> = medicationManager.dependentMedicationEntries
    val dependentMedicationRecords: StateFlow<Map<String, List<MedicationRecord>>> = medicationManager.dependentMedicationRecords
    val dependentMedicationTakenLogs: StateFlow<Map<String, List<MedicationTakenLog>>> = medicationManager.dependentMedicationTakenLogs
    val roleChangeRequests: StateFlow<List<RoleChangeRequest>> = relationManager.roleChangeRequests
    val accountDeletionRequests: StateFlow<List<AccountDeletionRequest>> = relationManager.accountDeletionRequests
    val systemMessages: StateFlow<List<SystemMessage>> = relationManager.systemMessages
    val roleChangePending: StateFlow<Boolean> = relationManager.roleChangePending
    val lastError: StateFlow<String?> = authManager.lastError
    val remoteProfile: StateFlow<UserProfile?> = profileManager.remoteProfile
    val isGuestSession: StateFlow<Boolean> = authManager.isGuestSession
    val writeRejected: StateFlow<Boolean> = _writeRejected

    private val listenerManager = FirestoreListenerManager()

    private val reminderSyncManager = ReminderSyncManager(context, this, dao, scope)

    init {
        tryInit()
        reminderSyncManager.start()
    }

    private fun tryInit() {
        try {
            val hadLegacyGuestSession = profileStore.neutralizeLegacyGuestSession()
            val app = context.applicationContext as? ee.nano.app.OieApp
            if (app != null && !app.firebaseAvailable) {
                authManager.setAvailable(false)
                return
            }

            authManager.initialize(FirebaseAuth.getInstance(), FirebaseFirestore.getInstance())
            val currentUser = authManager.auth?.currentUser
            if (currentUser != null) {
                scope.launch {
                    if (hadLegacyGuestSession && !currentUser.isAnonymous) {
                        authManager.auth?.signOut()
                        signInAnonymously()
                    } else {
                        onSignedIn(currentUser.uid)
                    }
                }
            } else {
                scope.launch { signInAnonymously() }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Firebase init failed: ${e.message}")
            authManager.setAvailable(false)
        }
    }

    fun onGoogleSignInComplete(uid: String) {
        authManager.onGoogleSignInComplete(uid) { onSignedIn(uid) }
    }

    fun onGuestSignedIn(uid: String) {
        authManager.onGuestSignedIn(
            uid = uid,
            resetListeners = { resetListeners() },
            clearRemoteDataFlows = { clearRemoteDataFlows() },
            fetchRemoteProfile = { profileManager.fetchRemoteProfile(dbOrThrow(), uid) },
            listenToLinkedChildren = { listenToLinkedChildren(uid) },
            listenToDependents = { listenToDependents(uid) },
            listenToLinkedParents = { listenToLinkedParents(uid) },
            listenToOwnRemoteData = { listenToOwnRemoteData(uid) }
        )
    }

    fun signOutAndRestore() {
        authManager.signOutAndRestore(
            resetListeners = { resetListeners() },
            clearRemoteDataFlows = { clearRemoteDataFlows() },
            onAnonymousSignIn = { signInAnonymously() }
        )
    }

    private suspend fun signInAnonymously() {
        authManager.signInAnonymously { onSignedIn(it) }
    }

    private suspend fun onSignedIn(uid: String) {
        resetListeners()
        clearRemoteDataFlows()
        authManager.setCurrentUid(uid)
        profileManager.setRemoteProfile(null)
        authManager.setGuestSession(false)
        profileStore.setFirebaseUid(uid)
        profileManager.uploadProfile(dbOrThrow(), uid)
        listenToLinkedChildren(uid)
        listenToDependents(uid)
        listenToLinkedParents(uid)
        listenToMessages(uid)
        profileManager.listenToOwnProfile(dbOrThrow(), uid) { relationManager.setRoleChangePending(it) }
    }

    private fun clearRemoteDataFlows() {
        _writeRejected.value = false
        profileManager.clear()
        diaryManager.clear()
        medicationManager.clear()
        relationManager.clear()
    }

    private fun clearOwnRemoteDataFlows() {
        diaryManager.clearOwn()
        medicationManager.clearOwn()
    }

    private fun removeOwnRemoteDataListeners() {
        listenerManager.removeOwnRemoteDataListeners()
    }

    fun uploadQuickMark(uid: String, mark: QuickMark, isCorrection: Boolean = false) {
        val current = currentUid.value ?: return
        val isDep = dependents.value.any { it.id == uid }
        diaryManager.uploadQuickMark(dbOrThrow(), current, uid, mark, isDep, isCorrection)
    }
    fun deleteQuickMarkRemote(uid: String, markId: Long) {
        val current = currentUid.value ?: return
        val isDep = dependents.value.any { it.id == uid }
        diaryManager.deleteQuickMarkRemote(dbOrThrow(), current, uid, markId, isDep)
    }
    fun uploadSymptomMark(uid: String, mark: SymptomMark) = diaryManager.uploadSymptomMark(dbOrThrow(), uid, mark)
    fun deleteSymptomMarkRemote(uid: String, markId: Long) = diaryManager.deleteSymptomMarkRemote(dbOrThrow(), uid, markId)
    fun uploadMedicationRecord(uid: String, record: MedicationRecord) = medicationManager.uploadMedicationRecord(dbOrThrow(), uid, record)
    fun deleteMedicationRecordRemote(uid: String, recordId: Long) = medicationManager.deleteMedicationRecordRemote(dbOrThrow(), uid, recordId)
    fun uploadMedicationEntry(uid: String, entry: MedicationEntry, record: MedicationRecord? = null) {
        val current = currentUid.value ?: return
        val isDep = dependents.value.any { it.id == uid }
        medicationManager.uploadMedicationEntry(dbOrThrow(), current, uid, entry, record, isDep)
    }
    fun deleteMedicationEntryRemote(uid: String, entryId: Long) {
        val current = currentUid.value ?: return
        val isDep = dependents.value.any { it.id == uid }
        medicationManager.deleteMedicationEntryRemote(dbOrThrow(), current, uid, entryId, isDep)
    }
    fun uploadMedicationTakenLog(uid: String, log: MedicationTakenLog) {
        val current = currentUid.value ?: return
        scope.launch {
            try {
                medicationManager.uploadMedicationTakenLogAwait(dbOrThrow(), current, uid, log) { u, c -> resolveDependentTarget(u, c) }
            } catch (e: Exception) {
                Log.w(TAG, "Log upload failed: ${e.message}")
                if (e.isPermissionDenied()) _writeRejected.value = true
            }
        }
    }
    suspend fun uploadMedicationTakenLogAwait(uid: String, log: MedicationTakenLog) {
        val current = currentUid.value ?: error("No user")
        medicationManager.uploadMedicationTakenLogAwait(dbOrThrow(), current, uid, log) { u, c -> resolveDependentTarget(u, c) }
    }
    fun deleteMedicationTakenLogRemote(uid: String, logId: Long) {
        val current = currentUid.value ?: return
        val isDep = dependents.value.any { it.id == uid }
        medicationManager.deleteMedicationTakenLogRemote(dbOrThrow(), current, uid, logId, isDep)
    }
    fun uploadDiaryEntry(uid: String, entry: DiaryEntry) =
        uploadDiaryEntryFull(uid, entry, emptyList(), emptyList(), emptyList())

    fun uploadDiaryEntryFull(uid: String, entry: DiaryEntry, s: List<DiarySymptom>, a: List<AllergenEntry>, sr: List<SymptomRecord>) {
        val current = currentUid.value ?: return
        val isDep = dependents.value.any { it.id == uid }
        diaryManager.uploadDiaryEntryFull(dbOrThrow(), current, uid, entry, s, a, sr, isDep)
    }

    fun deleteDiaryEntryRemote(uid: String, entryId: Long) {
        val current = currentUid.value ?: return
        val isDep = dependents.value.any { it.id == uid }
        diaryManager.deleteDiaryEntryRemote(dbOrThrow(), current, uid, entryId, isDep)
    }

    suspend fun loadProfileFromFirestore(uid: String): UserProfile? =
        profileManager.loadProfileFromFirestore(dbOrThrow(), uid)

    suspend fun awaitCurrentUid(timeoutMillis: Long = 5000L) = authManager.awaitCurrentUid(timeoutMillis)

    suspend fun generatePairingCode(): String? = relationManager.generatePairingCode(dbOrThrow(), currentUid.value ?: "", { authManager.setLastError(it) })
    fun listenToPairingCodeDeletion(code: String, onDeleted: () -> Unit) {
        val reg = dbOrThrow().collection("pairingCodes").document(code)
            .addSnapshotListener { snap, _ -> if (snap != null && !snap.exists()) { onDeleted(); listenerManager.setPairingCodeListener(null) } }
        listenerManager.setPairingCodeListener(reg)
    }
    suspend fun previewChildByCode(code: String) = relationManager.previewChildByCode(dbOrThrow(), currentUid.value ?: "", code, linkedChildren.value, { authManager.setLastError(it) })
    suspend fun linkChildByCode(code: String, allowExistingUpdate: Boolean = false): LinkedChild? {
        val db = dbOrThrow()
        val parentUid = currentUid.value ?: return null
        val preview = previewChildByCode(code) ?: return null
        if (preview.isAlreadyLinked && !allowExistingUpdate) { authManager.setLastError("Laps on juba seotud."); return null }
        return try {
            db.collection("users").document(parentUid).collection("linkedChildren").document(preview.childUid)
                .set(mapOf("nickname" to preview.nickname, "avatar" to preview.avatar)).await()
            db.collection("users").document(preview.childUid).collection("linkedParents").document(parentUid)
                .set(mapOf("nickname" to profileStore.get().nickname, "avatar" to profileStore.get().avatar, "pairingCode" to preview.code)).await()
            try { db.collection("pairingCodes").document(preview.code).delete().await() } catch (_: Exception) {}
            try { db.collection("users").document(preview.childUid).collection("profile").document("data").update("pairingCode", null).await() } catch (_: Exception) {}
            val child = LinkedChild(preview.childUid, preview.nickname, preview.avatar, preview.childUid.hashCode().absoluteValue % CHILD_PALETTE.size)
            profileManager.setLinkedChildren(linkedChildren.value + child)
            listenToChildMarks(preview.childUid)
            profileStore.setPairingCode(null)
            child
        } catch (e: Exception) { authManager.setLastError("Sidumine ebaõnnestus: ${e.message}"); null }
    }
    fun unlinkChild(childUid: String) {
        val db = dbOrThrow()
        val parentUid = currentUid.value ?: return
        scope.launch {
            try { db.collection("users").document(parentUid).collection("linkedChildren").document(childUid).delete().await() } catch (_: Exception) {}
            try {
                val batch = db.batch()
                batch.delete(db.collection("users").document(childUid).collection("linkedParents").document(parentUid))
                batch.set(db.collection("users").document(childUid).collection("messages").document(), mapOf("type" to "removal", "timestamp" to FieldValue.serverTimestamp()))
                batch.commit().await()
            } catch (_: Exception) {}
        }
        listenerManager.removeChildListeners(childUid)
        profileManager.removeLinkedChild(childUid)
        diaryManager.onChildRemoved(childUid)
        medicationManager.onChildRemoved(childUid)
    }

    fun requestRoleChange() = relationManager.requestRoleChange(dbOrThrow(), currentUid.value ?: "")
    fun approveRoleChange(childUid: String) = relationManager.approveRoleChange(dbOrThrow(), currentUid.value ?: "", childUid)
    fun denyRoleChange(childUid: String) = relationManager.denyRoleChange(dbOrThrow(), childUid)
    fun requestAccountDeletion() = relationManager.requestAccountDeletion(dbOrThrow(), currentUid.value ?: "")
    fun approveAccountDeletion(childUid: String) {
        val nickname = linkedChildren.value.find { it.uid == childUid }?.nickname
        scope.launch {
            val parents = dbOrThrow().collection("users").document(childUid).collection("linkedParents").get().await().documents.map { it.id }
            relationManager.approveAccountDeletion(dbOrThrow(), currentUid.value ?: "", childUid, nickname, parents)
        }
    }
    fun denyAccountDeletion(childUid: String) = relationManager.denyAccountDeletion(dbOrThrow(), childUid)
    fun deleteMessage(messageId: String) = relationManager.deleteMessage(dbOrThrow(), currentUid.value ?: "", messageId)

    suspend fun deleteAccount(): Boolean {
        val uid = currentUid.value ?: return false
        val db = dbOrThrow()
        try {
            val userDoc = db.collection("users").document(uid)
            val ownMarks = db.collection("marks").document(uid)
            val data = mutableListOf<DocumentReference>()
            MARK_COLLECTIONS.forEach { coll -> ownMarks.collection(coll).serverDocs().forEach { data.add(it.reference) } }
            val dependentDocs = userDoc.collection("dependents").serverDocs().map { it.reference }
            dependentDocs.forEach { dep ->
                MARK_COLLECTIONS.forEach { coll ->
                    ownMarks.collection("dependents").document(dep.id).collection(coll).serverDocs().forEach { data.add(it.reference) }
                }
            }
            userDoc.collection("messages").serverDocs().forEach { data.add(it.reference) }
            data.add(db.collection("roleChangeRequests").document(uid))
            data.add(db.collection("accountDeletionRequests").document(uid))

            val links = mutableListOf<DocumentReference>()
            userDoc.collection("linkedChildren").serverDocs().forEach {
                links.add(it.reference); links.add(db.collection("users").document(it.id).collection("linkedParents").document(uid))
            }
            userDoc.collection("linkedParents").serverDocs().forEach {
                links.add(it.reference); links.add(db.collection("users").document(it.id).collection("linkedChildren").document(uid))
            }
            setOfNotNull(profileStore.get().pairingCode, remoteProfile.value?.pairingCode).forEach { code ->
                val codeDoc = db.collection("pairingCodes").document(code).get(Source.SERVER).await()
                if (codeDoc.exists() && codeDoc.getString("uid") == uid) links.add(codeDoc.reference)
            }

            deleteInBatches(db, data)
            deleteInBatches(db, dependentDocs)
            deleteInBatches(db, links)
            deleteInBatches(db, listOf(userDoc.collection("profile").document("data")))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "deleteAccount failed: ${e.message}")
            authManager.setLastError("Konto kustutamine ebaõnnestus: ${e.message}")
            return false
        }
        dao.clearAllUserData()
        profileStore.clearProfile()
        signOutAndRestore()
        return true
    }

    fun createDependent(parentUid: String, nickname: String, avatar: String) = profileManager.createDependent(dbOrThrow(), parentUid, nickname, avatar, { authManager.setLastError(it) })
    fun updateDependent(parentUid: String, depId: String, nickname: String, avatar: String) = profileManager.updateDependent(dbOrThrow(), parentUid, depId, nickname, avatar, { authManager.setLastError(it) })
    suspend fun deleteDependent(parentUid: String, depId: String): Boolean =
        profileManager.deleteDependent(dbOrThrow(), parentUid, depId, { authManager.setLastError(it) }) {
            listenerManager.removeDependentListeners(depId)
            try {
                cancelDependentReminders(depId)
                dao.deleteAllForTarget(depId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "deleteDependent local cleanup failed: ${e.message}")
                authManager.setLastError("Isiku kohalike andmete kustutamine ebaõnnestus: ${e.message}")
            }
            diaryManager.onDependentRemoved(depId)
            medicationManager.onDependentRemoved(depId)
        }

    private suspend fun cancelDependentReminders(depId: String) {
        val ids = dao.getAllMedicationEntriesTarget(depId).flatMap { listOfNotNull(it.id, it.remoteId) } +
            dependentMedicationEntries.value[depId].orEmpty().map { it.id }
        ids.toSet().forEach { MedicationReminderScheduler.cancelReminder(context, it, depId) }
    }
    fun uploadDependentSymptomMark(pUid: String, dId: String, mark: SymptomMark) = diaryManager.uploadDependentSymptomMark(dbOrThrow(), pUid, dId, mark)
    fun deleteDependentSymptomMark(pUid: String, dId: String, mId: Long) = diaryManager.deleteDependentSymptomMark(dbOrThrow(), pUid, dId, mId)
    fun uploadCurrentProfile() { currentUid.value?.let { scope.launch { profileManager.uploadProfile(dbOrThrow(), it) } } }
    fun getOwnerNickname(): String? = profileStore.get().nickname

    private fun listenToLinkedChildren(parentUid: String) = profileManager.listenToLinkedChildren(dbOrThrow(), parentUid,
        onChildAdded = { listenToChildMarks(it) },
        onChildRequestsListen = { listenToAccountDeletionRequest(it); listenToRoleChangeRequest(it) },
        onChildRequestsListenerRemove = { removeChildRequestListeners(it) }
    )

    private fun removeChildRequestListeners(childUid: String) {
        listenerManager.removeAccountDeletionListener(childUid)
        listenerManager.removeRoleChangeRequestListener(childUid)
        relationManager.setRoleChangeRequests(roleChangeRequests.value.filter { it.uid != childUid })
        relationManager.setAccountDeletionRequests(accountDeletionRequests.value.filter { it.uid != childUid })
    }

    private fun listenToDependents(parentUid: String) = profileManager.listenToDependents(dbOrThrow(), parentUid) { p, d -> listenToDependentMarks(p, d) }

    private fun listenToLinkedParents(ownUid: String) = profileManager.listenToLinkedParents(dbOrThrow(), ownUid, isGuestSession.value,
        onHasParents = { listenToOwnRemoteData(it) },
        onNoParents = { removeOwnRemoteDataListeners(); clearOwnRemoteDataFlows() }
    )

    private fun listenToChildMarks(childUid: String) {
        val target = SyncTarget.Child(childUid)
        listenToCollection(target, "quickMarks", { it.toQuickMark() }) { diaryManager.setChildrenQuickMarks(childUid, it) }
        listenToCollection(target, "symptomMarks", { it.toSymptomMark() }) { diaryManager.setChildrenSymptomMarks(childUid, it) }
        listenToCollection(target, "medicationEntries", { it.toMedicationEntry() }) { medicationManager.setChildrenMedicationEntries(childUid, it) }
        listenToCollection(target, "medicationRecords", { it.toMedicationRecord() }) { medicationManager.setChildrenMedicationRecords(childUid, it) }
        listenToCollection(target, "medicationTakenLogs", { it.toMedicationTakenLog() }) { medicationManager.setChildrenMedicationTakenLogs(childUid, it) }
        listenToCollection(target, "diaryEntries", { it.toDiaryEntryWithDetails() }) { diaryManager.setChildrenDiaryDetails(childUid, it) }
    }

    private fun listenToDependentMarks(parentUid: String, dependentId: String) {
        val target = SyncTarget.Dependent(dependentId)
        listenToCollection(target, "symptomMarks", { it.toSymptomMark() }) { diaryManager.setDependentSymptomMarks(dependentId, it) }
        listenToCollection(target, "medicationEntries", { it.toMedicationEntry() }) { medicationManager.setDependentMedicationEntries(dependentId, it) }
        listenToCollection(target, "medicationRecords", { it.toMedicationRecord() }) { medicationManager.setDependentMedicationRecords(dependentId, it) }
        listenToCollection(target, "medicationTakenLogs", { it.toMedicationTakenLog() }) { medicationManager.setDependentMedicationTakenLogs(dependentId, it) }
        listenToCollection(target, "quickMarks", { it.toQuickMark() }) { diaryManager.setDependentQuickMarks(dependentId, it) }
        listenToCollection(target, "diaryEntries", { it.toDiaryEntryWithDetails() }) { diaryManager.setDependentDiaryDetails(dependentId, it) }
    }

    private fun listenToOwnRemoteData(ownUid: String) {
        val target = SyncTarget.Self
        listenToCollection(target, "symptomMarks", { it.toSymptomMark() }) { diaryManager.setOwnSymptomMarks(it) }
        listenToCollection(target, "medicationEntries", { it.toMedicationEntry() }) { medicationManager.setOwnMedicationEntries(it) }
        listenToCollection(target, "medicationRecords", { it.toMedicationRecord() }) { medicationManager.setOwnMedicationRecords(it) }
        listenToCollection(target, "medicationTakenLogs", { it.toMedicationTakenLog() }) { medicationManager.setOwnMedicationTakenLogs(it) }
        listenToCollection(target, "quickMarks", { it.toQuickMark() }) { diaryManager.setOwnQuickMarks(it) }
        listenToCollection(target, "diaryEntries", { it.toDiaryEntryWithDetails() }) { diaryManager.setOwnDiaryDetails(it) }
    }

    private fun <T> listenToCollection(target: SyncTarget, collection: String, mapper: (DocumentSnapshot) -> T?, onUpdate: (List<T>) -> Unit) {
        listenerManager.listenToCollection(
            db = dbOrThrow(),
            currentUid = currentUid.value,
            target = target,
            collection = collection,
            mapper = mapper,
            onError = { err -> if (target is SyncTarget.Child) diaryManager.recordChildEvidenceError(target.uid, collection, err) },
            onUpdate = onUpdate,
            onClearError = { if (target is SyncTarget.Child) diaryManager.clearChildEvidenceError(target.uid, collection) }
        )
    }

    private fun listenToRoleChangeRequest(childUid: String) {
        listenerManager.listenToRoleChangeRequest(dbOrThrow(), childUid) { doc, err ->
            if (err != null) {
                Log.w(TAG, "roleChangeRequests/$childUid: $err")
                listenerManager.removeRoleChangeRequestListener(childUid)
                return@listenToRoleChangeRequest
            }
            if (doc == null) return@listenToRoleChangeRequest
            val req = if (doc.exists()) RoleChangeRequest(doc.id, doc.getString("nickname") ?: "Laps", doc.getString("avatar") ?: "🦊", doc.getSafeTimestamp("timestamp")) else null
            relationManager.setRoleChangeRequests(upsertRoleChangeRequest(roleChangeRequests.value, childUid, req))
        }
    }

    private fun listenToAccountDeletionRequest(childUid: String) {
        listenerManager.listenToAccountDeletionRequest(dbOrThrow(), childUid) { doc, err ->
            if (err != null || doc == null) return@listenToAccountDeletionRequest
            val current = accountDeletionRequests.value.toMutableList()
            val idx = current.indexOfFirst { it.uid == childUid }
            if (doc.exists()) {
                val req = AccountDeletionRequest(doc.id, doc.getString("nickname") ?: "Laps", doc.getString("avatar") ?: "🦊", doc.getSafeTimestamp("timestamp"))
                if (idx >= 0) current[idx] = req else { current.add(req); showSystemNotification("delete_request", req.nickname) }
            } else if (idx >= 0) current.removeAt(idx)
            relationManager.setAccountDeletionRequests(current)
        }
    }

    private fun listenToMessages(uid: String) {
        val reg = dbOrThrow().collection("users").document(uid).collection("messages").addSnapshotListener { snap, err ->
            if (err != null || snap == null) return@addSnapshotListener
            val messages = snap.documents.map { SystemMessage(it.id, it.getString("type") ?: "unknown", it.data?.filterKeys { k -> k != "type" } ?: emptyMap()) }
            val oldIds = systemMessages.value.map { it.id }.toSet()
            newMessageNotifications(messages, oldIds).forEach { (msg, name) -> showSystemNotification(msg.type, name); deleteMessage(msg.id) }
            relationManager.setSystemMessages(messages)
        }
        listenerManager.setMessagesListener(reg)
    }

    private fun showSystemNotification(type: String, name: String = "") {
        if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val lang = profileStore.getLanguage()
        val (titleKey, bodyKey) = when(type) {
            "role_request" -> "notif.role_request_title" to "notif.role_request_body"
            "delete_request" -> "notif.delete_request_title" to "notif.delete_request_body"
            "delete_approved" -> "notif.delete_approved_title" to "notif.delete_approved_body"
            "child_deletion_approved" -> "notif.child_deletion_title" to "notif.child_deletion_body"
            "removal" -> "notif.removal_title" to "notif.removal_body"
            else -> return
        }
        val title = AppStrings.get(titleKey, lang)
        val body = AppStrings.get(bodyKey, lang).replace("{name}", name)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "system_changes"
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) manager.createNotificationChannel(NotificationChannel(channelId, "System Changes", NotificationManager.IMPORTANCE_DEFAULT))
        val builder = NotificationCompat.Builder(context, channelId).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(body).setPriority(NotificationCompat.PRIORITY_DEFAULT).setAutoCancel(true)
        val id = when(type) { "role_request" -> 1001; "delete_request" -> 1002; "delete_approved" -> 1003; "child_deletion_approved" -> 1004; "removal" -> 1005; else -> type.hashCode() }
        manager.notify(id, builder.build())
    }

    private suspend fun resolveDependentTarget(uid: String, currentUid: String): Boolean {
        if (uid == currentUid) return false
        if (!profileManager.dependentsLoaded.value) withTimeoutOrNull(3000L) { profileManager.dependentsLoaded.first { it } }
        check(profileManager.dependentsLoaded.value) { "Medication target namespace not loaded" }
        return profileManager.dependents.value.any { it.id == uid }
    }

    private fun resetListeners() {
        profileManager.dispose()
        listenerManager.resetAll()
    }

    fun dispose() {
        resetListeners()
        authManager.setAvailable(false)
    }

    fun clearLastError() = authManager.setLastError(null)

    fun dismissWriteRejected() { _writeRejected.value = false }
    private fun dbOrThrow() = authManager.db ?: error("Firestore unavailable")

    companion object { private const val TAG = "SyncService" }
}

internal fun upsertRoleChangeRequest(current: List<RoleChangeRequest>, childUid: String, request: RoleChangeRequest?): List<RoleChangeRequest> {
    val others = current.filter { it.uid != childUid }
    if (request == null) return others
    val idx = current.indexOfFirst { it.uid == childUid }
    return if (idx < 0) current + request else current.toMutableList().also { it[idx] = request }
}

internal fun newMessageNotifications(messages: List<SystemMessage>, seenIds: Set<String>): List<Pair<SystemMessage, String>> =
    messages.filter { it.id !in seenIds }.map { msg ->
        msg to when (msg.type) {
            "delete_request", "child_deletion_approved", "role_request" -> msg.payload["childNickname"] as? String ?: ""
            else -> ""
        }
    }
