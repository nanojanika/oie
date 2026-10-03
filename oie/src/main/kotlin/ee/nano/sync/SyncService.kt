package ee.nano.sync

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
import ee.nano.data.local.UserProfileStore
import ee.nano.data.remote.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.sync.*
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
import ee.nano.util.AppLog

class SyncService(
    private val context: Context,
    private val scope: CoroutineScope,
    private val profileStore: UserProfileStore,
    private val medications: IMedicationRepository,
    private val localDataWipe: ILocalDataWipe,
    private val reminders: IMedicationReminderScheduler,
    private val firebase: IFirebaseProvider
) : SyncAuthState, OwnRemoteData, LinkedChildrenData, DependentsData, LinkedParentsData, ListenerSettlement,
    RelationsState, RelationCommands, DiaryRemoteWrites, MedicationRemoteWrites, AccountCommands {
    private val authManager = AuthSyncManager(scope)
    private val profileManager = ProfileSyncManager(scope, profileStore)
    private val _writeRejected = MutableStateFlow(false)
    private val diaryManager = DiarySyncManager(scope) { _writeRejected.value = true }
    private val medicationManager = MedicationSyncManager(scope) { _writeRejected.value = true }
    private val relationManager = RelationSyncManager(scope, profileStore)

    override val isAvailable: StateFlow<Boolean> = authManager.isAvailable
    override val currentUid: StateFlow<String?> = authManager.currentUid
    override val linkedChildren: StateFlow<List<LinkedChild>> = profileManager.linkedChildren
    override val linkedChildrenLoaded: StateFlow<Boolean> = profileManager.linkedChildrenLoaded
    override val childrenQuickMarks: StateFlow<Map<String, List<QuickMark>>> = diaryManager.childrenQuickMarks
    override val childrenDiaryEntries: StateFlow<Map<String, List<DiaryEntry>>> = diaryManager.childrenDiaryEntries
    override val childrenDiaryDetails: StateFlow<Map<String, List<DiaryEntryWithDetails>>> = diaryManager.childrenDiaryDetails
    override val childrenSymptomMarks: StateFlow<Map<String, List<SymptomMark>>> = diaryManager.childrenSymptomMarks
    override val childrenMedicationEntries: StateFlow<Map<String, List<MedicationEntry>>> = medicationManager.childrenMedicationEntries
    override val childrenMedicationRecords: StateFlow<Map<String, List<MedicationRecord>>> = medicationManager.childrenMedicationRecords
    override val childrenMedicationTakenLogs: StateFlow<Map<String, List<MedicationTakenLog>>> = medicationManager.childrenMedicationTakenLogs
    override val childrenEvidenceErrors: StateFlow<Map<String, Map<String, String>>> = diaryManager.childrenEvidenceErrors
    override val hasLinkedParents: StateFlow<Boolean> = profileManager.hasLinkedParents
    override val linkedParentsLoaded: StateFlow<Boolean> get() = profileManager.linkedParentsLoaded
    override val linkedParentsList: StateFlow<List<LinkedParent>> = profileManager.linkedParentsList
    override val remoteOwnSymptomMarks: StateFlow<List<SymptomMark>> = diaryManager.remoteOwnSymptomMarks
    override val remoteOwnMedicationEntries: StateFlow<List<MedicationEntry>> = medicationManager.remoteOwnMedicationEntries
    override val remoteOwnMedicationRecords: StateFlow<List<MedicationRecord>> = medicationManager.remoteOwnMedicationRecords
    override val remoteOwnMedicationTakenLogs: StateFlow<List<MedicationTakenLog>> = medicationManager.remoteOwnMedicationTakenLogs
    override val remoteOwnQuickMarks: StateFlow<List<QuickMark>> = diaryManager.remoteOwnQuickMarks
    override val remoteOwnDiaryEntries: StateFlow<List<DiaryEntry>> = diaryManager.remoteOwnDiaryEntries
    override val remoteOwnDiaryDetails: StateFlow<List<DiaryEntryWithDetails>> = diaryManager.remoteOwnDiaryDetails
    override val dependents: StateFlow<List<DependentPerson>> = profileManager.dependents
    override val linkedParentsSettled: StateFlow<Boolean> get() = profileManager.linkedParentsSettled
    override val dependentsSettled: StateFlow<Boolean> get() = profileManager.dependentsSettled
    override val settledListenerKeys: StateFlow<Set<String>> get() = listenerManager.settledKeys
    override val dependentSymptomMarks: StateFlow<Map<String, List<SymptomMark>>> = diaryManager.dependentSymptomMarks
    override val dependentQuickMarks: StateFlow<Map<String, List<QuickMark>>> = diaryManager.dependentQuickMarks
    override val dependentDiaryDetails: StateFlow<Map<String, List<DiaryEntryWithDetails>>> = diaryManager.dependentDiaryDetails
    override val dependentMedicationEntries: StateFlow<Map<String, List<MedicationEntry>>> = medicationManager.dependentMedicationEntries
    override val dependentMedicationRecords: StateFlow<Map<String, List<MedicationRecord>>> = medicationManager.dependentMedicationRecords
    override val dependentMedicationTakenLogs: StateFlow<Map<String, List<MedicationTakenLog>>> = medicationManager.dependentMedicationTakenLogs
    override val roleChangeRequests: StateFlow<List<RoleChangeRequest>> = relationManager.roleChangeRequests
    override val accountDeletionRequests: StateFlow<List<AccountDeletionRequest>> = relationManager.accountDeletionRequests
    override val systemMessages: StateFlow<List<SystemMessage>> = relationManager.systemMessages
    override val roleChangePending: StateFlow<Boolean> = relationManager.roleChangePending
    override val lastError: StateFlow<String?> = authManager.lastError
    override val writeRejected: StateFlow<Boolean> = _writeRejected

    private val listenerManager = FirestoreListenerManager()

    private val resumedDependentDeletions = mutableSetOf<String>()
    private val dependentCleanupsRunning = mutableSetOf<String>()

    private val reminderSyncManager = ReminderSyncManager(context, this, this, this, this, ::getOwnerNickname, medications, scope)

    init {
        tryInit()
        reminderSyncManager.start()
    }

    private fun tryInit() {
        try {
            profileStore.restoreLegacyGuestBackup()
            if (!firebase.isAvailable) {
                authManager.setAvailable(false)
                return
            }

            authManager.initialize(firebase.auth, firebase.firestore)
            val hadLegacyGuestSession = profileStore.neutralizeLegacyGuestSession()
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
            AppLog.w(TAG, "Firebase init failed", e)
            authManager.setAvailable(false)
        }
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
        synchronized(resumedDependentDeletions) { resumedDependentDeletions.clear() }
        authManager.setCurrentUid(uid)
        profileStore.setFirebaseUid(uid)
        listenToLinkedChildren(uid)
        listenToDependents(uid)
        listenToLinkedParents(uid)
        listenToMessages(uid)
        listenToOwnRoleChangeRequest(uid)
        profileManager.listenToOwnProfile(dbOrThrow(), uid) { }
        profileManager.uploadProfile(dbOrThrow(), uid)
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

    internal class DependentBeingDeletedException : IllegalStateException("The dependent is being deleted")

    private fun skipDeletingDependent(uid: String): Boolean {
        if (uid !in profileManager.deletingDependentIds.value) return false
        AppLog.i(TAG) { "Write skipped: the dependent is being deleted" }
        return true
    }

    override fun uploadQuickMark(uid: String, mark: QuickMark, isCorrection: Boolean) {
        if (skipDeletingDependent(uid)) return
        val current = currentUid.value ?: return
        val isDep = dependents.value.any { it.id == uid }
        diaryManager.uploadQuickMark(dbOrThrow(), current, uid, mark, isDep, isCorrection)
    }
    override fun deleteQuickMarkRemote(uid: String, markId: Long) {
        if (skipDeletingDependent(uid)) return
        val current = currentUid.value ?: return
        val isDep = dependents.value.any { it.id == uid }
        diaryManager.deleteQuickMarkRemote(dbOrThrow(), current, uid, markId, isDep)
    }
    override fun uploadSymptomMark(uid: String, mark: SymptomMark) = diaryManager.uploadSymptomMark(dbOrThrow(), uid, mark)
    override fun deleteSymptomMarkRemote(uid: String, markId: Long) = diaryManager.deleteSymptomMarkRemote(dbOrThrow(), uid, markId)
    override suspend fun fetchSymptomMarks(uid: String): List<SymptomMark> = diaryManager.fetchSymptomMarks(dbOrThrow(), uid)

    override suspend fun uploadDiaryEntryFullAwait(uid: String, entry: DiaryEntry, s: List<DiarySymptom>, a: List<AllergenEntry>, sr: List<SymptomRecord>) {
        if (skipDeletingDependent(uid)) throw DependentBeingDeletedException()
        val current = currentUid.value ?: error("No user")
        diaryManager.uploadDiaryEntryFullAwait(dbOrThrow(), current, uid, entry, s, a, sr, dependents.value.any { it.id == uid })
    }
    override suspend fun deleteDiaryEntryRemoteAwait(uid: String, entryId: Long) {
        if (skipDeletingDependent(uid)) throw DependentBeingDeletedException()
        val current = currentUid.value ?: error("No user")
        diaryManager.deleteDiaryEntryRemoteAwait(dbOrThrow(), current, uid, entryId, dependents.value.any { it.id == uid })
    }
    override suspend fun uploadSymptomMarkAwait(uid: String, mark: SymptomMark) = diaryManager.uploadSymptomMarkAwait(dbOrThrow(), uid, mark)
    override suspend fun deleteSymptomMarkRemoteAwait(uid: String, markId: Long) = diaryManager.deleteSymptomMarkRemoteAwait(dbOrThrow(), uid, markId)
    override fun uploadMedicationRecord(uid: String, record: MedicationRecord) {
        if (skipDeletingDependent(uid)) return
        val current = currentUid.value ?: return
        val isDep = dependents.value.any { it.id == uid }
        medicationManager.uploadMedicationRecord(dbOrThrow(), current, uid, record, isDep)
    }
    override fun deleteMedicationRecordRemote(uid: String, recordId: Long) {
        if (skipDeletingDependent(uid)) return
        val current = currentUid.value ?: return
        val isDep = dependents.value.any { it.id == uid }
        medicationManager.deleteMedicationRecordRemote(dbOrThrow(), current, uid, recordId, isDep)
    }
    override fun uploadMedicationEntry(uid: String, entry: MedicationEntry, record: MedicationRecord?) {
        if (skipDeletingDependent(uid)) return
        val current = currentUid.value ?: return
        val isDep = dependents.value.any { it.id == uid }
        medicationManager.uploadMedicationEntry(dbOrThrow(), current, uid, entry, record, isDep)
    }
    override fun deleteMedicationEntryRemote(uid: String, entryId: Long) {
        if (skipDeletingDependent(uid)) return
        val current = currentUid.value ?: return
        val isDep = dependents.value.any { it.id == uid }
        medicationManager.deleteMedicationEntryRemote(dbOrThrow(), current, uid, entryId, isDep)
    }
    override fun uploadMedicationTakenLog(uid: String, log: MedicationTakenLog) {
        if (skipDeletingDependent(uid)) return
        val current = currentUid.value ?: return
        scope.launch {
            try {
                medicationManager.uploadMedicationTakenLogAwait(dbOrThrow(), current, uid, log) { u, c -> resolveDependentTarget(u, c) }
            } catch (e: Exception) {
                AppLog.w(TAG, "Log upload failed", e)
                if (e.isPermissionDenied()) _writeRejected.value = true
            }
        }
    }
    override suspend fun uploadMedicationTakenLogAwait(uid: String, log: MedicationTakenLog) {
        if (skipDeletingDependent(uid)) throw DependentBeingDeletedException()
        val current = currentUid.value ?: error("No user")
        medicationManager.uploadMedicationTakenLogAwait(dbOrThrow(), current, uid, log) { u, c -> resolveDependentTarget(u, c) }
    }
    override fun deleteMedicationTakenLogRemote(uid: String, logId: Long) {
        if (skipDeletingDependent(uid)) return
        val current = currentUid.value ?: return
        val isDep = dependents.value.any { it.id == uid }
        medicationManager.deleteMedicationTakenLogRemote(dbOrThrow(), current, uid, logId, isDep)
    }
    override fun uploadDiaryEntry(uid: String, entry: DiaryEntry) =
        uploadDiaryEntryFull(uid, entry, emptyList(), emptyList(), emptyList())

    override fun uploadDiaryEntryFull(uid: String, entry: DiaryEntry, s: List<DiarySymptom>, a: List<AllergenEntry>, sr: List<SymptomRecord>) {
        if (skipDeletingDependent(uid)) return
        val current = currentUid.value ?: return
        val isDep = dependents.value.any { it.id == uid }
        diaryManager.uploadDiaryEntryFull(dbOrThrow(), current, uid, entry, s, a, sr, isDep)
    }

    override fun deleteDiaryEntryRemote(uid: String, entryId: Long) {
        if (skipDeletingDependent(uid)) return
        val current = currentUid.value ?: return
        val isDep = dependents.value.any { it.id == uid }
        diaryManager.deleteDiaryEntryRemote(dbOrThrow(), current, uid, entryId, isDep)
    }

    suspend fun loadProfileFromFirestore(uid: String): UserProfile? =
        profileManager.loadProfileFromFirestore(dbOrThrow(), uid)

    override suspend fun awaitCurrentUid(timeoutMillis: Long) = authManager.awaitCurrentUid(timeoutMillis)

    override suspend fun generatePairingCode(): String? = relationManager.generatePairingCode(dbOrThrow(), currentUid.value ?: "", { authManager.setLastError(it) })
    override fun listenToPairingCodeDeletion(code: String, onDeleted: () -> Unit) {
        val thisReg = arrayOfNulls<ListenerRegistration>(1)
        val reg = dbOrThrow().collection("pairingCodes").document(code)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    AppLog.w(TAG, "pairingCode listener failed", err)
                    listenerManager.clearPairingCodeListenerIf(thisReg[0])
                    return@addSnapshotListener
                }
                if (snap != null && !snap.exists()) { onDeleted(); listenerManager.clearPairingCodeListenerIf(thisReg[0]) }
            }
        thisReg[0] = reg
        listenerManager.setPairingCodeListener(reg)
    }
    override suspend fun previewChildByCode(code: String) = relationManager.previewChildByCode(dbOrThrow(), currentUid.value ?: "", code, linkedChildren.value, { authManager.setLastError(it) })
    override suspend fun linkChildByCode(code: String, allowExistingUpdate: Boolean): LinkedChild? {
        val db = dbOrThrow()
        val parentUid = currentUid.value ?: return null
        val preview = previewChildByCode(code) ?: return null
        if (preview.isAlreadyLinked && !allowExistingUpdate) { authManager.setLastError("sync.error.already_linked"); return null }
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "linkChild failed", e)
            authManager.setLastError("sync.error.link_failed")
            null
        }
    }
    override fun unlinkChild(childUid: String) {
        val db = dbOrThrow()
        val parentUid = currentUid.value ?: return
        val ownLink = db.collection("users").document(parentUid).collection("linkedChildren").document(childUid)
        scope.launch {
            try {
                val batch = db.batch()
                batch.delete(ownLink)
                batch.delete(db.collection("users").document(childUid).collection("linkedParents").document(parentUid))
                batch.set(db.collection("users").document(childUid).collection("messages").document(), mapOf("type" to "removal", "timestamp" to FieldValue.serverTimestamp()))
                try {
                    batch.commit().await()
                } catch (e: Exception) {
                    if (!e.isPermissionDenied()) throw e
                    AppLog.i(TAG) { "The child already removed the link; unlinking without the message" }
                    db.batch().apply {
                        delete(ownLink)
                        delete(db.collection("users").document(childUid).collection("linkedParents").document(parentUid))
                    }.commit().await()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "unlinkChild failed", e)
                authManager.setLastError("sync.error.unlink_failed")
            }
        }
        profileManager.removeLinkedChild(childUid)
        forgetChild(childUid)
    }

    private fun forgetChild(childUid: String) {
        val syncedEntries = childrenMedicationEntries.value[childUid].orEmpty()
        listenerManager.removeChildListeners(childUid)
        diaryManager.onChildRemoved(childUid)
        medicationManager.onChildRemoved(childUid)
        profileStore.clearPerson(childUid)
        scope.launch {
            try {
                cancelPersonReminders(childUid, syncedEntries)
                localDataWipe.deleteMedicationForTarget(childUid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Unlinked child local cleanup failed", e)
            }
        }
    }

    override fun requestRoleChange() = relationManager.requestRoleChange(dbOrThrow(), currentUid.value ?: "")
    override fun approveRoleChange(childUid: String) = relationManager.approveRoleChange(dbOrThrow(), currentUid.value ?: "", childUid)
    override fun denyRoleChange(childUid: String) {
        val parentUid = currentUid.value ?: return
        relationManager.denyRoleChange(dbOrThrow(), parentUid, childUid)
    }
    override fun requestAccountDeletion() = relationManager.requestAccountDeletion(dbOrThrow(), currentUid.value ?: "")
    override fun approveAccountDeletion(childUid: String) {
        val nickname = linkedChildren.value.find { it.uid == childUid }?.nickname
        relationManager.approveAccountDeletion(dbOrThrow(), currentUid.value ?: "", childUid, nickname)
    }
    override fun denyAccountDeletion(childUid: String) = relationManager.denyAccountDeletion(dbOrThrow(), currentUid.value ?: "", childUid)
    override fun deleteMessage(messageId: String) = relationManager.deleteMessage(dbOrThrow(), currentUid.value ?: "", messageId)

    override suspend fun deleteAccount(): Boolean {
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
            val parentLinks = userDoc.collection("linkedParents").serverDocs()
            parentLinks.forEach { parent ->
                RelationSyncManager.WITHDRAWN_ON_ACCOUNT_DELETION.forEach { type ->
                    data.add(db.collection("users").document(parent.id).collection("messages")
                        .document(RelationSyncManager.childMessageId(type, uid)))
                }
            }
            data.add(db.collection("roleChangeRequests").document(uid))
            data.add(db.collection("accountDeletionRequests").document(uid))

            val links = mutableListOf<DocumentReference>()
            userDoc.collection("linkedChildren").serverDocs().forEach {
                links.add(it.reference); links.add(db.collection("users").document(it.id).collection("linkedParents").document(uid))
            }
            parentLinks.forEach {
                links.add(it.reference); links.add(db.collection("users").document(it.id).collection("linkedChildren").document(uid))
            }
            profileStore.get().pairingCode?.let { code ->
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
            AppLog.w(TAG, "deleteAccount failed", e)
            authManager.setLastError("sync.error.account_delete_failed")
            return false
        }
        try {
            cancelAllReminders()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Cancelling reminders before the account wipe failed", e)
        }
        localDataWipe.clearAllUserData()
        profileStore.clearProfile()
        signOutAndRestore()
        return true
    }

    override fun createDependent(parentUid: String, nickname: String, avatar: String) = profileManager.createDependent(dbOrThrow(), parentUid, nickname, avatar, { authManager.setLastError(it) })
    override fun updateDependent(parentUid: String, depId: String, nickname: String, avatar: String) = profileManager.updateDependent(dbOrThrow(), parentUid, depId, nickname, avatar, { authManager.setLastError(it) })
    override suspend fun deleteDependent(parentUid: String, depId: String): Boolean =
        profileManager.deleteDependent(dbOrThrow(), parentUid, depId, { authManager.setLastError(it) }) {
            if (!cleanUpDependentLocally(it)) profileManager.rememberRemovedDependent(parentUid, it)
        }

    private suspend fun cleanUpDependentLocally(depId: String): Boolean {
        listenerManager.removeDependentListeners(depId)
        var cleaned = true
        try {
            cancelDependentReminders(depId)
            localDataWipe.deleteAllForTarget(depId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Dependent local cleanup failed", e)
            authManager.setLastError("sync.error.dependent_local_delete_failed")
            cleaned = false
        }
        diaryManager.onDependentRemoved(depId)
        medicationManager.onDependentRemoved(depId)
        profileStore.clearPerson(depId)
        return cleaned
    }

    private fun onDependentRemovedRemotely(parentUid: String, depId: String) {
        if (!synchronized(dependentCleanupsRunning) { dependentCleanupsRunning.add(depId) }) return
        scope.launch {
            try {
                if (cleanUpDependentLocally(depId)) profileManager.forgetKnownDependent(parentUid, depId)
            } finally {
                synchronized(dependentCleanupsRunning) { dependentCleanupsRunning.remove(depId) }
            }
        }
    }

    private fun resumeDependentDeletion(parentUid: String, depId: String) {
        if (profileManager.isDeletingHere(depId)) return
        if (!synchronized(resumedDependentDeletions) { resumedDependentDeletions.add(depId) }) return
        val db = dbOrThrow()
        scope.launch {
            profileManager.resumeDependentDeletion(db, parentUid, depId) {
                if (!cleanUpDependentLocally(it)) profileManager.rememberRemovedDependent(parentUid, it)
            }
        }
    }

    override fun rescheduleSyncedReminders() = reminderSyncManager.resyncAll()

    private suspend fun cancelDependentReminders(depId: String) =
        cancelPersonReminders(depId, dependentMedicationEntries.value[depId].orEmpty())

    private suspend fun cancelPersonReminders(targetUid: String, synced: List<MedicationEntry>) {
        val ids = (medications.getAllMedicationEntriesTarget(targetUid) + synced).flatMap { listOfNotNull(it.id, it.remoteId) }
        ids.toSet().forEach { reminders.cancelReminder(it, targetUid) }
    }

    private suspend fun cancelAllReminders() {
        medications.getActiveMedicationEntries().forEach { reminders.cancelReminder(it) }
        remoteOwnMedicationEntries.value.forEach { reminders.cancelReminder(it) }
        childrenMedicationEntries.value.forEach { (uid, entries) -> cancelPersonReminders(uid, entries) }
        dependentMedicationEntries.value.forEach { (id, entries) -> cancelPersonReminders(id, entries) }
    }
    override fun uploadDependentSymptomMark(pUid: String, dId: String, mark: SymptomMark) {
        if (skipDeletingDependent(dId)) return
        diaryManager.uploadDependentSymptomMark(dbOrThrow(), pUid, dId, mark)
    }
    override fun deleteDependentSymptomMark(pUid: String, dId: String, mId: Long) {
        if (skipDeletingDependent(dId)) return
        diaryManager.deleteDependentSymptomMark(dbOrThrow(), pUid, dId, mId)
    }
    override fun uploadCurrentProfile() { currentUid.value?.let { scope.launch { profileManager.uploadProfile(dbOrThrow(), it) } } }
    override fun getOwnerNickname(): String? = profileStore.get().nickname

    private fun listenToLinkedChildren(parentUid: String) = profileManager.listenToLinkedChildren(dbOrThrow(), parentUid,
        onChildAdded = { listenToChildMarks(it) },
        onChildRequestsListen = { listenToAccountDeletionRequest(it); listenToRoleChangeRequest(it) },
        onChildRequestsListenerRemove = { removeChildRequestListeners(it); forgetChild(it) },
        onSnapshot = { reattachOwnListeners(parentUid) }
    )

    private fun removeChildRequestListeners(childUid: String) {
        listenerManager.removeAccountDeletionListener(childUid)
        listenerManager.removeRoleChangeRequestListener(childUid)
        relationManager.setRoleChangeRequests(roleChangeRequests.value.filter { it.uid != childUid })
        relationManager.setAccountDeletionRequests(accountDeletionRequests.value.filter { it.uid != childUid })
    }

    private fun listenToDependents(parentUid: String) = profileManager.listenToDependents(dbOrThrow(), parentUid,
        onDependentRemoved = { depId -> onDependentRemovedRemotely(parentUid, depId) },
        onDependentDeleting = { depId ->
            listenerManager.removeDependentListeners(depId)
            resumeDependentDeletion(parentUid, depId)
        }
    ) { p, d -> listenToDependentMarks(p, d) }

    private fun listenToLinkedParents(ownUid: String) = profileManager.listenToLinkedParents(dbOrThrow(), ownUid,
        onHasParents = { reattachOwnListeners(ownUid); listenToOwnRemoteData(it) },
        onNoParents = {
            reattachOwnListeners(ownUid)
            removeOwnRemoteDataListeners(); clearOwnRemoteDataFlows()
            relationManager.withdrawOrphanedRoleChangeRequest(dbOrThrow(), ownUid)
        }
    )

    private fun reattachOwnListeners(ownUid: String) {
        if (!listenerManager.hasMessagesListener()) listenToMessages(ownUid)
        listenToOwnRoleChangeRequest(ownUid)
    }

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
                AppLog.w(TAG, "roleChangeRequests listener failed", err) { childUid }
                return@listenToRoleChangeRequest
            }
            if (doc == null) return@listenToRoleChangeRequest
            val req = if (doc.exists()) RoleChangeRequest(doc.id, doc.getString("nickname") ?: "Laps", doc.getString("avatar") ?: "🦊", doc.getSafeTimestamp("timestamp")) else null
            relationManager.setRoleChangeRequests(upsertRoleChangeRequest(roleChangeRequests.value, childUid, req))
        }
    }

    private fun listenToAccountDeletionRequest(childUid: String) {
        listenerManager.listenToAccountDeletionRequest(dbOrThrow(), childUid) { doc, err ->
            if (err != null) { AppLog.w(TAG, "accountDeletionRequests listener failed", err) { childUid }; return@listenToAccountDeletionRequest }
            if (doc == null) return@listenToAccountDeletionRequest
            val current = accountDeletionRequests.value.toMutableList()
            val idx = current.indexOfFirst { it.uid == childUid }
            if (doc.exists()) {
                val req = AccountDeletionRequest(doc.id, doc.getString("nickname") ?: "Laps", doc.getString("avatar") ?: "🦊", doc.getSafeTimestamp("timestamp"))
                if (idx >= 0) current[idx] = req else { current.add(req); showSystemNotification("delete_request", req.nickname, childUid) }
            } else if (idx >= 0) current.removeAt(idx)
            relationManager.setAccountDeletionRequests(current)
        }
    }

    private fun listenToOwnRoleChangeRequest(uid: String) {
        listenerManager.listenToOwnRoleChangeRequest(dbOrThrow(), uid) { doc, err ->
            if (err != null) {
                AppLog.w(TAG, "own roleChangeRequests listener failed", err) { uid }
                return@listenToOwnRoleChangeRequest
            }
            if (doc == null) return@listenToOwnRoleChangeRequest
            if (!doc.exists() && doc.metadata.isFromCache) return@listenToOwnRoleChangeRequest
            relationManager.onOwnRoleChangeRequest(doc.exists())
            if (doc.exists() && !profileManager.hasLinkedParents.value) relationManager.withdrawOrphanedRoleChangeRequest(dbOrThrow(), uid)
        }
    }

    private fun listenToMessages(uid: String) {
        val thisReg = arrayOfNulls<ListenerRegistration>(1)
        val reg = dbOrThrow().collection("users").document(uid).collection("messages").addSnapshotListener { snap, err ->
            if (err != null) {
                AppLog.w(TAG, "messages listener failed", err)
                listenerManager.clearMessagesListenerIf(thisReg[0])
                return@addSnapshotListener
            }
            if (snap == null) return@addSnapshotListener
            val messages = snap.documents.map { doc ->
                SystemMessage(
                    doc.id,
                    doc.getString("type") ?: "unknown",
                    doc.data?.filterKeys { k -> k != "type" } ?: emptyMap(),
                    (doc.get("timestamp") as? com.google.firebase.Timestamp)?.toDate()?.time
                )
            }
            val shown = profileStore.getShownMessageIds(uid)
            val handled = newMessageNotifications(messages, shown)
                .filter { (msg, name) -> showSystemNotification(msg.type, name, msg.notificationTag) }
                .map { it.first.shownKey }
            profileStore.setShownMessageIds(
                uid,
                nextShownMessageIds(shown, handled, messages.map { it.shownKey }, complete = !snap.metadata.isFromCache)
            )
            expiredNotificationMessageIds(messages, System.currentTimeMillis()).forEach { deleteMessage(it) }
            relationManager.setSystemMessages(messages)
        }
        thisReg[0] = reg
        listenerManager.setMessagesListener(reg)
    }

    private fun showSystemNotification(type: String, name: String = "", childUid: String? = null): Boolean {
        val kind = systemNotificationKind(type) ?: return true
        if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val lang = profileStore.getLanguage()
        val title = AppStrings.get(kind.titleKey, lang)
        val body = AppStrings.get(kind.bodyKey, lang).replace("{name}", name)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = ee.nano.notification.NotificationChannels.SYSTEM_CHANNEL_ID
        ee.nano.notification.NotificationChannels.ensureSystem(context, lang, renameExisting = false)
        val builder = NotificationCompat.Builder(context, channelId).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(body).setPriority(NotificationCompat.PRIORITY_DEFAULT).setAutoCancel(true)
        manager.notify(childUid, kind.id, builder.build())
        return true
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

    override fun clearLastError() = authManager.setLastError(null)

    override fun dismissWriteRejected() { _writeRejected.value = false }

    override fun reportWriteRejected() { _writeRejected.value = true }

    override suspend fun isInactiveLinkedChild(uid: String): Boolean? {
        if (!linkedChildrenLoaded.value && isAvailable.value) {
            withTimeoutOrNull(2000L) { linkedChildrenLoaded.first { it } }
        }
        if (!linkedChildrenLoaded.value) return null
        return linkedChildren.value.any { it.uid == uid && it.isInactive }
    }
    private fun dbOrThrow() = authManager.db ?: error("Firestore unavailable")

    companion object { private const val TAG = "SyncService" }
}

