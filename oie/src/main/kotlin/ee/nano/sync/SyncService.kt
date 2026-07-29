package ee.nano.sync

import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.data.local.UserProfileStore
import ee.nano.data.remote.DiaryEntryWithDetails
import ee.nano.data.remote.diaryEntryToFirestore
import ee.nano.data.remote.toSymptomMark
import ee.nano.data.remote.toMedicationEntry
import ee.nano.data.remote.toMedicationRecord
import ee.nano.data.remote.toMedicationTakenLog
import ee.nano.data.remote.toQuickMark
import ee.nano.data.remote.toDiaryEntryWithDetails
import ee.nano.util.AppStrings
import ee.nano.util.AppLanguage

import android.content.Context
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Locale

data class ChildLinkPreview(
    val code: String,
    val childUid: String,
    val nickname: String,
    val avatar: String,
    val isAlreadyLinked: Boolean
)

data class RoleChangeRequest(
    val uid: String,
    val nickname: String,
    val avatar: String,
    val timestamp: Long
)

class SyncService(
    private val context: Context,
    private val scope:   CoroutineScope,
    private val profileStore: UserProfileStore,
    private val dao: ee.nano.data.local.DiaryDao
) {

    private val _isAvailable = MutableStateFlow(false)
    val isAvailable: StateFlow<Boolean> = _isAvailable

    private val _currentUid = MutableStateFlow<String?>(null)
    val currentUid: StateFlow<String?> = _currentUid

    private val _linkedChildren = MutableStateFlow<List<LinkedChild>>(emptyList())
    val linkedChildren: StateFlow<List<LinkedChild>> = _linkedChildren

    private val _childrenQuickMarks = MutableStateFlow<Map<String, List<QuickMark>>>(emptyMap())
    val childrenQuickMarks: StateFlow<Map<String, List<QuickMark>>> = _childrenQuickMarks

    private val _childrenDiaryEntries = MutableStateFlow<Map<String, List<DiaryEntry>>>(emptyMap())
    val childrenDiaryEntries: StateFlow<Map<String, List<DiaryEntry>>> = _childrenDiaryEntries

    private val _childrenDiaryDetails = MutableStateFlow<Map<String, List<DiaryEntryWithDetails>>>(emptyMap())
    val childrenDiaryDetails: StateFlow<Map<String, List<DiaryEntryWithDetails>>> = _childrenDiaryDetails

    private val _childrenSymptomMarks = MutableStateFlow<Map<String, List<SymptomMark>>>(emptyMap())
    val childrenSymptomMarks: StateFlow<Map<String, List<SymptomMark>>> = _childrenSymptomMarks

    private val _childrenMedicationEntries = MutableStateFlow<Map<String, List<MedicationEntry>>>(emptyMap())
    val childrenMedicationEntries: StateFlow<Map<String, List<MedicationEntry>>> = _childrenMedicationEntries

    private val _childrenMedicationRecords = MutableStateFlow<Map<String, List<MedicationRecord>>>(emptyMap())
    val childrenMedicationRecords: StateFlow<Map<String, List<MedicationRecord>>> = _childrenMedicationRecords

    private val _childrenMedicationTakenLogs = MutableStateFlow<Map<String, List<MedicationTakenLog>>>(emptyMap())
    val childrenMedicationTakenLogs: StateFlow<Map<String, List<MedicationTakenLog>>> = _childrenMedicationTakenLogs

    private val _hasLinkedParents = MutableStateFlow(false)
    val hasLinkedParents: StateFlow<Boolean> = _hasLinkedParents

    private val _linkedParentsList = MutableStateFlow<List<LinkedParent>>(emptyList())
    val linkedParentsList: StateFlow<List<LinkedParent>> = _linkedParentsList

    private val _remoteOwnSymptomMarks = MutableStateFlow<List<SymptomMark>>(emptyList())
    val remoteOwnSymptomMarks: StateFlow<List<SymptomMark>> = _remoteOwnSymptomMarks

    private val _remoteOwnMedicationEntries = MutableStateFlow<List<MedicationEntry>>(emptyList())
    val remoteOwnMedicationEntries: StateFlow<List<MedicationEntry>> = _remoteOwnMedicationEntries

    private val _remoteOwnMedicationRecords = MutableStateFlow<List<MedicationRecord>>(emptyList())
    val remoteOwnMedicationRecords: StateFlow<List<MedicationRecord>> = _remoteOwnMedicationRecords

    private val _remoteOwnMedicationTakenLogs = MutableStateFlow<List<MedicationTakenLog>>(emptyList())
    val remoteOwnMedicationTakenLogs: StateFlow<List<MedicationTakenLog>> = _remoteOwnMedicationTakenLogs

    private val _remoteOwnQuickMarks = MutableStateFlow<List<QuickMark>>(emptyList())
    val remoteOwnQuickMarks: StateFlow<List<QuickMark>> = _remoteOwnQuickMarks

    private val _remoteOwnDiaryEntries = MutableStateFlow<List<DiaryEntry>>(emptyList())
    val remoteOwnDiaryEntries: StateFlow<List<DiaryEntry>> = _remoteOwnDiaryEntries

    private val _remoteOwnDiaryDetails = MutableStateFlow<List<DiaryEntryWithDetails>>(emptyList())
    val remoteOwnDiaryDetails: StateFlow<List<DiaryEntryWithDetails>> = _remoteOwnDiaryDetails

    private val _dependents = MutableStateFlow<List<DependentPerson>>(emptyList())
    val dependents: StateFlow<List<DependentPerson>> = _dependents

    private val _dependentSymptomMarks = MutableStateFlow<Map<String, List<SymptomMark>>>(emptyMap())
    val dependentSymptomMarks: StateFlow<Map<String, List<SymptomMark>>> = _dependentSymptomMarks

    private val _dependentMedicationEntries = MutableStateFlow<Map<String, List<MedicationEntry>>>(emptyMap())
    val dependentMedicationEntries: StateFlow<Map<String, List<MedicationEntry>>> = _dependentMedicationEntries

    private val _dependentMedicationRecords = MutableStateFlow<Map<String, List<MedicationRecord>>>(emptyMap())
    val dependentMedicationRecords: StateFlow<Map<String, List<MedicationRecord>>> = _dependentMedicationRecords

    private val _dependentMedicationTakenLogs = MutableStateFlow<Map<String, List<MedicationTakenLog>>>(emptyMap())
    val dependentMedicationTakenLogs: StateFlow<Map<String, List<MedicationTakenLog>>> = _dependentMedicationTakenLogs

    private val _roleChangeRequests = MutableStateFlow<List<RoleChangeRequest>>(emptyList())
    val roleChangeRequests: StateFlow<List<RoleChangeRequest>> = _roleChangeRequests

    private val _roleChangePending = MutableStateFlow(false)
    val roleChangePending: StateFlow<Boolean> = _roleChangePending

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError

    private val _remoteProfile = MutableStateFlow<UserProfile?>(null)
    val remoteProfile: StateFlow<UserProfile?> = _remoteProfile

    private val _isGuestSession = MutableStateFlow(false)
    val isGuestSession: StateFlow<Boolean> = _isGuestSession

    private var auth: FirebaseAuth? = null
    private var db:   FirebaseFirestore? = null
    private val childListeners = mutableMapOf<String, ListenerRegistration>()
    private val linkedChildProfileListeners = mutableMapOf<String, ListenerRegistration>()
    private var linkedChildrenListener: ListenerRegistration? = null
    private val dependentListeners = mutableMapOf<String, ListenerRegistration>()
    private var dependentsListener: ListenerRegistration? = null
    private var linkedParentsListener: ListenerRegistration? = null
    private var roleChangeRequestsListener: ListenerRegistration? = null
    private var ownProfileListener: ListenerRegistration? = null
    private var pairingCodeListener: ListenerRegistration? = null
    private val ownRemoteListeners = mutableMapOf<String, ListenerRegistration>()

    init {
        tryInit()
    }

    private fun tryInit() {
        try {
            val hadLegacyGuestSession = profileStore.neutralizeLegacyGuestSession()

            val app = context.applicationContext as? ee.nano.app.OieApp
            if (app != null && !app.firebaseAvailable) {
                Log.w(TAG, "Firebase not available according to OieApp")
                _isAvailable.value = false
                return
            }

            auth = FirebaseAuth.getInstance()
            db   = FirebaseFirestore.getInstance()
            _isAvailable.value = true
            val currentUser = auth?.currentUser
            if (currentUser != null) {
                scope.launch {
                    try {
                        if (hadLegacyGuestSession && currentUser.isAnonymous == false) {
                            auth?.signOut()
                            signInAnonymously()
                        } else {
                            onSignedIn(currentUser.uid)
                        }
                    } catch (e: Exception) { Log.w(TAG, "onSignedIn failed: ${e.message}") }
                }
            } else {
                scope.launch { signInAnonymously() }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Firebase init failed: ${e.message}")
            _isAvailable.value = false
        }
    }

    fun onGoogleSignInComplete(uid: String) {
        scope.launch { onSignedIn(uid) }
    }

    fun onGuestSignedIn(uid: String) {
        scope.launch {
            dispose()
            clearRemoteDataFlows()
            _currentUid.value = uid
            _isGuestSession.value = true
            profileStore.setFirebaseUid(uid)
            fetchRemoteProfile(uid)
            listenToLinkedChildren(uid)
            listenToDependents(uid)
            listenToLinkedParents(uid)
            listenToOwnRemoteData(uid)
        }
    }

    private fun fetchRemoteProfile(uid: String) {
        scope.launch {
            try {
                val dbInstance = db ?: return@launch
                val doc = dbInstance.collection("users").document(uid)
                    .collection("profile").document("data").get().await()
                if (doc.exists()) {
                    _remoteProfile.value = UserProfile(
                        nickname    = doc.getString("nickname") ?: "",
                        avatar      = doc.getString("avatar")   ?: "🦊",
                        role        = doc.getString("role")     ?: UserProfile.ROLE_CHILD,
                        firebaseUid = uid
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "fetchRemoteProfile failed: ${e.message}")
            }
        }
    }

    suspend fun loadProfileFromFirestore(uid: String): UserProfile? {
        val dbInstance = db ?: return null
        return try {
            val doc = dbInstance.collection("users").document(uid)
                .collection("profile").document("data")
                .get().await()
            if (!doc.exists()) return null
            UserProfile(
                nickname = doc.getString("nickname") ?: "",
                avatar   = doc.getString("avatar")   ?: "🦊",
                role     = doc.getString("role")     ?: UserProfile.ROLE_CHILD
            )
        } catch (e: Exception) {
            Log.w(TAG, "loadProfileFromFirestore failed: ${e.message}")
            null
        }
    }

    fun signOutAndRestore() {
        dispose()
        clearRemoteDataFlows()
        _currentUid.value = null
        _remoteProfile.value = null
        _isGuestSession.value = false
        if (profileStore.isGuestSession()) {
            profileStore.restoreFromBackup()
        }
        try { auth?.signOut() } catch (_: Exception) {}
        scope.launch { signInAnonymously() }
    }

    private suspend fun onSignedIn(uid: String) {
        dispose()
        clearRemoteDataFlows()
        _currentUid.value = uid
        _remoteProfile.value = null
        _isGuestSession.value = false
        profileStore.setFirebaseUid(uid)
        uploadProfile(uid)
        listenToLinkedChildren(uid)
        listenToDependents(uid)
        listenToLinkedParents(uid)
        listenToRoleChangeRequests(uid)
        listenToOwnProfile(uid)
    }

    private fun clearRemoteDataFlows() {
        _linkedChildren.value = emptyList()
        _childrenQuickMarks.value = emptyMap()
        _childrenDiaryEntries.value = emptyMap()
        _childrenDiaryDetails.value = emptyMap()
        _childrenSymptomMarks.value = emptyMap()
        _childrenMedicationEntries.value = emptyMap()
        _childrenMedicationRecords.value = emptyMap()
        _childrenMedicationTakenLogs.value = emptyMap()
        _hasLinkedParents.value = false
        _linkedParentsList.value = emptyList()
        _roleChangeRequests.value = emptyList()
        _roleChangePending.value = false
        clearOwnRemoteDataFlows()
        _dependents.value = emptyList()
        _dependentSymptomMarks.value = emptyMap()
        _dependentMedicationEntries.value = emptyMap()
        _dependentMedicationRecords.value = emptyMap()
        _dependentMedicationTakenLogs.value = emptyMap()
    }

    private fun clearOwnRemoteDataFlows() {
        _remoteOwnSymptomMarks.value = emptyList()
        _remoteOwnMedicationEntries.value = emptyList()
        _remoteOwnMedicationRecords.value = emptyList()
        _remoteOwnMedicationTakenLogs.value = emptyList()
        _remoteOwnQuickMarks.value = emptyList()
        _remoteOwnDiaryEntries.value = emptyList()
        _remoteOwnDiaryDetails.value = emptyList()
    }

    private fun removeOwnRemoteDataListeners() {
        ownRemoteListeners.values.forEach { it.remove() }
        ownRemoteListeners.clear()
    }

    private suspend fun signInAnonymously() {
        val authInstance = auth ?: return
        try {
            val result = authInstance.signInAnonymously().await()
            val uid    = result.user?.uid ?: return
            onSignedIn(uid)
        } catch (e: Exception) {
            Log.w(TAG, "Anonymous sign-in failed: ${e.message}")
            _lastError.value = "Firebase auth failed: ${e.message}"
        }
    }

    private suspend fun uploadProfile(uid: String) {
        val dbInstance = db ?: return
        val profile    = profileStore.get()
        try {
            dbInstance.collection("users").document(uid)
                .collection("profile").document("data")
                .set(mapOf(
                    "nickname" to profile.nickname,
                    "avatar"   to profile.avatar,
                    "role"     to profile.role
                ))
                .await()
            updateLinkedParentProfileCopies(uid, profile.nickname, profile.avatar)
        } catch (e: Exception) {
            Log.w(TAG, "Profile upload failed: ${e.message}")
        }
    }

    private suspend fun updateLinkedParentProfileCopies(uid: String, nickname: String, avatar: String) {
        val dbInstance = db ?: return
        try {
            val linkedChildrenSnapshot = dbInstance.collection("users").document(uid)
                .collection("linkedChildren")
                .get()
                .await()
            val profileFields = mapOf(
                "nickname" to nickname,
                "avatar"   to avatar
            )
            linkedChildrenSnapshot.documents.forEach { childDoc ->
                dbInstance.collection("users").document(childDoc.id)
                    .collection("linkedParents").document(uid)
                    .set(profileFields)
                    .await()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Linked profile copy update failed: ${e.message}")
        }
    }

    fun uploadCurrentProfile() {
        val uid = _currentUid.value ?: return
        scope.launch { uploadProfile(uid) }
    }

    fun uploadQuickMark(uid: String, mark: QuickMark) {
        val dbInstance = db ?: return
        scope.launch {
            try {
                val docId = mark.id.toString()
                dbInstance.collection("marks").document(uid)
                    .collection("quickMarks").document(docId)
                    .set(mapOf(
                        "date"      to mark.date,
                        "timeSlot"  to mark.timeSlot.name,
                        "hour"      to mark.hour,
                        "icon"      to mark.icon,
                        "createdAt" to mark.createdAt
                    ))
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "QuickMark upload failed: ${e.message}")
            }
        }
    }

    fun deleteQuickMarkRemote(uid: String, markId: Long) {
        val dbInstance = db ?: return
        scope.launch {
            try {
                dbInstance.collection("marks").document(uid)
                    .collection("quickMarks").document(markId.toString())
                    .delete()
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "QuickMark delete failed: ${e.message}")
            }
        }
    }

    fun uploadSymptomMark(uid: String, mark: SymptomMark) {
        val dbInstance = db ?: return
        scope.launch {
            try {
                dbInstance.collection("marks").document(uid)
                    .collection("symptomMarks").document(mark.id.toString())
                    .set(mapOf(
                        "date"      to mark.date,
                        "notes"     to mark.notes,
                        "createdAt" to mark.createdAt
                    ))
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "SymptomMark upload failed: ${e.message}")
            }
        }
    }

    fun deleteSymptomMarkRemote(uid: String, markId: Long) {
        val dbInstance = db ?: return
        scope.launch {
            try {
                dbInstance.collection("marks").document(uid)
                    .collection("symptomMarks").document(markId.toString())
                    .delete()
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "SymptomMark delete failed: ${e.message}")
            }
        }
    }

    fun uploadMedicationRecord(uid: String, record: MedicationRecord) {
        val dbInstance = db ?: return
        scope.launch {
            try {
                dbInstance.collection("marks").document(uid)
                    .collection("medicationRecords").document(record.id.toString())
                    .set(mapOf(
                        "name"      to record.name,
                        "dosage"    to record.dosage,
                        "category"  to record.category.name,
                        "icon"      to record.icon,
                        "isCustom"  to record.isCustom,
                        "targetUid" to record.targetUid,
                        "createdAt" to record.createdAt
                    ))
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "MedicationRecord upload failed: ${e.message}")
            }
        }
    }

    fun deleteMedicationRecordRemote(uid: String, recordId: Long) {
        val dbInstance = db ?: return
        scope.launch {
            try {
                dbInstance.collection("marks").document(uid)
                    .collection("medicationRecords").document(recordId.toString())
                    .delete()
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "MedicationRecord delete failed: ${e.message}")
            }
        }
    }

    fun uploadMedicationEntry(uid: String, entry: MedicationEntry, record: MedicationRecord? = null) {
        val dbInstance = db ?: return
        val currentUid = _currentUid.value ?: return
        val isDependent = dependents.value.any { it.id == uid }
        val targetPath = if (isDependent) {
            dbInstance.collection("marks").document(currentUid)
                .collection("dependents").document(uid)
        } else {
            dbInstance.collection("marks").document(uid)
        }

        scope.launch {
            try {
                targetPath.collection("medicationEntries").document(entry.id.toString())
                    .set(mapOf(
                        "medicationId"        to entry.medicationId,
                        "startDate"           to entry.startDate,
                        "endDate"             to entry.endDate,
                        "status"              to entry.status.name,
                        "notes"               to entry.notes,
                        "createdAt"           to entry.createdAt,
                        "reminderEnabled"     to entry.reminderEnabled,
                        "reminderIntervalDays" to entry.reminderIntervalDays,
                        "reminderTime"        to entry.reminderTime,
                        "targetUid"           to entry.targetUid,
                        "reminderType"        to entry.reminderType.name,
                        "reminderWeekdays"    to entry.reminderWeekdays
                    ))
                    .await()
                if (record != null) {
                    try {
                        val recordRef = targetPath.collection("medicationRecords").document(record.id.toString())
                        val existing = recordRef.get().await()
                        if (!existing.exists()) {
                            recordRef.set(mapOf(
                                "name"      to record.name,
                                "dosage"    to record.dosage,
                                "category"  to record.category.name,
                                "icon"      to record.icon,
                                "isCustom"  to record.isCustom,
                                "targetUid" to record.targetUid,
                                "createdAt" to record.createdAt
                            )).await()
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Auto-upload medication record failed: ${e.message}")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "MedicationEntry upload failed: ${e.message}")
            }
        }
    }

    fun deleteMedicationEntryRemote(uid: String, entryId: Long) {
        val dbInstance = db ?: return
        val currentUid = _currentUid.value ?: return
        val isDependent = dependents.value.any { it.id == uid }
        val targetPath = if (isDependent) {
            dbInstance.collection("marks").document(currentUid)
                .collection("dependents").document(uid)
        } else {
            dbInstance.collection("marks").document(uid)
        }
        scope.launch {
            try {
                targetPath.collection("medicationEntries").document(entryId.toString())
                    .delete()
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "MedicationEntry delete failed: ${e.message}")
            }
        }
    }

    fun uploadMedicationTakenLog(uid: String, log: MedicationTakenLog) {
        val dbInstance = db ?: return
        val currentUid = _currentUid.value ?: return
        val isDependent = dependents.value.any { it.id == uid }
        val targetPath = if (isDependent) {
            dbInstance.collection("marks").document(currentUid)
                .collection("dependents").document(uid)
        } else {
            dbInstance.collection("marks").document(uid)
        }
        scope.launch {
            try {
                targetPath.collection("medicationTakenLogs").document(log.id.toString())
                    .set(mapOf(
                        "medicationEntryId" to log.medicationEntryId,
                        "date"              to log.date,
                        "takenAt"           to log.takenAt,
                        "takenByUid"        to log.takenByUid
                    ))
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "MedicationTakenLog upload failed: ${e.message}")
            }
        }
    }

    fun deleteMedicationTakenLogRemote(uid: String, logId: Long) {
        val dbInstance = db ?: return
        val currentUid = _currentUid.value ?: return
        val isDependent = dependents.value.any { it.id == uid }
        val targetPath = if (isDependent) {
            dbInstance.collection("marks").document(currentUid)
                .collection("dependents").document(uid)
        } else {
            dbInstance.collection("marks").document(uid)
        }
        scope.launch {
            try {
                targetPath.collection("medicationTakenLogs").document(logId.toString())
                    .delete()
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "MedicationTakenLog delete failed: ${e.message}")
            }
        }
    }

    fun uploadDiaryEntry(uid: String, entry: DiaryEntry) {
        uploadDiaryEntryFull(uid, entry, emptyList(), emptyList())
    }

    fun uploadDiaryEntryFull(
        uid: String,
        entry: DiaryEntry,
        symptoms: List<DiarySymptom>,
        allergens: List<AllergenEntry>
    ) {
        val dbInstance = db ?: return
        scope.launch {
            try {
                dbInstance.collection("marks").document(uid)
                    .collection("diaryEntries").document(entry.id.toString())
                    .set(diaryEntryToFirestore(entry, symptoms, allergens))
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "DiaryEntry upload failed: ${e.message}")
            }
        }
    }

    fun deleteDiaryEntryRemote(uid: String, entryId: Long) {
        val dbInstance = db ?: return
        scope.launch {
            try {
                dbInstance.collection("marks").document(uid)
                    .collection("diaryEntries").document(entryId.toString())
                    .delete()
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "DiaryEntry delete failed: ${e.message}")
            }
        }
    }

    suspend fun generatePairingCode(): String? {
        val dbInstance = db ?: run {
            _lastError.value = "Firebase pole saadaval."
            return null
        }
        val uid = _currentUid.value ?: run {
            _lastError.value = "Ühenduse loomine. Proovi mõne hetke pärast uuesti."
            return null
        }
        val profile    = profileStore.get()
        return try {
            val code = (1..8)
                .map { "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".random() }
                .joinToString("")

            val prev = profileStore.get().pairingCode
            if (prev != null) {
                try {
                    dbInstance.collection("pairingCodes").document(prev).delete().await()
                } catch (_: Exception) {  }
            }

            dbInstance.collection("pairingCodes").document(code)
                .set(mapOf(
                    "uid"      to uid,
                    "nickname" to profile.nickname,
                    "avatar"   to profile.avatar
                ))
                .await()

            try {
                dbInstance.collection("users").document(uid)
                    .collection("profile").document("data")
                    .update("pairingCode", code)
                    .await()
            } catch (_: Exception) {
                dbInstance.collection("users").document(uid)
                    .collection("profile").document("data")
                    .set(mapOf(
                        "nickname"    to profile.nickname,
                        "avatar"      to profile.avatar,
                        "role"        to profile.role,
                        "pairingCode" to code
                    ))
                    .await()
            }

            profileStore.setPairingCode(code)
            code
        } catch (e: Exception) {
            _lastError.value = "Koodi genereerimine ebaõnnestus: ${e.message}"
            null
        }
    }

    fun listenToPairingCodeDeletion(code: String, onDeleted: () -> Unit) {
        pairingCodeListener?.remove()
        val dbInstance = db ?: return
        pairingCodeListener = dbInstance.collection("pairingCodes").document(code)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                if (snapshot != null && !snapshot.exists()) {
                    onDeleted()
                    pairingCodeListener?.remove()
                    pairingCodeListener = null
                }
            }
    }

    suspend fun previewChildByCode(code: String): ChildLinkPreview? {
        val dbInstance = db ?: run {
            _lastError.value = "Firebase pole saadaval."
            return null
        }
        val parentUid = _currentUid.value ?: run {
            _lastError.value = "Ühenduse loomine. Proovi mõne hetke pärast uuesti."
            return null
        }
        val upperCode = code.uppercase(Locale.ROOT)
        return try {
            val codeDoc = dbInstance.collection("pairingCodes").document(upperCode)
                .get()
                .await()

            if (!codeDoc.exists()) {
                _lastError.value = "Koodi ei leitud. Kontrolli ja proovi uuesti."
                return null
            }

            val childUid = codeDoc.getString("uid") ?: run {
                _lastError.value = "Vigane kood. Proovi uuesti."
                return null
            }

            if (childUid == parentUid) {
                _lastError.value = "Sa ei saa iseennast lisada."
                return null
            }

            val linkedDocExists = dbInstance.collection("users").document(parentUid)
                .collection("linkedChildren").document(childUid)
                .get()
                .await()
                .exists()
            val alreadyLinked = linkedDocExists || _linkedChildren.value.any { it.uid == childUid }

            _lastError.value = null
            ChildLinkPreview(
                code = upperCode,
                childUid = childUid,
                nickname = codeDoc.getString("nickname") ?: "Laps",
                avatar = codeDoc.getString("avatar") ?: "🦊",
                isAlreadyLinked = alreadyLinked
            )
        } catch (e: Exception) {
            _lastError.value = "Koodi kontrollimine ebaõnnestus: ${e.message}"
            null
        }
    }

    suspend fun linkChildByCode(code: String, allowExistingUpdate: Boolean = false): LinkedChild? {
        val dbInstance = db ?: return null
        val parentUid  = _currentUid.value ?: return null
        val preview = previewChildByCode(code) ?: return null
        if (preview.isAlreadyLinked && !allowExistingUpdate) {
            _lastError.value = "See laps on juba seotud. Kinnita seose uuendamine."
            return null
        }
        return try {
            dbInstance.collection("users").document(parentUid)
                .collection("linkedChildren").document(preview.childUid)
                .set(mapOf("nickname" to preview.nickname, "avatar" to preview.avatar))
                .await()
            val parentProfile = profileStore.get()
            dbInstance.collection("users").document(preview.childUid)
                .collection("linkedParents").document(parentUid)
                .set(mapOf(
                    "nickname" to parentProfile.nickname,
                    "avatar"   to parentProfile.avatar
                ))
                .await()

            try {
                dbInstance.collection("pairingCodes").document(preview.code).delete().await()
            } catch (_: Exception) {  }
            try {
                dbInstance.collection("users").document(preview.childUid)
                    .collection("profile").document("data")
                    .update("pairingCode", null)
                    .await()
            } catch (_: Exception) {  }

            val child = upsertLinkedChild(preview)
            listenToChildMarks(preview.childUid)
            profileStore.setPairingCode(null)
            _lastError.value = null
            child
        } catch (e: Exception) {
            _lastError.value = "Sidumine ebaõnnestus: ${e.message}"
            null
        }
    }

    private fun upsertLinkedChild(preview: ChildLinkPreview): LinkedChild {
        val current = _linkedChildren.value
        val existingIndex = current.indexOfFirst { it.uid == preview.childUid }
        val colorIndex = if (existingIndex >= 0) {
            current[existingIndex].colorIndex
        } else {
            current.size % CHILD_PALETTE.size
        }
        val child = LinkedChild(preview.childUid, preview.nickname, preview.avatar, colorIndex)
        _linkedChildren.value = if (existingIndex >= 0) {
            current.toMutableList().also { it[existingIndex] = child }
        } else {
            current + child
        }
        return child
    }

    fun unlinkChild(childUid: String) {
        val dbInstance = db ?: return
        val parentUid  = _currentUid.value ?: return
        scope.launch {
            try {
                dbInstance.collection("users").document(parentUid)
                    .collection("linkedChildren").document(childUid)
                    .delete()
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "Unlink child failed: ${e.message}")
            }
        }
        childListeners[childUid]?.remove()
        childListeners.remove(childUid)
        childListeners["$childUid:sm"]?.remove()
        childListeners.remove("$childUid:sm")
        childListeners["$childUid:me"]?.remove()
        childListeners.remove("$childUid:me")
        childListeners["$childUid:mr"]?.remove()
        childListeners.remove("$childUid:mr")
        childListeners["$childUid:tl"]?.remove()
        childListeners.remove("$childUid:tl")
        childListeners["$childUid:de"]?.remove()
        childListeners.remove("$childUid:de")
        linkedChildProfileListeners[childUid]?.remove()
        linkedChildProfileListeners.remove(childUid)
        _linkedChildren.value              = _linkedChildren.value.filter { it.uid != childUid }
        _childrenQuickMarks.value          = _childrenQuickMarks.value - childUid
        _childrenDiaryEntries.value        = _childrenDiaryEntries.value - childUid
        _childrenDiaryDetails.value        = _childrenDiaryDetails.value - childUid
        _childrenSymptomMarks.value        = _childrenSymptomMarks.value - childUid
        _childrenMedicationEntries.value   = _childrenMedicationEntries.value - childUid
        _childrenMedicationRecords.value   = _childrenMedicationRecords.value - childUid
        _childrenMedicationTakenLogs.value = _childrenMedicationTakenLogs.value - childUid
    }

    fun unlinkParent(parentUid: String) {
        val dbInstance = db ?: return
        val ownUid = _currentUid.value ?: return
        scope.launch {
            try {
                dbInstance.collection("users").document(ownUid)
                    .collection("linkedParents").document(parentUid)
                    .delete()
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "Unlink parent failed: ${e.message}")
                _lastError.value = "Vanema eemaldamine ebaõnnestus: ${e.message}"
            }
        }
        _linkedParentsList.value = _linkedParentsList.value.filter { it.uid != parentUid }
        val hasParents = _linkedParentsList.value.isNotEmpty()
        _hasLinkedParents.value = hasParents
        if (!hasParents && !_isGuestSession.value) {
            removeOwnRemoteDataListeners()
            clearOwnRemoteDataFlows()
        }
    }

    private fun listenToLinkedChildren(parentUid: String) {
        linkedChildrenListener?.remove()
        val dbInstance = db ?: return
        linkedChildrenListener = dbInstance.collection("users").document(parentUid)
            .collection("linkedChildren")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "linkedChildren: $err"); return@addSnapshotListener }
                if (snap == null) return@addSnapshotListener
                val children = snap.documents.mapIndexed { idx, doc ->
                    LinkedChild(
                        uid        = doc.id,
                        nickname   = doc.getString("nickname") ?: "Laps",
                        avatar     = doc.getString("avatar")   ?: "🦊",
                        colorIndex = idx % CHILD_PALETTE.size
                    )
                }
                val childIds = children.map { it.uid }.toSet()
                linkedChildProfileListeners.keys
                    .filter { it !in childIds }
                    .forEach { removedUid ->
                        linkedChildProfileListeners.remove(removedUid)?.remove()
                    }
                _linkedChildren.value = children
                children.forEach {
                    listenToChildMarks(it.uid)
                    listenToLinkedChildProfile(it.uid)
                }
            }
    }

    private fun listenToLinkedChildProfile(childUid: String) {
        val dbInstance = db ?: return
        if (linkedChildProfileListeners.containsKey(childUid)) return

        linkedChildProfileListeners[childUid] = dbInstance.collection("users").document(childUid)
            .collection("profile").document("data")
            .addSnapshotListener { doc, err ->
                if (err != null) { Log.w(TAG, "linkedChildProfile $childUid: $err"); return@addSnapshotListener }
                if (doc == null || !doc.exists()) return@addSnapshotListener
                val nickname = doc.getString("nickname") ?: return@addSnapshotListener
                val avatar   = doc.getString("avatar")   ?: "🦊"
                _linkedChildren.value = _linkedChildren.value.map { child ->
                    if (child.uid == childUid) child.copy(nickname = nickname, avatar = avatar) else child
                }
            }
    }

    private fun listenToChildMarks(childUid: String) {
        val dbInstance = db ?: return
        if (childListeners.containsKey(childUid)) return

        val qmListener = dbInstance.collection("marks").document(childUid)
            .collection("quickMarks")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "childMarks $childUid: $err"); return@addSnapshotListener }
                val marks = snap?.documents?.mapNotNull { it.toQuickMark() } ?: emptyList()
                _childrenQuickMarks.value = _childrenQuickMarks.value + (childUid to marks)
            }

        val smListener = dbInstance.collection("marks").document(childUid)
            .collection("symptomMarks")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "childSymptomMarks $childUid: $err"); return@addSnapshotListener }
                val marks = snap?.documents?.mapNotNull { it.toSymptomMark() } ?: emptyList()
                _childrenSymptomMarks.value = _childrenSymptomMarks.value + (childUid to marks)
            }

        val meListener = dbInstance.collection("marks").document(childUid)
            .collection("medicationEntries")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "childMedicationEntries $childUid: $err"); return@addSnapshotListener }
                val entries = snap?.documents?.mapNotNull { it.toMedicationEntry() } ?: emptyList()
                _childrenMedicationEntries.value = _childrenMedicationEntries.value + (childUid to entries)
            }

        val mrListener = dbInstance.collection("marks").document(childUid)
            .collection("medicationRecords")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "childMedicationRecords $childUid: $err"); return@addSnapshotListener }
                val records = snap?.documents?.mapNotNull { it.toMedicationRecord() } ?: emptyList()
                _childrenMedicationRecords.value = _childrenMedicationRecords.value + (childUid to records)
            }

        val tlListener = dbInstance.collection("marks").document(childUid)
            .collection("medicationTakenLogs")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "childMedicationTakenLogs $childUid: $err"); return@addSnapshotListener }
                val logs = snap?.documents?.mapNotNull { it.toMedicationTakenLog() } ?: emptyList()
                _childrenMedicationTakenLogs.value = _childrenMedicationTakenLogs.value + (childUid to logs)
            }

        val deListener = dbInstance.collection("marks").document(childUid)
            .collection("diaryEntries")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "childDiaryEntries $childUid: $err"); return@addSnapshotListener }
                val details = snap?.documents?.mapNotNull { it.toDiaryEntryWithDetails() } ?: emptyList()
                _childrenDiaryDetails.value = _childrenDiaryDetails.value + (childUid to details)
                _childrenDiaryEntries.value = _childrenDiaryEntries.value + (childUid to details.map { it.entry })
            }

        childListeners[childUid] = qmListener
        childListeners["$childUid:sm"] = smListener
        childListeners["$childUid:me"] = meListener
        childListeners["$childUid:mr"] = mrListener
        childListeners["$childUid:tl"] = tlListener
        childListeners["$childUid:de"] = deListener
    }

    private fun listenToLinkedParents(ownUid: String) {
        linkedParentsListener?.remove()
        val dbInstance = db ?: return
        linkedParentsListener = dbInstance.collection("users").document(ownUid)
            .collection("linkedParents")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "linkedParents: $err"); return@addSnapshotListener }
                if (snap == null) return@addSnapshotListener
                val hasParents = snap.documents.isNotEmpty()
                _hasLinkedParents.value = hasParents
                _linkedParentsList.value = snap.documents.map { doc ->
                    LinkedParent(
                        uid      = doc.id,
                        nickname = doc.getString("nickname") ?: "Vanem",
                        avatar   = doc.getString("avatar")   ?: "👤"
                    )
                }
                if (hasParents) {
                    listenToOwnRemoteData(ownUid)
                } else if (!_isGuestSession.value) {
                    removeOwnRemoteDataListeners()
                    clearOwnRemoteDataFlows()
                }
            }
    }

    private fun listenToOwnRemoteData(ownUid: String) {
        val dbInstance = db ?: return
        if (ownRemoteListeners.containsKey("$ownUid:sm")) return

        val smListener = dbInstance.collection("marks").document(ownUid)
            .collection("symptomMarks")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "ownRemoteSymptomMarks: $err"); return@addSnapshotListener }
                _remoteOwnSymptomMarks.value = snap?.documents?.mapNotNull { it.toSymptomMark() } ?: emptyList()
            }

        val meListener = dbInstance.collection("marks").document(ownUid)
            .collection("medicationEntries")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "ownRemoteMedicationEntries: $err"); return@addSnapshotListener }
                _remoteOwnMedicationEntries.value = snap?.documents?.mapNotNull { it.toMedicationEntry() } ?: emptyList()
            }

        val mrListener = dbInstance.collection("marks").document(ownUid)
            .collection("medicationRecords")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "ownRemoteMedicationRecords: $err"); return@addSnapshotListener }
                _remoteOwnMedicationRecords.value = snap?.documents?.mapNotNull { it.toMedicationRecord() } ?: emptyList()
            }

        val tlListener = dbInstance.collection("marks").document(ownUid)
            .collection("medicationTakenLogs")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "ownRemoteMedicationTakenLogs: $err"); return@addSnapshotListener }
                _remoteOwnMedicationTakenLogs.value = snap?.documents?.mapNotNull { it.toMedicationTakenLog() } ?: emptyList()
            }

        val qmListener = dbInstance.collection("marks").document(ownUid)
            .collection("quickMarks")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "ownRemoteQuickMarks: $err"); return@addSnapshotListener }
                _remoteOwnQuickMarks.value = snap?.documents?.mapNotNull { it.toQuickMark() } ?: emptyList()
            }

        val deListener = dbInstance.collection("marks").document(ownUid)
            .collection("diaryEntries")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "ownRemoteDiaryEntries: $err"); return@addSnapshotListener }
                val details = snap?.documents?.mapNotNull { it.toDiaryEntryWithDetails() } ?: emptyList()
                _remoteOwnDiaryDetails.value = details
                _remoteOwnDiaryEntries.value = details.map { it.entry }
            }

        ownRemoteListeners["$ownUid:sm"] = smListener
        ownRemoteListeners["$ownUid:me"] = meListener
        ownRemoteListeners["$ownUid:mr"] = mrListener
        ownRemoteListeners["$ownUid:tl"] = tlListener
        ownRemoteListeners["$ownUid:qm"] = qmListener
        ownRemoteListeners["$ownUid:de"] = deListener
    }

    fun requestRoleChange() {
        val uid = _currentUid.value ?: return
        val dbInstance = db ?: return
        val profile = profileStore.get()
        scope.launch {
            try {
                dbInstance.collection("roleChangeRequests").document(uid)
                    .set(mapOf(
                        "nickname" to profile.nickname,
                        "avatar" to profile.avatar,
                        "timestamp" to System.currentTimeMillis()
                    ))
                    .await()
                _roleChangePending.value = true
            } catch (e: Exception) {
                Log.w(TAG, "Role change request failed: ${e.message}")
            }
        }
    }

    fun approveRoleChange(childUid: String) {
        val parentUid = _currentUid.value ?: return
        val dbInstance = db ?: return
        scope.launch {
            try {
                val batch = dbInstance.batch()
                
                val childProfileRef = dbInstance.collection("users").document(childUid)
                    .collection("profile").document("data")
                batch.update(childProfileRef, "role", UserProfile.ROLE_PARENT)
                
                batch.delete(dbInstance.collection("roleChangeRequests").document(childUid))
                
                batch.delete(dbInstance.collection("users").document(parentUid).collection("linkedChildren").document(childUid))
                batch.delete(dbInstance.collection("users").document(childUid).collection("linkedParents").document(parentUid))
                
                val otherParentsSnap = dbInstance.collection("users").document(childUid)
                    .collection("linkedParents").get().await()
                otherParentsSnap.documents.forEach { doc ->
                    if (doc.id != parentUid) {
                        batch.delete(doc.reference)
                        batch.delete(dbInstance.collection("users").document(doc.id).collection("linkedChildren").document(childUid))
                    }
                }
                
                batch.commit().await()
            } catch (e: Exception) {
                Log.w(TAG, "Approve role change failed: ${e.message}")
            }
        }
    }

    fun denyRoleChange(childUid: String) {
        val dbInstance = db ?: return
        scope.launch {
            try {
                dbInstance.collection("roleChangeRequests").document(childUid).delete().await()
            } catch (e: Exception) {
                Log.w(TAG, "Deny role change failed: ${e.message}")
            }
        }
    }

    suspend fun deleteAccount(): Boolean {
        val uid = _currentUid.value ?: return false
        val dbInstance = db ?: return false
        
        Log.i(TAG, "Starting account deletion for $uid")

        val refsToDelete = mutableListOf<DocumentReference>()
        try {
            refsToDelete.add(dbInstance.collection("users").document(uid).collection("profile").document("data"))
            
            val linkedChildrenSnap = dbInstance.collection("users").document(uid).collection("linkedChildren").get().await()
            linkedChildrenSnap.documents.forEach { doc ->
                refsToDelete.add(doc.reference)
                refsToDelete.add(dbInstance.collection("users").document(doc.id).collection("linkedParents").document(uid))
            }
            
            val linkedParentsSnap = dbInstance.collection("users").document(uid).collection("linkedParents").get().await()
            linkedParentsSnap.documents.forEach { doc ->
                refsToDelete.add(doc.reference)
                refsToDelete.add(dbInstance.collection("users").document(doc.id).collection("linkedChildren").document(uid))
            }
            
            refsToDelete.add(dbInstance.collection("roleChangeRequests").document(uid))
            
            val dependentsSnap = dbInstance.collection("users").document(uid).collection("dependents").get().await()
            dependentsSnap.documents.forEach { depDoc ->
                val depId = depDoc.id
                val depCollections = listOf("symptomMarks", "medicationEntries", "medicationRecords", "medicationTakenLogs")
                depCollections.forEach { coll ->
                    val marksSnap = dbInstance.collection("marks").document(uid)
                        .collection("dependents").document(depId)
                        .collection(coll).get().await()
                    marksSnap.documents.forEach { refsToDelete.add(it.reference) }
                }
                refsToDelete.add(depDoc.reference)
            }

            val collections = listOf("quickMarks", "symptomMarks", "diaryEntries", "medicationEntries", "medicationRecords", "medicationTakenLogs")
            collections.forEach { coll ->
                val snap = dbInstance.collection("marks").document(uid).collection(coll).get().await()
                snap.documents.forEach { refsToDelete.add(it.reference) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to gather some Firestore references (might be offline): ${e.message}")
        }

        if (refsToDelete.isNotEmpty()) {
            Log.i(TAG, "Deleting ${refsToDelete.size} remote documents")
            refsToDelete.chunked(500).forEach { chunk ->
                try {
                    val batch = dbInstance.batch()
                    chunk.forEach { batch.delete(it) }
                    batch.commit().await()
                } catch (e: Exception) {
                    Log.w(TAG, "Remote chunk deletion failed: ${e.message}")
                }
            }
        }
        
        try {
            Log.i(TAG, "Cleaning up local data")
            dao.clearAllUserData()
            profileStore.clearProfile()
            signOutAndRestore()
        } catch (e: Exception) {
            Log.e(TAG, "Critical: Local cleanup failed: ${e.message}")
        }
        
        return true
    }

    private fun listenToRoleChangeRequests(uid: String) {
        roleChangeRequestsListener?.remove()
        val dbInstance = db ?: return
        
        roleChangeRequestsListener = dbInstance.collection("roleChangeRequests")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "roleChangeRequests: $err"); return@addSnapshotListener }
                if (snap == null) return@addSnapshotListener
                
                val childrenIds = _linkedChildren.value.map { it.uid }.toSet()
                val requests = snap.documents
                    .filter { it.id in childrenIds }
                    .map { doc ->
                        RoleChangeRequest(
                            uid = doc.id,
                            nickname = doc.getString("nickname") ?: "Laps",
                            avatar = doc.getString("avatar") ?: "🦊",
                            timestamp = doc.getLong("timestamp") ?: 0L
                        )
                    }
                
                val oldIds = _roleChangeRequests.value.map { it.uid }.toSet()
                requests.forEach { req ->
                    if (req.uid !in oldIds) {
                        showRoleRequestNotification(req)
                    }
                }
                
                _roleChangeRequests.value = requests
            }
    }

    private fun listenToOwnProfile(uid: String) {
        ownProfileListener?.remove()
        val dbInstance = db ?: return
        
        ownProfileListener = dbInstance.collection("users").document(uid)
            .collection("profile").document("data")
            .addSnapshotListener { doc, err ->
                if (err != null) { Log.w(TAG, "ownProfileListener: $err"); return@addSnapshotListener }
                if (doc == null || !doc.exists()) return@addSnapshotListener
                
                val remoteRole = doc.getString("role") ?: return@addSnapshotListener
                val localProfile = profileStore.get()
                
                if (remoteRole != localProfile.role) {
                    val updated = localProfile.copy(role = remoteRole)
                    profileStore.save(updated)
                    if (remoteRole == UserProfile.ROLE_PARENT) {
                        _roleChangePending.value = false
                    }
                }
                
                scope.launch {
                    try {
                        val req = dbInstance.collection("roleChangeRequests").document(uid).get().await()
                        _roleChangePending.value = req.exists()
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to check roleChangePending: ${e.message}")
                        _roleChangePending.value = false
                    }
                }
            }
    }

    private fun showRoleRequestNotification(req: RoleChangeRequest) {
        val lang = profileStore.getLanguage()
        val titleStr = AppStrings.get("notif.role_request_title", lang)
        val bodyStr = AppStrings.get("notif.role_request_body", lang).replace("{name}", req.nickname)
        
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val channelId = "role_changes"
        
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(channelId, "Role Changes", android.app.NotificationManager.IMPORTANCE_DEFAULT)
            notificationManager.createNotificationChannel(channel)
        }
        
        val builder = androidx.core.app.NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(titleStr)
            .setContentText(bodyStr)
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            
        notificationManager.notify(req.uid.hashCode(), builder.build())
    }

    fun createDependent(parentUid: String, nickname: String, avatar: String) {
        val dbInstance = db ?: return
        val id = java.util.UUID.randomUUID().toString()
        scope.launch {
            try {
                dbInstance.collection("users").document(parentUid)
                    .collection("dependents").document(id)
                    .set(mapOf("nickname" to nickname, "avatar" to avatar))
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "createDependent failed: ${e.message}")
                _lastError.value = "Isiku loomine ebaõnnestus: ${e.message}"
            }
        }
    }

    fun updateDependent(parentUid: String, dependentId: String, nickname: String, avatar: String) {
        val dbInstance = db ?: return
        scope.launch {
            try {
                dbInstance.collection("users").document(parentUid)
                    .collection("dependents").document(dependentId)
                    .set(mapOf("nickname" to nickname, "avatar" to avatar))
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "updateDependent failed: ${e.message}")
                _lastError.value = "Isiku muutmine ebaõnnestus: ${e.message}"
            }
        }
    }

    fun deleteDependent(parentUid: String, dependentId: String) {
        val dbInstance = db ?: return
        scope.launch {
            try {
                val marksSnap = dbInstance
                    .collection("marks").document(parentUid)
                    .collection("dependents").document(dependentId)
                    .collection("symptomMarks")
                    .get().await()
                marksSnap.documents.forEach { it.reference.delete() }

                val medEntriesSnap = dbInstance
                    .collection("marks").document(parentUid)
                    .collection("dependents").document(dependentId)
                    .collection("medicationEntries")
                    .get().await()
                medEntriesSnap.documents.forEach { it.reference.delete() }

                dbInstance.collection("users").document(parentUid)
                    .collection("dependents").document(dependentId)
                    .delete().await()
            } catch (e: Exception) {
                Log.w(TAG, "deleteDependent failed: ${e.message}")
            }
        }
        dependentListeners[dependentId]?.remove()
        dependentListeners.remove(dependentId)
        dependentListeners["$dependentId:me"]?.remove()
        dependentListeners.remove("$dependentId:me")
        dependentListeners["$dependentId:mr"]?.remove()
        dependentListeners.remove("$dependentId:mr")
        dependentListeners["$dependentId:tl"]?.remove()
        dependentListeners.remove("$dependentId:tl")
        _dependents.value             = _dependents.value.filter { it.id != dependentId }
        _dependentSymptomMarks.value  = _dependentSymptomMarks.value - dependentId
        _dependentMedicationEntries.value = _dependentMedicationEntries.value - dependentId
        _dependentMedicationRecords.value = _dependentMedicationRecords.value - dependentId
        _dependentMedicationTakenLogs.value = _dependentMedicationTakenLogs.value - dependentId
    }

    fun uploadDependentSymptomMark(parentUid: String, dependentId: String, mark: SymptomMark) {
        val dbInstance = db ?: return
        scope.launch {
            try {
                dbInstance
                    .collection("marks").document(parentUid)
                    .collection("dependents").document(dependentId)
                    .collection("symptomMarks").document(mark.id.toString())
                    .set(mapOf(
                        "date"      to mark.date,
                        "notes"     to mark.notes,
                        "createdAt" to mark.createdAt
                    ))
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "uploadDependentSymptomMark failed: ${e.message}")
            }
        }
    }

    fun deleteDependentSymptomMark(parentUid: String, dependentId: String, markId: Long) {
        val dbInstance = db ?: return
        scope.launch {
            try {
                dbInstance
                    .collection("marks").document(parentUid)
                    .collection("dependents").document(dependentId)
                    .collection("symptomMarks").document(markId.toString())
                    .delete().await()
            } catch (e: Exception) {
                Log.w(TAG, "deleteDependentSymptomMark failed: ${e.message}")
            }
        }
    }

    private fun listenToDependents(parentUid: String) {
        dependentsListener?.remove()
        val dbInstance = db ?: return
        dependentsListener = dbInstance
            .collection("users").document(parentUid)
            .collection("dependents")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "dependents: $err"); return@addSnapshotListener }
                if (snap == null) return@addSnapshotListener
                val deps = snap.documents.mapIndexed { idx, doc ->
                    DependentPerson(
                        id         = doc.id,
                        nickname   = doc.getString("nickname") ?: "Isik",
                        avatar     = doc.getString("avatar")   ?: "👤",
                        colorIndex = idx % DEPENDENT_PALETTE.size
                    )
                }
                _dependents.value = deps
                deps.forEach { listenToDependentMarks(parentUid, it.id) }
            }
    }

    private fun listenToDependentMarks(parentUid: String, dependentId: String) {
        val dbInstance = db ?: return
        if (dependentListeners.containsKey(dependentId)) return

        val smListener = dbInstance
            .collection("marks").document(parentUid)
            .collection("dependents").document(dependentId)
            .collection("symptomMarks")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "dependentMarks $dependentId: $err"); return@addSnapshotListener }
                val marks = snap?.documents?.mapNotNull { it.toSymptomMark() } ?: emptyList()
                _dependentSymptomMarks.value = _dependentSymptomMarks.value + (dependentId to marks)
            }
        dependentListeners[dependentId] = smListener

        val meListener = dbInstance
            .collection("marks").document(parentUid)
            .collection("dependents").document(dependentId)
            .collection("medicationEntries")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "dependentMedicationEntries $dependentId: $err"); return@addSnapshotListener }
                val entries = snap?.documents?.mapNotNull { it.toMedicationEntry() } ?: emptyList()
                _dependentMedicationEntries.value = _dependentMedicationEntries.value + (dependentId to entries)
            }
        dependentListeners["$dependentId:me"] = meListener

        val mrListener = dbInstance
            .collection("marks").document(parentUid)
            .collection("dependents").document(dependentId)
            .collection("medicationRecords")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "dependentMedicationRecords $dependentId: $err"); return@addSnapshotListener }
                val records = snap?.documents?.mapNotNull { it.toMedicationRecord() } ?: emptyList()
                _dependentMedicationRecords.value = _dependentMedicationRecords.value + (dependentId to records)
            }
        dependentListeners["$dependentId:mr"] = mrListener

        val tlListener = dbInstance
            .collection("marks").document(parentUid)
            .collection("dependents").document(dependentId)
            .collection("medicationTakenLogs")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "dependentMedicationTakenLogs $dependentId: $err"); return@addSnapshotListener }
                val logs = snap?.documents?.mapNotNull { it.toMedicationTakenLog() } ?: emptyList()
                _dependentMedicationTakenLogs.value = _dependentMedicationTakenLogs.value + (dependentId to logs)
            }
        dependentListeners["$dependentId:tl"] = tlListener
    }

    fun dispose() {
        pairingCodeListener?.remove()
        pairingCodeListener = null
        linkedChildrenListener?.remove()
        linkedChildrenListener = null
        linkedChildProfileListeners.values.forEach { it.remove() }
        linkedChildProfileListeners.clear()
        childListeners.values.forEach { it.remove() }
        childListeners.clear()
        dependentsListener?.remove()
        dependentsListener = null
        dependentListeners.values.forEach { it.remove() }
        dependentListeners.clear()
        linkedParentsListener?.remove()
        linkedParentsListener = null
        roleChangeRequestsListener?.remove()
        roleChangeRequestsListener = null
        ownProfileListener?.remove()
        ownProfileListener = null
        removeOwnRemoteDataListeners()
    }

    fun clearLastError() { _lastError.value = null }

    companion object {
        private const val TAG = "SyncService"
    }
}
