package ee.nano.sync

import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FirebaseFirestore
import ee.nano.data.remote.getBoolean
import ee.nano.data.remote.getLong
import ee.nano.data.remote.getString
import ee.nano.data.remote.FirestoreFields
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.domain.sync.SyncedCollection.DIARY_ENTRIES
import ee.nano.domain.sync.SyncedCollection.MEDICATION_ENTRIES
import ee.nano.domain.sync.SyncedCollection.MEDICATION_RECORDS
import ee.nano.domain.sync.SyncedCollection.MEDICATION_TAKEN_LOGS
import ee.nano.domain.sync.SyncedCollection.QUICK_MARKS
import ee.nano.domain.sync.SyncedCollection.SYMPTOM_MARKS
import ee.nano.util.AppLog
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path

@Suppress("LongParameterList", "TooManyFunctions")
internal class FailedDeletionResend(
    private val uid: String,
    private val guard: AccountDeletionGuard,
    private val outbox: IOutboxRepository,
    private val profileStore: ISyncProfileStore,
    private val scope: CoroutineScope,
    private val pendingCleanups: IPendingCleanupRepository,
    private val disk: CoroutineDispatcher,
) {
    private val documents = guard.deletedDocuments

    private val read = HashMap<String, Pair<DocumentReference, RawDocumentData>>()

    private val deleted = LinkedHashSet<String>()

    private val keptFiles = mutableListOf<Path>()
    private val keptLock = SynchronizedObject()

    private val queued = HashSet<String>()

    private val dependents = HashMap<String, DocumentSnapshot>()

    private val dependentsBeingDeleted get() = dependents.filterValues { it.getBoolean(ProfileSyncManager.DELETING) == true }.keys

    fun dependentsRead(docs: List<DocumentSnapshot>) = docs.forEach { dependents[it.id] = it }

    fun read(doc: DocumentSnapshot): DocumentReference {
        val ref = doc.reference
        documents.read(ref.path) { doc.getLong(FirestoreFields.ID) }
        doc.rawData()?.let { read[ref.path] = ref to it }
        return ref
    }

    suspend fun beforeMarksCommit(batch: List<DocumentReference>) {
        val paths = batch.map { it.path }
        val skipped = dependentsBeingDeleted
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
            backup.save(uid, keep.mapNotNull { path -> keptOrNull(path)?.let { path to it } }.toMap())
                ?.let { file -> synchronized(keptLock) { keptFiles += file } }
        }
        documents.deleting(paths)
        deleted += sent
    }

    private fun keptOrNull(path: String): Map<String, Any?>? = try {
        read.getValue(path).second.kept()
    } catch (e: IllegalArgumentException) {
        AppLog.w(TAG, "A deleted record holds a value that is not kept; left out", e)
        null
    }

    fun beforeDependentsCommit(batch: List<DocumentReference>) {
        val ids = batch.mapTo(HashSet()) { it.id } - dependentsBeingDeleted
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
        val backup = guard.deletedMarks ?: return
        try {
            synchronized(keptLock) { keptFiles.toList() }.forEach { backup.remove(it, paths) }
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
        paths.forEach { path -> read.getValue(path).let { (ref, data) -> batch.setRaw(ref, data) } }
        val commit = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                batch.commit()
                documents.forget(paths)
                withContext(disk) { removeKept(paths.toSet()) }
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

        val TOMBSTONE_COLLECTIONS = mapOf(
            PendingRemoteCleanup.KIND_DELETE_QUICK_MARK to "quickMarks",
            PendingRemoteCleanup.KIND_DELETE_SYMPTOM_MARK to "symptomMarks",
            PendingRemoteCleanup.KIND_DELETE_DIARY_ENTRY to "diaryEntries",
            PendingRemoteCleanup.KIND_DELETE_MEDICATION_ENTRY to "medicationEntries",
            PendingRemoteCleanup.KIND_DELETE_MEDICATION_RECORD to "medicationRecords",
            PendingRemoteCleanup.KIND_DELETE_MEDICATION_TAKEN_LOG to "medicationTakenLogs",
        )

        val COLLECTIONS = mapOf(
            "quickMarks" to QUICK_MARKS,
            "symptomMarks" to SYMPTOM_MARKS,
            "diaryEntries" to DIARY_ENTRIES,
            "medicationEntries" to MEDICATION_ENTRIES,
            "medicationRecords" to MEDICATION_RECORDS,
            "medicationTakenLogs" to MEDICATION_TAKEN_LOGS,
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