internal fun upsertRoleChangeRequest(current: List<RoleChangeRequest>, childUid: String, request: RoleChangeRequest?): List<RoleChangeRequest> {
    val others = current.filter { it.uid != childUid }
    if (request == null) return others
    val idx = current.indexOfFirst { it.uid == childUid }
    return if (idx < 0) current + request else current.toMutableList().also { it[idx] = request }
}

internal val DIALOG_MESSAGE_TYPES = setOf("removal", "delete_approved", "role_denied")

internal const val NOTIFICATION_MESSAGE_RETENTION_MILLIS = 14L * 24 * 60 * 60 * 1000

internal data class SystemNotificationKind(val id: Int, val titleKey: String, val bodyKey: String)

internal fun systemNotificationKind(type: String): SystemNotificationKind? = when (type) {
    "role_request" -> SystemNotificationKind(1001, "notif.role_request_title", "notif.role_request_body")
    "delete_request" -> SystemNotificationKind(1002, "notif.delete_request_title", "notif.delete_request_body")
    "delete_approved" -> SystemNotificationKind(1003, "notif.delete_approved_title", "notif.delete_approved_body")
    "child_deletion_approved" -> SystemNotificationKind(1004, "notif.child_deletion_title", "notif.child_deletion_body")
    "removal" -> SystemNotificationKind(1005, "notif.removal_title", "notif.removal_body")
    "role_denied" -> SystemNotificationKind(1006, "notif.role_denied_title", "notif.role_denied_body")
    else -> null
}

internal val SystemMessage.notificationTag: String? get() = payload["childUid"] as? String

internal val SystemMessage.shownKey: String get() = "$id@${timestamp ?: 0L}"

internal fun nextShownMessageIds(previous: Set<String>, shown: List<String>, presentKeys: List<String>, complete: Boolean): Set<String> {
    val all = previous + shown
    return if (complete) all.intersect(presentKeys.toSet()) else all
}

internal fun expiredNotificationMessageIds(messages: List<SystemMessage>, nowMillis: Long): List<String> =
    messages.filter { msg ->
        msg.type !in DIALOG_MESSAGE_TYPES && msg.timestamp != null && nowMillis - msg.timestamp > NOTIFICATION_MESSAGE_RETENTION_MILLIS
    }.map { it.id }

internal fun newMessageNotifications(messages: List<SystemMessage>, seenKeys: Set<String>): List<Pair<SystemMessage, String>> =
    messages.filter { it.shownKey !in seenKeys }.map { msg ->
        msg to when (msg.type) {
            "delete_request", "child_deletion_approved", "role_request" -> msg.payload["childNickname"] as? String ?: ""
            else -> ""
        }
    }
