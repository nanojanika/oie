package ee.nano.domain.sync

import ee.nano.domain.model.ServerCopy

enum class SyncedCollection { QUICK_MARKS, SYMPTOM_MARKS, DIARY_ENTRIES, MEDICATION_RECORDS, MEDICATION_ENTRIES, MEDICATION_TAKEN_LOGS }

interface RemoteStamps {
    suspend fun serverUpdatedAt(uid: String, collection: SyncedCollection, id: Long): Long?

    suspend fun serverCopy(uid: String, collection: SyncedCollection, id: Long): ServerCopy?
}
