package ee.nano.sync

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import ee.nano.data.remote.FirestoreFields
import ee.nano.data.remote.toDiaryEntryWithDetails
import ee.nano.util.AppLog
import ee.nano.data.remote.toMedicationEntry
import ee.nano.data.remote.toMedicationRecord
import ee.nano.data.remote.toMedicationTakenLog
import ee.nano.data.remote.toQuickMark
import ee.nano.data.remote.toSymptomMark
import ee.nano.data.remote.updatedAtOf
import ee.nano.domain.model.ServerCopy
import ee.nano.domain.sync.SyncedCollection
import kotlinx.coroutines.tasks.await

private const val SERVER_STAMPS_TAG = "ServerStamps"

internal val SyncedCollection.firestoreName: String
    get() = when (this) {
        SyncedCollection.QUICK_MARKS -> "quickMarks"
        SyncedCollection.SYMPTOM_MARKS -> "symptomMarks"
        SyncedCollection.DIARY_ENTRIES -> "diaryEntries"
        SyncedCollection.MEDICATION_RECORDS -> "medicationRecords"
        SyncedCollection.MEDICATION_ENTRIES -> "medicationEntries"
        SyncedCollection.MEDICATION_TAKEN_LOGS -> "medicationTakenLogs"
    }

internal fun personRoot(db: FirebaseFirestore, currentUid: String, uid: String, isDependent: Boolean): DocumentReference =
    if (isDependent) db.collection("marks").document(currentUid).collection("dependents").document(uid)
    else db.collection("marks").document(uid)

internal suspend fun readServerUpdatedAt(root: DocumentReference, collection: SyncedCollection, id: Long): Long? {
    val doc = serverDocument(root, collection, id)
    return if (doc.exists()) doc.updatedAtOf() else null
}

internal suspend fun readServerCopy(root: DocumentReference, collection: SyncedCollection, id: Long): ServerCopy? {
    val doc = serverDocument(root, collection, id)
    if (!doc.exists()) return null
    val copy = runCatching {
        when (collection) {
            SyncedCollection.QUICK_MARKS -> doc.toQuickMark()?.let(ServerCopy::Quick)
            SyncedCollection.SYMPTOM_MARKS -> doc.toSymptomMark()?.let(ServerCopy::Symptom)
            SyncedCollection.DIARY_ENTRIES -> doc.toDiaryEntryWithDetails()?.let(ServerCopy::Diary)
            SyncedCollection.MEDICATION_RECORDS -> doc.toMedicationRecord()?.let(ServerCopy::Record)
            SyncedCollection.MEDICATION_ENTRIES -> doc.toMedicationEntry()?.let(ServerCopy::Course)
            SyncedCollection.MEDICATION_TAKEN_LOGS -> doc.takeIf { it.get(FirestoreFields.TAKEN_AT) != null }?.toMedicationTakenLog()?.let(ServerCopy::Taken)
        }
    }.onFailure { AppLog.w(SERVER_STAMPS_TAG, "Server copy could not be read", it) }.getOrNull()
    return copy ?: ServerCopy.Unreadable(doc.updatedAtOf())
}

private suspend fun serverDocument(root: DocumentReference, collection: SyncedCollection, id: Long): DocumentSnapshot =
    root.collection(collection.firestoreName).document(id.toString()).get(Source.SERVER).await()
