package ee.nano.sync

import ee.nano.util.*
import ee.nano.ui.theme.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.analysis.*
import ee.nano.data.local.*
import ee.nano.data.remote.*
import ee.nano.sync.*
import ee.nano.sync.firestore.*
import ee.nano.notification.*
import ee.nano.ui.common.*
import ee.nano.ui.navigation.*
import ee.nano.ui.oie.*
import ee.nano.ui.diary.*
import ee.nano.ui.analysis.*
import ee.nano.ui.settings.*
import ee.nano.ui.auth.*
import ee.nano.app.*

import android.content.Context
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Locale

class SyncService(
    private val context: Context,
    private val scope:   CoroutineScope
) {
    private val profileStore = UserProfileStore(context)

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

    private val _dependents = MutableStateFlow<List<DependentPerson>>(emptyList())
    val dependents: StateFlow<List<DependentPerson>> = _dependents

    private val _dependentSymptomMarks = MutableStateFlow<Map<String, List<SymptomMark>>>(emptyMap())
    val dependentSymptomMarks: StateFlow<Map<String, List<SymptomMark>>> = _dependentSymptomMarks

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError

    private val _remoteProfile = MutableStateFlow<UserProfile?>(null)
    val remoteProfile: StateFlow<UserProfile?> = _remoteProfile

    private val _isGuestSession = MutableStateFlow(profileStore.isGuestSession())
    val isGuestSession: StateFlow<Boolean> = _isGuestSession

    private var auth: FirebaseAuth? = null
    private var db:   FirebaseFirestore? = null
    private val childListeners = mutableMapOf<String, ListenerRegistration>()
    private var linkedChildrenListener: ListenerRegistration? = null
    private val dependentListeners = mutableMapOf<String, ListenerRegistration>()
    private var dependentsListener: ListenerRegistration? = null
    private var linkedParentsListener: ListenerRegistration? = null
    private val ownRemoteListeners = mutableMapOf<String, ListenerRegistration>()

    init {
        tryInit()
    }

    private fun tryInit() {
        try {
            auth = FirebaseAuth.getInstance()
            db   = FirebaseFirestore.getInstance()
            _isAvailable.value = true
            val currentUser = auth?.currentUser
            if (currentUser != null) {
                scope.launch {
                    try {
                        if (profileStore.isGuestSession() && currentUser.isAnonymous == false) {
                            onGuestSignedIn(currentUser.uid)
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
        _linkedChildren.value = emptyList()
        _childrenQuickMarks.value = emptyMap()
        _childrenDiaryEntries.value = emptyMap()
        _childrenSymptomMarks.value = emptyMap()
        _childrenMedicationEntries.value = emptyMap()
        _childrenMedicationRecords.value = emptyMap()
        _childrenMedicationTakenLogs.value = emptyMap()
        _hasLinkedParents.value = false
        _remoteOwnSymptomMarks.value = emptyList()
        _remoteOwnMedicationEntries.value = emptyList()
        _remoteOwnMedicationRecords.value = emptyList()
        _remoteOwnMedicationTakenLogs.value = emptyList()
        _remoteOwnQuickMarks.value = emptyList()
        _remoteOwnDiaryEntries.value = emptyList()
        _dependents.value = emptyList()
        _dependentSymptomMarks.value = emptyMap()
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
        _currentUid.value = uid
        profileStore.setFirebaseUid(uid)
        uploadProfile(uid)
        listenToLinkedChildren(uid)
        listenToDependents(uid)
        listenToLinkedParents(uid)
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
        } catch (e: Exception) {
            Log.w(TAG, "Profile upload failed: ${e.message}")
        }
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
        scope.launch {
            try {
                dbInstance.collection("marks").document(uid)
                    .collection("medicationEntries").document(entry.id.toString())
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
                        "targetUid"           to entry.targetUid
                    ))
                    .await()
                if (record != null) {
                    try {
                        val recordRef = dbInstance.collection("marks").document(uid)
                            .collection("medicationRecords").document(record.id.toString())
                        val existing = recordRef.get().await()
                        if (!existing.exists()) {
                            recordRef.set(mapOf(
                                "name"      to record.name,
                                "dosage"    to record.dosage,
                                "category"  to record.category.name,
                                "icon"      to record.icon,
                                "isCustom"  to record.isCustom,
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
        scope.launch {
            try {
                dbInstance.collection("marks").document(uid)
                    .collection("medicationEntries").document(entryId.toString())
                    .delete()
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "MedicationEntry delete failed: ${e.message}")
            }
        }
    }

    fun uploadMedicationTakenLog(uid: String, log: MedicationTakenLog) {
        val dbInstance = db ?: return
        scope.launch {
            try {
                dbInstance.collection("marks").document(uid)
                    .collection("medicationTakenLogs").document(log.id.toString())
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
        scope.launch {
            try {
                dbInstance.collection("marks").document(uid)
                    .collection("medicationTakenLogs").document(logId.toString())
                    .delete()
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "MedicationTakenLog delete failed: ${e.message}")
            }
        }
    }

    fun uploadDiaryEntry(uid: String, entry: DiaryEntry) {
        val dbInstance = db ?: return
        scope.launch {
            try {
                dbInstance.collection("marks").document(uid)
                    .collection("diaryEntries").document(entry.id.toString())
                    .set(mapOf(
                        "date"            to entry.date,
                        "timeSlot"        to entry.timeSlot.name,
                        "hour"            to entry.hour,
                        "overallSeverity" to entry.overallSeverity,
                        "notes"           to entry.notes,
                        "createdAt"       to entry.createdAt
                    ))
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "DiaryEntry upload failed: ${e.message}")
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

    suspend fun linkChildByCode(code: String): LinkedChild? {
        val dbInstance = db ?: return null
        val parentUid  = _currentUid.value ?: return null
        val upperCode  = code.uppercase(Locale.ROOT)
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

            val nickname = codeDoc.getString("nickname") ?: "Laps"
            val avatar   = codeDoc.getString("avatar")   ?: "🦊"

            dbInstance.collection("users").document(parentUid)
                .collection("linkedChildren").document(childUid)
                .set(mapOf("nickname" to nickname, "avatar" to avatar))
                .await()
            dbInstance.collection("users").document(childUid)
                .collection("linkedParents").document(parentUid)
                .set(mapOf("linked" to true))
                .await()

            try {
                dbInstance.collection("pairingCodes").document(upperCode).delete().await()
            } catch (_: Exception) {  }
            try {
                dbInstance.collection("users").document(childUid)
                    .collection("profile").document("data")
                    .update("pairingCode", null)
                    .await()
            } catch (_: Exception) {  }

            val colorIndex = _linkedChildren.value.size % CHILD_PALETTE.size
            val child      = LinkedChild(childUid, nickname, avatar, colorIndex)
            profileStore.setPairingCode(null)
            child
        } catch (e: Exception) {
            _lastError.value = "Sidumine ebaõnnestus: ${e.message}"
            null
        }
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
        _linkedChildren.value              = _linkedChildren.value.filter { it.uid != childUid }
        _childrenQuickMarks.value          = _childrenQuickMarks.value - childUid
        _childrenDiaryEntries.value        = _childrenDiaryEntries.value - childUid
        _childrenSymptomMarks.value        = _childrenSymptomMarks.value - childUid
        _childrenMedicationEntries.value   = _childrenMedicationEntries.value - childUid
        _childrenMedicationRecords.value   = _childrenMedicationRecords.value - childUid
        _childrenMedicationTakenLogs.value = _childrenMedicationTakenLogs.value - childUid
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
                _linkedChildren.value = children
                children.forEach { listenToChildMarks(it.uid) }
            }
    }

    private fun listenToChildMarks(childUid: String) {
        val dbInstance = db ?: return
        if (childListeners.containsKey(childUid)) return

        val qmListener = dbInstance.collection("marks").document(childUid)
            .collection("quickMarks")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "childMarks $childUid: $err"); return@addSnapshotListener }
                val marks = snap?.documents?.mapNotNull { doc ->
                    try {
                        QuickMark(
                            id        = doc.id.toLongOrNull() ?: 0L,
                            date      = doc.getString("date") ?: return@mapNotNull null,
                            timeSlot  = TimeSlot.valueOf(doc.getString("timeSlot") ?: "FULL_DAY"),
                            hour      = doc.getLong("hour")?.toInt(),
                            icon      = doc.getString("icon") ?: "⭐",
                            createdAt = doc.getLong("createdAt") ?: 0L
                        )
                    } catch (_: Exception) { null }
                } ?: emptyList()
                _childrenQuickMarks.value = _childrenQuickMarks.value + (childUid to marks)
            }

        val smListener = dbInstance.collection("marks").document(childUid)
            .collection("symptomMarks")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "childSymptomMarks $childUid: $err"); return@addSnapshotListener }
                val marks = snap?.documents?.mapNotNull { doc ->
                    try {
                        SymptomMark(
                            id        = doc.id.toLongOrNull() ?: 0L,
                            date      = doc.getString("date") ?: return@mapNotNull null,
                            notes     = doc.getString("notes") ?: "",
                            createdAt = doc.getLong("createdAt") ?: 0L
                        )
                    } catch (_: Exception) { null }
                } ?: emptyList()
                _childrenSymptomMarks.value = _childrenSymptomMarks.value + (childUid to marks)
            }

        val meListener = dbInstance.collection("marks").document(childUid)
            .collection("medicationEntries")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "childMedicationEntries $childUid: $err"); return@addSnapshotListener }
                val entries = snap?.documents?.mapNotNull { doc ->
                    try {
                        MedicationEntry(
                            id                   = doc.id.toLongOrNull() ?: 0L,
                            medicationId         = doc.getLong("medicationId") ?: return@mapNotNull null,
                            startDate            = doc.getString("startDate") ?: return@mapNotNull null,
                            endDate              = doc.getString("endDate"),
                            status               = MedicationStatus.valueOf(doc.getString("status") ?: "ACTIVE"),
                            notes                = doc.getString("notes") ?: "",
                            createdAt            = doc.getLong("createdAt") ?: 0L,
                            reminderEnabled      = doc.getBoolean("reminderEnabled") ?: false,
                            reminderIntervalDays = doc.getLong("reminderIntervalDays")?.toInt() ?: 1,
                            reminderTime         = doc.getString("reminderTime") ?: "08:00",
                            targetUid            = doc.getString("targetUid")
                        )
                    } catch (_: Exception) { null }
                } ?: emptyList()
                _childrenMedicationEntries.value = _childrenMedicationEntries.value + (childUid to entries)
            }

        val mrListener = dbInstance.collection("marks").document(childUid)
            .collection("medicationRecords")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "childMedicationRecords $childUid: $err"); return@addSnapshotListener }
                val records = snap?.documents?.mapNotNull { doc ->
                    try {
                        MedicationRecord(
                            id        = doc.id.toLongOrNull() ?: 0L,
                            name      = doc.getString("name") ?: return@mapNotNull null,
                            dosage    = doc.getString("dosage") ?: "",
                            category  = MedicationCategory.valueOf(doc.getString("category") ?: "OTHER"),
                            icon      = doc.getString("icon") ?: "💊",
                            isCustom  = doc.getBoolean("isCustom") ?: false,
                            createdAt = doc.getLong("createdAt") ?: 0L
                        )
                    } catch (_: Exception) { null }
                } ?: emptyList()
                _childrenMedicationRecords.value = _childrenMedicationRecords.value + (childUid to records)
            }

        val tlListener = dbInstance.collection("marks").document(childUid)
            .collection("medicationTakenLogs")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "childMedicationTakenLogs $childUid: $err"); return@addSnapshotListener }
                val logs = snap?.documents?.mapNotNull { doc ->
                    try {
                        MedicationTakenLog(
                            id                = doc.id.toLongOrNull() ?: 0L,
                            medicationEntryId = doc.getLong("medicationEntryId") ?: return@mapNotNull null,
                            date              = doc.getString("date") ?: return@mapNotNull null,
                            takenAt           = doc.getLong("takenAt") ?: 0L,
                            takenByUid        = doc.getString("takenByUid")
                        )
                    } catch (_: Exception) { null }
                } ?: emptyList()
                _childrenMedicationTakenLogs.value = _childrenMedicationTakenLogs.value + (childUid to logs)
            }

        childListeners[childUid] = qmListener
        childListeners["$childUid:sm"] = smListener
        childListeners["$childUid:me"] = meListener
        childListeners["$childUid:mr"] = mrListener
        childListeners["$childUid:tl"] = tlListener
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
                if (hasParents) {
                    listenToOwnRemoteData(ownUid)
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
                val marks = snap?.documents?.mapNotNull { doc ->
                    try {
                        SymptomMark(
                            id        = doc.id.toLongOrNull() ?: 0L,
                            date      = doc.getString("date") ?: return@mapNotNull null,
                            notes     = doc.getString("notes") ?: "",
                            createdAt = doc.getLong("createdAt") ?: 0L
                        )
                    } catch (_: Exception) { null }
                } ?: emptyList()
                _remoteOwnSymptomMarks.value = marks
            }

        val meListener = dbInstance.collection("marks").document(ownUid)
            .collection("medicationEntries")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "ownRemoteMedicationEntries: $err"); return@addSnapshotListener }
                val entries = snap?.documents?.mapNotNull { doc ->
                    try {
                        MedicationEntry(
                            id                   = doc.id.toLongOrNull() ?: 0L,
                            medicationId         = doc.getLong("medicationId") ?: return@mapNotNull null,
                            startDate            = doc.getString("startDate") ?: return@mapNotNull null,
                            endDate              = doc.getString("endDate"),
                            status               = MedicationStatus.valueOf(doc.getString("status") ?: "ACTIVE"),
                            notes                = doc.getString("notes") ?: "",
                            createdAt            = doc.getLong("createdAt") ?: 0L,
                            reminderEnabled      = doc.getBoolean("reminderEnabled") ?: false,
                            reminderIntervalDays = doc.getLong("reminderIntervalDays")?.toInt() ?: 1,
                            reminderTime         = doc.getString("reminderTime") ?: "08:00",
                            targetUid            = doc.getString("targetUid")
                        )
                    } catch (_: Exception) { null }
                } ?: emptyList()
                _remoteOwnMedicationEntries.value = entries
            }

        val mrListener = dbInstance.collection("marks").document(ownUid)
            .collection("medicationRecords")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "ownRemoteMedicationRecords: $err"); return@addSnapshotListener }
                val records = snap?.documents?.mapNotNull { doc ->
                    try {
                        MedicationRecord(
                            id        = doc.id.toLongOrNull() ?: 0L,
                            name      = doc.getString("name") ?: return@mapNotNull null,
                            dosage    = doc.getString("dosage") ?: "",
                            category  = MedicationCategory.valueOf(doc.getString("category") ?: "OTHER"),
                            icon      = doc.getString("icon") ?: "💊",
                            isCustom  = doc.getBoolean("isCustom") ?: false,
                            createdAt = doc.getLong("createdAt") ?: 0L
                        )
                    } catch (_: Exception) { null }
                } ?: emptyList()
                _remoteOwnMedicationRecords.value = records
            }

        val tlListener = dbInstance.collection("marks").document(ownUid)
            .collection("medicationTakenLogs")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "ownRemoteMedicationTakenLogs: $err"); return@addSnapshotListener }
                val logs = snap?.documents?.mapNotNull { doc ->
                    try {
                        MedicationTakenLog(
                            id                = doc.id.toLongOrNull() ?: 0L,
                            medicationEntryId = doc.getLong("medicationEntryId") ?: return@mapNotNull null,
                            date              = doc.getString("date") ?: return@mapNotNull null,
                            takenAt           = doc.getLong("takenAt") ?: 0L,
                            takenByUid        = doc.getString("takenByUid")
                        )
                    } catch (_: Exception) { null }
                } ?: emptyList()
                _remoteOwnMedicationTakenLogs.value = logs
            }

        val qmListener = dbInstance.collection("marks").document(ownUid)
            .collection("quickMarks")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "ownRemoteQuickMarks: $err"); return@addSnapshotListener }
                val marks = snap?.documents?.mapNotNull { doc ->
                    try {
                        QuickMark(
                            id        = doc.id.toLongOrNull() ?: 0L,
                            date      = doc.getString("date") ?: return@mapNotNull null,
                            timeSlot  = TimeSlot.valueOf(doc.getString("timeSlot") ?: "FULL_DAY"),
                            hour      = doc.getLong("hour")?.toInt(),
                            icon      = doc.getString("icon") ?: "⭐",
                            createdAt = doc.getLong("createdAt") ?: 0L
                        )
                    } catch (_: Exception) { null }
                } ?: emptyList()
                _remoteOwnQuickMarks.value = marks
            }

        val deListener = dbInstance.collection("marks").document(ownUid)
            .collection("diaryEntries")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "ownRemoteDiaryEntries: $err"); return@addSnapshotListener }
                val entries = snap?.documents?.mapNotNull { doc ->
                    try {
                        DiaryEntry(
                            id              = doc.id.toLongOrNull() ?: 0L,
                            date            = doc.getString("date") ?: return@mapNotNull null,
                            timeSlot        = TimeSlot.valueOf(doc.getString("timeSlot") ?: "FULL_DAY"),
                            hour            = doc.getLong("hour")?.toInt(),
                            overallSeverity = doc.getLong("overallSeverity")?.toInt() ?: 0,
                            notes           = doc.getString("notes") ?: "",
                            createdAt       = doc.getLong("createdAt") ?: 0L
                        )
                    } catch (_: Exception) { null }
                } ?: emptyList()
                _remoteOwnDiaryEntries.value = entries
            }

        ownRemoteListeners["$ownUid:sm"] = smListener
        ownRemoteListeners["$ownUid:me"] = meListener
        ownRemoteListeners["$ownUid:mr"] = mrListener
        ownRemoteListeners["$ownUid:tl"] = tlListener
        ownRemoteListeners["$ownUid:qm"] = qmListener
        ownRemoteListeners["$ownUid:de"] = deListener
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

                dbInstance.collection("users").document(parentUid)
                    .collection("dependents").document(dependentId)
                    .delete().await()
            } catch (e: Exception) {
                Log.w(TAG, "deleteDependent failed: ${e.message}")
            }
        }
        dependentListeners[dependentId]?.remove()
        dependentListeners.remove(dependentId)
        _dependents.value             = _dependents.value.filter { it.id != dependentId }
        _dependentSymptomMarks.value  = _dependentSymptomMarks.value - dependentId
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

        val listener = dbInstance
            .collection("marks").document(parentUid)
            .collection("dependents").document(dependentId)
            .collection("symptomMarks")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.w(TAG, "dependentMarks $dependentId: $err"); return@addSnapshotListener }
                val marks = snap?.documents?.mapNotNull { doc ->
                    try {
                        SymptomMark(
                            id        = doc.id.toLongOrNull() ?: 0L,
                            date      = doc.getString("date") ?: return@mapNotNull null,
                            notes     = doc.getString("notes") ?: "",
                            createdAt = doc.getLong("createdAt") ?: 0L
                        )
                    } catch (_: Exception) { null }
                } ?: emptyList()
                _dependentSymptomMarks.value = _dependentSymptomMarks.value + (dependentId to marks)
            }
        dependentListeners[dependentId] = listener
    }

    fun dispose() {
        linkedChildrenListener?.remove()
        linkedChildrenListener = null
        childListeners.values.forEach { it.remove() }
        childListeners.clear()
        dependentsListener?.remove()
        dependentsListener = null
        dependentListeners.values.forEach { it.remove() }
        dependentListeners.clear()
        linkedParentsListener?.remove()
        linkedParentsListener = null
        ownRemoteListeners.values.forEach { it.remove() }
        ownRemoteListeners.clear()
    }

    fun clearLastError() { _lastError.value = null }

    companion object {
        private const val TAG = "SyncService"
    }
}
