package ee.nano.sync

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import ee.nano.data.remote.diaryEntryToFirestore
import ee.nano.data.remote.quickMarkOutboxToFirestore
import ee.nano.data.remote.quickMarkToFirestore
import ee.nano.data.remote.symptomMarkToFirestore
import ee.nano.data.remote.toSymptomMark
import ee.nano.domain.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import ee.nano.util.AppLog

class DiarySyncManager(
    private val scope: CoroutineScope,
    private val onSent: (SentRecord) -> Unit = {},
    private val onWriteRejected: () -> Unit = {}
) {
    private val _childrenQuickMarks = MutableStateFlow<Map<String, List<QuickMark>>>(emptyMap())
    val childrenQuickMarks: StateFlow<Map<String, List<QuickMark>>> = _childrenQuickMarks.asStateFlow()

    private val _childrenDiaryEntries = MutableStateFlow<Map<String, List<DiaryEntry>>>(emptyMap())
    val childrenDiaryEntries: StateFlow<Map<String, List<DiaryEntry>>> = _childrenDiaryEntries.asStateFlow()

    private val _childrenDiaryDetails = MutableStateFlow<Map<String, List<DiaryEntryWithDetails>>>(emptyMap())
    val childrenDiaryDetails: StateFlow<Map<String, List<DiaryEntryWithDetails>>> = _childrenDiaryDetails.asStateFlow()

    private val _childrenSymptomMarks = MutableStateFlow<Map<String, List<SymptomMark>>>(emptyMap())
    val childrenSymptomMarks: StateFlow<Map<String, List<SymptomMark>>> = _childrenSymptomMarks.asStateFlow()

    private val _childrenEvidenceErrors = MutableStateFlow<Map<String, Map<String, String>>>(emptyMap())
    val childrenEvidenceErrors: StateFlow<Map<String, Map<String, String>>> = _childrenEvidenceErrors.asStateFlow()

    private val _remoteOwnSymptomMarks = MutableStateFlow<List<SymptomMark>>(emptyList())
    val remoteOwnSymptomMarks: StateFlow<List<SymptomMark>> = _remoteOwnSymptomMarks.asStateFlow()

    private val _remoteOwnQuickMarks = MutableStateFlow<List<QuickMark>>(emptyList())
    val remoteOwnQuickMarks: StateFlow<List<QuickMark>> = _remoteOwnQuickMarks.asStateFlow()

    private val _remoteOwnDiaryEntries = MutableStateFlow<List<DiaryEntry>>(emptyList())
    val remoteOwnDiaryEntries: StateFlow<List<DiaryEntry>> = _remoteOwnDiaryEntries.asStateFlow()

    private val _remoteOwnDiaryDetails = MutableStateFlow<List<DiaryEntryWithDetails>>(emptyList())
    val remoteOwnDiaryDetails: StateFlow<List<DiaryEntryWithDetails>> = _remoteOwnDiaryDetails.asStateFlow()

    private val _dependentSymptomMarks = MutableStateFlow<Map<String, List<SymptomMark>>>(emptyMap())
    val dependentSymptomMarks: StateFlow<Map<String, List<SymptomMark>>> = _dependentSymptomMarks.asStateFlow()

    private val _dependentQuickMarks = MutableStateFlow<Map<String, List<QuickMark>>>(emptyMap())
    val dependentQuickMarks: StateFlow<Map<String, List<QuickMark>>> = _dependentQuickMarks.asStateFlow()

    private val _dependentDiaryDetails = MutableStateFlow<Map<String, List<DiaryEntryWithDetails>>>(emptyMap())
    val dependentDiaryDetails: StateFlow<Map<String, List<DiaryEntryWithDetails>>> = _dependentDiaryDetails.asStateFlow()

    fun setChildrenQuickMarks(childUid: String, items: List<QuickMark>) {
        _childrenQuickMarks.value = _childrenQuickMarks.value + (childUid to items)
    }

    fun setChildrenSymptomMarks(childUid: String, items: List<SymptomMark>) {
        _childrenSymptomMarks.value = _childrenSymptomMarks.value + (childUid to items)
    }

    fun setChildrenDiaryDetails(childUid: String, items: List<DiaryEntryWithDetails>) {
        _childrenDiaryDetails.value = _childrenDiaryDetails.value + (childUid to items)
        _childrenDiaryEntries.value = _childrenDiaryEntries.value + (childUid to items.map { it.entry })
    }

    fun setOwnSymptomMarks(items: List<SymptomMark>) { _remoteOwnSymptomMarks.value = items }
    fun setOwnQuickMarks(items: List<QuickMark>) { _remoteOwnQuickMarks.value = items }
    fun setOwnDiaryDetails(items: List<DiaryEntryWithDetails>) {
        _remoteOwnDiaryDetails.value = items
        _remoteOwnDiaryEntries.value = items.map { it.entry }
    }
    
    fun setDependentSymptomMarks(dependentId: String, items: List<SymptomMark>) {
        _dependentSymptomMarks.value = _dependentSymptomMarks.value + (dependentId to items)
    }

    fun setDependentQuickMarks(dependentId: String, items: List<QuickMark>) {
        _dependentQuickMarks.value = _dependentQuickMarks.value + (dependentId to items)
    }

    fun setDependentDiaryDetails(dependentId: String, items: List<DiaryEntryWithDetails>) {
        _dependentDiaryDetails.value = _dependentDiaryDetails.value + (dependentId to items)
    }

    fun recordChildEvidenceError(childUid: String, source: String, error: Throwable) {
        val childErrors = _childrenEvidenceErrors.value[childUid].orEmpty() +
            (source to (error.message ?: error.javaClass.simpleName))
        _childrenEvidenceErrors.value = _childrenEvidenceErrors.value + (childUid to childErrors)
    }

    fun clearChildEvidenceError(childUid: String, source: String) {
        val remaining = _childrenEvidenceErrors.value[childUid].orEmpty() - source
        _childrenEvidenceErrors.value = if (remaining.isEmpty()) {
            _childrenEvidenceErrors.value - childUid
        } else {
            _childrenEvidenceErrors.value + (childUid to remaining)
        }
    }

    fun clear() {
        _childrenQuickMarks.value = emptyMap()
        _childrenDiaryEntries.value = emptyMap()
        _childrenDiaryDetails.value = emptyMap()
        _childrenSymptomMarks.value = emptyMap()
        _childrenEvidenceErrors.value = emptyMap()
        clearOwn()
        _dependentSymptomMarks.value = emptyMap()
        _dependentQuickMarks.value = emptyMap()
        _dependentDiaryDetails.value = emptyMap()
    }

    fun clearOwn() {
        _remoteOwnSymptomMarks.value = emptyList()
        _remoteOwnQuickMarks.value = emptyList()
        _remoteOwnDiaryEntries.value = emptyList()
        _remoteOwnDiaryDetails.value = emptyList()
    }

    fun onChildRemoved(childUid: String) {
        _childrenQuickMarks.value = _childrenQuickMarks.value - childUid
        _childrenDiaryEntries.value = _childrenDiaryEntries.value - childUid
        _childrenDiaryDetails.value = _childrenDiaryDetails.value - childUid
        _childrenSymptomMarks.value = _childrenSymptomMarks.value - childUid
        _childrenEvidenceErrors.value = _childrenEvidenceErrors.value - childUid
    }

    fun onDependentRemoved(dependentId: String) {
        _dependentSymptomMarks.value = _dependentSymptomMarks.value - dependentId
        _dependentQuickMarks.value = _dependentQuickMarks.value - dependentId
        _dependentDiaryDetails.value = _dependentDiaryDetails.value - dependentId
    }

    fun uploadQuickMark(
        db: FirebaseFirestore,
        currentUid: String,
        uid: String,
        mark: QuickMark,
        isDependent: Boolean,
        isCorrection: Boolean = false
    ) {
        val root = if (isDependent) {
            db.collection("marks").document(currentUid).collection("dependents").document(uid)
        } else {
            db.collection("marks").document(uid)
        }
        scope.launch {
            try {
                val doc = root.collection("quickMarks").document(mark.id.toString())
                val payload = quickMarkToFirestore(mark, isCorrection)
                if (isCorrection) doc.set(payload, SetOptions.merge()).await() else doc.set(payload).await()
                onSent(SentRecord.Quick(mark))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWriteFailure("QuickMark upload failed", e)
            }
        }
    }

    suspend fun uploadQuickMarkAwait(db: FirebaseFirestore, currentUid: String, uid: String, mark: QuickMark, isDependent: Boolean) {
        diaryRoot(db, currentUid, uid, isDependent).collection("quickMarks").document(mark.id.toString())
            .set(quickMarkOutboxToFirestore(mark)).await()
    }

    fun deleteQuickMarkRemote(db: FirebaseFirestore, currentUid: String, uid: String, markId: Long, isDependent: Boolean) {
        val root = if (isDependent) {
            db.collection("marks").document(currentUid).collection("dependents").document(uid)
        } else {
            db.collection("marks").document(uid)
        }
        scope.launch {
            try {
                root.collection("quickMarks").document(markId.toString())
                    .delete()
                    .await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWriteFailure("QuickMark delete failed", e)
            }
        }
    }

    fun uploadSymptomMark(db: FirebaseFirestore, uid: String, mark: SymptomMark) {
        scope.launch {
            try {
                db.collection("marks").document(uid)
                    .collection("symptomMarks").document(mark.id.toString())
                    .set(symptomMarkToFirestore(mark))
                    .await()
                onSent(SentRecord.Symptom(mark))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWriteFailure("SymptomMark upload failed", e)
            }
        }
    }

    private fun diaryRoot(db: FirebaseFirestore, currentUid: String, uid: String, isDependent: Boolean) =
        if (isDependent) db.collection("marks").document(currentUid).collection("dependents").document(uid)
        else db.collection("marks").document(uid)

    suspend fun uploadDiaryEntryFullAwait(
        db: FirebaseFirestore, currentUid: String, uid: String, entry: DiaryEntry, symptoms: List<DiarySymptom>,
        allergens: List<AllergenEntry>, symptomRecords: List<SymptomRecord>, isDependent: Boolean
    ) {
        diaryRoot(db, currentUid, uid, isDependent).collection("diaryEntries").document(entry.id.toString())
            .set(diaryEntryToFirestore(entry, symptoms, allergens, symptomRecords)).await()
    }

    suspend fun deleteDiaryEntryRemoteAwait(db: FirebaseFirestore, currentUid: String, uid: String, entryId: Long, isDependent: Boolean) {
        diaryRoot(db, currentUid, uid, isDependent).collection("diaryEntries").document(entryId.toString()).delete().await()
    }

    suspend fun uploadSymptomMarkAwait(db: FirebaseFirestore, currentUid: String, uid: String, mark: SymptomMark, isDependent: Boolean) =
        if (isDependent) uploadDependentSymptomMarkAwait(db, currentUid, uid, mark) else uploadSymptomMarkAwait(db, uid, mark)

    suspend fun uploadSymptomMarkAwait(db: FirebaseFirestore, uid: String, mark: SymptomMark) {
        db.collection("marks").document(uid).collection("symptomMarks").document(mark.id.toString())
            .set(symptomMarkToFirestore(mark)).await()
    }

    suspend fun deleteSymptomMarkRemoteAwait(db: FirebaseFirestore, uid: String, markId: Long) {
        db.collection("marks").document(uid).collection("symptomMarks").document(markId.toString()).delete().await()
    }

    suspend fun fetchSymptomMarks(db: FirebaseFirestore, uid: String): List<SymptomMark> =
        db.collection("marks").document(uid).collection("symptomMarks")
            .get(com.google.firebase.firestore.Source.SERVER).await()
            .documents.mapNotNull { doc -> runCatching { doc.toSymptomMark() }.getOrNull() }

    fun deleteSymptomMarkRemote(db: FirebaseFirestore, uid: String, markId: Long) {
        scope.launch {
            try {
                db.collection("marks").document(uid)
                    .collection("symptomMarks").document(markId.toString())
                    .delete()
                    .await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWriteFailure("SymptomMark delete failed", e)
            }
        }
    }

    fun uploadDiaryEntryFull(
        db: FirebaseFirestore,
        currentUid: String,
        uid: String,
        entry: DiaryEntry,
        symptoms: List<DiarySymptom>,
        allergens: List<AllergenEntry>,
        symptomRecords: List<SymptomRecord>,
        isDependent: Boolean
    ) {
        val root = if (isDependent) {
            db.collection("marks").document(currentUid).collection("dependents").document(uid)
        } else {
            db.collection("marks").document(uid)
        }
        scope.launch {
            try {
                root.collection("diaryEntries").document(entry.id.toString())
                    .set(diaryEntryToFirestore(entry, symptoms, allergens, symptomRecords))
                    .await()
                onSent(SentRecord.Diary(entry, symptoms, allergens))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWriteFailure("DiaryEntry upload failed", e)
            }
        }
    }

    fun deleteDiaryEntryRemote(db: FirebaseFirestore, currentUid: String, uid: String, entryId: Long, isDependent: Boolean) {
        val root = if (isDependent) {
            db.collection("marks").document(currentUid).collection("dependents").document(uid)
        } else {
            db.collection("marks").document(uid)
        }
        scope.launch {
            try {
                root.collection("diaryEntries").document(entryId.toString())
                    .delete()
                    .await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWriteFailure("DiaryEntry delete failed", e)
            }
        }
    }

    suspend fun uploadDependentSymptomMarkAwait(db: FirebaseFirestore, parentUid: String, dependentId: String, mark: SymptomMark) {
        db.collection("marks").document(parentUid).collection("dependents").document(dependentId)
            .collection("symptomMarks").document(mark.id.toString())
            .set(symptomMarkToFirestore(mark)).await()
    }

    fun uploadDependentSymptomMark(db: FirebaseFirestore, parentUid: String, dependentId: String, mark: SymptomMark) {
        scope.launch {
            try {
                db.collection("marks").document(parentUid)
                    .collection("dependents").document(dependentId)
                    .collection("symptomMarks").document(mark.id.toString())
                    .set(symptomMarkToFirestore(mark))
                    .await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWriteFailure("uploadDependentSymptomMark failed", e)
            }
        }
    }

    fun deleteDependentSymptomMark(db: FirebaseFirestore, parentUid: String, dependentId: String, markId: Long) {
        scope.launch {
            try {
                db.collection("marks").document(parentUid)
                    .collection("dependents").document(dependentId)
                    .collection("symptomMarks").document(markId.toString())
                    .delete().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWriteFailure("deleteDependentSymptomMark failed", e)
            }
        }
    }

    private fun logWriteFailure(what: String, e: Exception) {
        AppLog.w(TAG, what, e)
        if (e.isPermissionDenied()) onWriteRejected()
    }

    companion object {
        private const val TAG = "DiarySyncManager"
    }
}
