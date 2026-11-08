package ee.nano.sync

import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FirebaseFirestore
import ee.nano.data.remote.FirestoreFields
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.domain.sync.SyncedCollection
import ee.nano.util.AppLog
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class FailedDeletionResend(
    private val uid: String,
    private val guard: AccountDeletionGuard,
    private val outbox: IOutboxRepository,
    private val profileStore: ISyncProfileStore,
    private val scope: CoroutineScope,
) {
    private val documents = guard.deletedDocuments

    private val read = HashMap<String, Pair<DocumentReference, RawDocumentData>>()

    private val deleted = LinkedHashSet<String>()

    private val queued = HashSet<String>()

    private val dependents = HashMap<String, DocumentSnapshot>()

    private val flagged get() = dependents.filterValues { it.getBoolean(ProfileSyncManager.DELETING) == true }.keys

    fun dependentsRead(docs: List<DocumentSnapshot>) = docs.forEach { dependents[it.id] = it }

    fun read(doc: DocumentSnapshot): DocumentReference {
        val ref = doc.reference
        documents.read(ref.path) { doc.getLong(FirestoreFields.ID) }
        doc.rawData()?.let { read[ref.path] = ref to it }
        return ref
    }

    suspend fun beforeMarksCommit(batch: List<DocumentReference>) {
        val paths = batch.map { it.path }
        val skipped = flagged
        documents.marksOf(paths).forEach { (key, ids) ->
            val (person, name) = key
            val collection = COLLECTIONS[name] ?: return@forEach
            if (person in skipped) return@forEach
            outbox.requeueSyncedRecords(if (person == uid) null else person, collection, ids).forEach { queued += "$person/$name/$it" }
        }
        documents.deleting(paths)
        paths.filterTo(deleted) { it in read && personOf(it) !in skipped }
    }

    fun beforeDependentsCommit(batch: List<DocumentReference>) {
        val ids = batch.mapTo(HashSet()) { it.id } - flagged
        ids.forEach { id ->
            val doc = dependents[id] ?: return@forEach
            if (profileStore.getPersonName(id) != null) return@forEach
            profileStore.savePersonName(id, doc.getString(FirestoreFields.NICKNAME).orEmpty())
            doc.getString(FirestoreFields.AVATAR)?.let { profileStore.savePersonAvatar(id, it) }
            profileStore.savePersonType(id, IPersonCacheRepository.TYPE_DEPENDENT)
        }
        profileStore.addDependentsToAdopt(ids)
    }

    fun restoreUnqueued(db: FirebaseFirestore) {
        try {
            val restore = deleted.filterNot(::requeued)
            if (restore.isEmpty()) return
            AppLog.i(TAG) { "Writing back ${restore.size} deleted records this phone has no row of" }
            restore.chunked(MAX_BATCH_WRITES).forEach { writeBack(db, it) }
        } catch (e: Exception) {
            AppLog.w(TAG, "Writing back the deleted records failed", e)
        }
    }

    private fun requeued(path: String): Boolean =
        documents.marksOf(listOf(path)).any { (key, ids) -> ids.any { "${key.first}/${key.second}/$it" in queued } }

    private fun writeBack(db: FirebaseFirestore, paths: List<String>) {
        val batch = db.batch()
        paths.forEach { path -> read.getValue(path).let { (ref, data) -> batch.setRaw(ref, data) } }
        val commit = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                batch.commit()
                documents.forget(paths)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Writing back the deleted records failed", e)
            }
        }
        guard.writeBacks.track(commit)
    }

    private fun personOf(path: String): String? = path.split('/').let { if (it.size == DEPENDENT_PARTS) it[DEPENDENT_ID] else it.getOrNull(1) }

    private companion object {
        const val TAG = "SyncService"
        const val DEPENDENT_PARTS = 6
        const val DEPENDENT_ID = 3

        val COLLECTIONS = mapOf(
            "quickMarks" to SyncedCollection.QUICK_MARKS,
            "symptomMarks" to SyncedCollection.SYMPTOM_MARKS,
            "diaryEntries" to SyncedCollection.DIARY_ENTRIES,
            "medicationEntries" to SyncedCollection.MEDICATION_ENTRIES,
            "medicationRecords" to SyncedCollection.MEDICATION_RECORDS,
            "medicationTakenLogs" to SyncedCollection.MEDICATION_TAKEN_LOGS,
        )
    }
}

internal class WriteBacks {
    private val lock = SynchronizedObject()
    private val commits = HashSet<Job>()

    fun track(commit: Job) {
        synchronized(lock) { commits += commit }
        commit.invokeOnCompletion { synchronized(lock) { commits -= commit } }
    }

    fun pending(): Boolean = synchronized(lock) { commits.any { !it.isCompleted } }
}
