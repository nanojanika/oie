package ee.nano.sync

import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.Source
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
import ee.nano.domain.sync.SyncedCollection.DIARY_ENTRIES
import ee.nano.domain.sync.SyncedCollection.MEDICATION_ENTRIES
import ee.nano.domain.sync.SyncedCollection.MEDICATION_RECORDS
import ee.nano.domain.sync.SyncedCollection.MEDICATION_TAKEN_LOGS
import ee.nano.domain.sync.SyncedCollection.QUICK_MARKS
import ee.nano.domain.sync.SyncedCollection.SYMPTOM_MARKS

private const val SERVER_STAMPS_TAG = "ServerStamps"

internal val SyncedCollection.firestoreName: String
    get() = when (this) {
        QUICK_MARKS -> "quickMarks"
        SYMPTOM_MARKS -> "symptomMarks"
        DIARY_ENTRIES -> "diaryEntries"
        MEDICATION_RECORDS -> "medicationRecords"
        MEDICATION_ENTRIES -> "medicationEntries"
        MEDICATION_TAKEN_LOGS -> "medicationTakenLogs"
    }

internal suspend fun readServerUpdatedAt(root: DocumentReference, collection: SyncedCollection, id: Long): Long? {
    val doc = serverDocument(root, collection, id)
    return if (doc.exists) doc.updatedAtOf() else null
}

internal suspend fun readServerCopy(root: DocumentReference, collection: SyncedCollection, id: Long): ServerCopy? {
    val doc = serverDocument(root, collection, id)
    if (!doc.exists) return null
    val copy = runCatching {
        when (collection) {
            QUICK_MARKS -> doc.toQuickMark()?.let(ServerCopy::Quick)
            SYMPTOM_MARKS -> doc.toSymptomMark()?.let(ServerCopy::Symptom)
            DIARY_ENTRIES -> doc.toDiaryEntryWithDetails()?.let(ServerCopy::Diary)
            MEDICATION_RECORDS -> doc.toMedicationRecord()?.let(ServerCopy::Record)
            MEDICATION_ENTRIES -> doc.toMedicationEntry()?.let(ServerCopy::Course)
            MEDICATION_TAKEN_LOGS -> doc.takeIf { it.hasTakenAtTime() }?.toMedicationTakenLog()?.let(ServerCopy::Taken)
        }
    }.onFailure { AppLog.w(SERVER_STAMPS_TAG, "Server copy could not be read", it) }.getOrNull()
    return copy ?: ServerCopy.Unreadable(doc.updatedAtOf())
}

private fun DocumentSnapshot.hasTakenAtTime(): Boolean {
    val fields: Map<String, Any?> = rawData()?.readable().orEmpty()
    val takenAt = fields[FirestoreFields.TAKEN_AT]
    return takenAt is KeptTimestamp || takenAt is Long || takenAt is Double
}

private suspend fun serverDocument(root: DocumentReference, collection: SyncedCollection, id: Long): DocumentSnapshot =
    root.collection(collection.firestoreName).document(id.toString()).get(Source.SERVER).await()
