package ee.nano.sync

import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import ee.nano.data.remote.FirestoreFields
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.domain.sync.SyncedCollection
import ee.nano.util.AppLog
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException

internal class FailedDeletionResend(
    private val uid: String,
    private val guard: AccountDeletionGuard,
    private val outbox: IOutboxRepository,
    private val profileStore: ISyncProfileStore,
    private val pendingCleanups: IPendingCleanupRepository,
    private val disk: java.util.concurrent.Executor,
) {
    private val documents = guard.deletedDocuments

    private val read = HashMap<String, Pair<DocumentReference, Map<String, Any?>>>()

    private val deleted = LinkedHashSet<String>()

    private val keptFiles: MutableList<java.io.File> = java.util.concurrent.CopyOnWriteArrayList()

    private val queued = HashSet<String>()

    private val dependents = HashMap<String, DocumentSnapshot>()

    private val flagged get() = dependents.filterValues { it.getBoolean(ProfileSyncManager.DELETING) == true }.keys

    fun dependentsRead(docs: List<DocumentSnapshot>) = docs.forEach { dependents[it.id] = it }

    fun read(doc: DocumentSnapshot): DocumentReference {
        documents.read(doc)
        doc.data?.let { read[doc.reference.path] = doc.reference to it }
        return doc.reference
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
        val sent = paths.filter { it in read && personOf(it) !in skipped }
        guard.deletedMarks?.let { backup ->
            val deletedHere = tombstoned()
            val keep = sent.filterNot { requeued(it) || keysOf(it).any { key -> key in deletedHere } }
            backup.save(uid, keep.associateWith { read.getValue(it).second })?.let { keptFiles += it }
        }
        documents.deleting(paths)
        deleted += sent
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

    private fun removeKept(paths: Set<String>) {
        try {
            keptFiles.forEach { guard.deletedMarks?.remove(it, paths) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Dropping the written-back records from the kept copy failed", e)
        }
    }

    private suspend fun tombstoned(): Set<String> =
        pendingCleanups.getPendingRemoteCleanups().mapNotNullTo(HashSet()) { cleanup ->
            TOMBSTONE_COLLECTIONS[cleanup.kind]?.let { "${cleanup.targetUid ?: uid}/$it/${cleanup.loserId}" }
        }

    private fun keysOf(path: String): List<String> =
        documents.marksOf(listOf(path)).flatMap { (key, ids) -> ids.map { "${key.first}/${key.second}/$it" } }

    private fun requeued(path: String): Boolean =
        documents.marksOf(listOf(path)).any { (key, ids) -> ids.any { "${key.first}/${key.second}/$it" in queued } }

    private fun writeBack(db: FirebaseFirestore, paths: List<String>) {
        val batch = db.batch()
        paths.forEach { path -> read.getValue(path).let { (ref, data) -> batch.set(ref, data) } }
        val commit = batch.commit()
        guard.writeBacks.track(commit)
        commit.addOnSuccessListener(disk) { removeKept(paths.toSet()) }
        commit.addOnFailureListener(Runnable::run) { AppLog.w(TAG, "Writing back the deleted records failed", it) }
    }

    private companion object {
        fun personOf(path: String): String? = path.split('/').let { if (it.size == DEPENDENT_PARTS) it[DEPENDENT_ID] else it.getOrNull(1) }

        const val TAG = "SyncService"
        const val DEPENDENT_PARTS = 6
        const val DEPENDENT_ID = 3

        val TOMBSTONE_COLLECTIONS = mapOf(
            PendingRemoteCleanup.KIND_DELETE_QUICK_MARK to "quickMarks",
            PendingRemoteCleanup.KIND_DELETE_SYMPTOM_MARK to "symptomMarks",
            PendingRemoteCleanup.KIND_DELETE_DIARY_ENTRY to "diaryEntries",
            PendingRemoteCleanup.KIND_DELETE_MEDICATION_ENTRY to "medicationEntries",
            PendingRemoteCleanup.KIND_DELETE_MEDICATION_RECORD to "medicationRecords",
            PendingRemoteCleanup.KIND_DELETE_MEDICATION_TAKEN_LOG to "medicationTakenLogs",
        )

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
    private val commits: MutableSet<Task<*>> = ConcurrentHashMap.newKeySet()

    fun track(commit: Task<*>) {
        commits += commit
        commit.addOnCompleteListener(Runnable::run) { commits -= commit }
    }

    fun pending(): Boolean = commits.any { !it.isComplete }
}
