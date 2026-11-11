package ee.nano.sync

import ee.nano.data.remote.getBoolean
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.io.files.Path

class DeletedMarksWriteBack(
    private val backup: DeletedMarksBackup?,
    private val guard: AccountDeletionGuard,
    private val writer: MissingMarksWriter,
    private val toListAgain: () -> Set<String>,
) {
    suspend fun run(uid: String, stillSignedIn: () -> Boolean) {
        val kept = backup ?: return
        val deletions = guard.since()
        for ((file, batch) in kept.pending()) {
            if (batch.uid != uid) {
                AppLog.w(TAG, "Deleted records kept for another account; dropped unwritten")
                kept.drop(file)
            } else if (!writeBack(kept, file, batch, deletions, stillSignedIn)) {
                break
            }
        }
    }

    private suspend fun writeBack(
        kept: DeletedMarksBackup,
        file: Path,
        batch: DeletedMarksBackup.Batch,
        deletions: AccountDeletionGuard.Since,
        stillSignedIn: () -> Boolean,
    ): Boolean {
        for (chunk in batch.docs.entries.chunked(CHUNK)) {
            val docs = chunk.associate { it.key to it.value }
            val goes = stillSignedIn() && !guard.accountDeleted && kept.has(file)
            val outcome = if (goes) write(deletions, batch.uid, docs) else null
            if (outcome == null || outcome.accountGone) return false
            val waiting = toListAgain()
            val stay = outcome.unlisted.filterTo(HashSet()) { dependentOf(it) in waiting }
            AppLog.i(TAG) { "Wrote back ${outcome.created} of ${docs.size} deleted records a failed account deletion kept" }
            kept.remove(file, docs.keys - stay)
        }
        return true
    }

    private suspend fun write(deletions: AccountDeletionGuard.Since, uid: String, docs: Map<String, Map<String, Any?>>): WriteBackOutcome? {
        val outcome = try {
            deletions.writeIfClear { writer.createMissing(uid, docs) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Writing back the deleted records failed; tried again at the next start", e)
            null
        }
        if (outcome?.accountGone == true) AppLog.w(TAG, "The account's profile is gone; nothing written back")
        return outcome
    }

    companion object {
        private const val TAG = "DeletedMarksWriteBack"

        private const val CHUNK = 10

        internal fun dependentOf(path: String): String? =
            path.split('/').takeIf { it.size == DEPENDENT_PARTS && it[2] == "dependents" }?.get(DEPENDENT_ID)

        private const val DEPENDENT_PARTS = 6
        private const val DEPENDENT_ID = 3
    }
}

data class WriteBackOutcome(
    val created: Int,
    val unlisted: Set<String> = emptySet(),
    val accountGone: Boolean = false,
)

fun interface MissingMarksWriter {
    suspend fun createMissing(uid: String, docs: Map<String, Map<String, Any?>>): WriteBackOutcome
}

class FirestoreMissingMarksWriter(private val firebase: IFirebaseProvider) : MissingMarksWriter {
    override suspend fun createMissing(uid: String, docs: Map<String, Map<String, Any?>>): WriteBackOutcome {
        val db = firebase.firestore
        val user = db.collection("users").document(uid)
        return db.runTransaction {
            if (!get(user.collection("profile").document("data")).exists) return@runTransaction WriteBackOutcome(0, accountGone = true)
            val listed = docs.keys.mapNotNullTo(HashSet(), DeletedMarksWriteBack::dependentOf).associateWith { id ->
                get(user.collection("dependents").document(id)).let { it.exists && it.getBoolean(ProfileSyncManager.DELETING) != true }
            }
            val (writable, unlisted) = docs.keys.partition { path -> DeletedMarksWriteBack.dependentOf(path)?.let(listed::getValue) ?: true }
            val missing = writable.filterNot { get(db.document(it)).exists }
            missing.forEach { setRaw(db.document(it), rawDocumentDataOf(docs.getValue(it))) }
            WriteBackOutcome(missing.size, unlisted.toSet())
        }
    }
}
