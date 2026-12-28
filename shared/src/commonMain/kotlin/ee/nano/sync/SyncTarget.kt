package ee.nano.sync

import dev.gitlive.firebase.firestore.CollectionReference
import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.Source
import ee.nano.data.remote.getBoolean
import ee.nano.data.remote.childMessageToFirestore
import ee.nano.data.remote.FirestoreFields as F
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

sealed class SyncTarget {
    data object Self : SyncTarget()
    data class Child(val uid: String) : SyncTarget()
    data class Dependent(val id: String) : SyncTarget()

    fun logLabel(): String = when (this) {
        Self -> "self"
        is Child -> "child:$uid"
        is Dependent -> "dependent:$id"
    }
}

internal val MARK_COLLECTIONS = listOf(
    "symptomMarks", "diaryEntries", "medicationEntries", "medicationRecords", "medicationTakenLogs"
)

internal const val RETIRED_MARK_COLLECTION = "quickMarks"

internal suspend fun retiredMarkRefs(marksRoot: DocumentReference): List<DocumentReference> =
    marksRoot.collection(RETIRED_MARK_COLLECTION).serverDocs().map { it.reference }

internal val DELETE_BATCH_TIMEOUT = 30.seconds

internal suspend fun deleteInBatches(
    db: FirebaseFirestore,
    refs: List<DocumentReference>,
    beforeCommit: suspend (List<DocumentReference>) -> Unit = {},
) {
    refs.chunked(MAX_BATCH_WRITES).forEach { chunk ->
        beforeCommit(chunk)
        val batch = db.batch()
        chunk.forEach { batch.delete(it) }
        withTimeoutOrNull(DELETE_BATCH_TIMEOUT) {
            batch.commit().await()
            true
        }
            ?: throw IOException("Delete batch timed out")
    }
}

internal suspend fun CollectionReference.serverDocs(): List<DocumentSnapshot> = get(Source.SERVER).await().documents

internal const val MAX_BATCH_WRITES = 500

internal class BatchGroup(val deletes: List<DocumentReference>, val message: Pair<DocumentReference, Map<String, Any>>? = null) {
    val size: Int get() = deletes.size + if (message == null) 0 else 1
}

internal fun linkDeletionGroups(
    db: FirebaseFirestore,
    uid: String,
    children: List<DocumentSnapshot>,
    parents: List<DocumentSnapshot>
): MutableList<BatchGroup> {
    val users = db.collection("users")
    val groups = children.mapTo(mutableListOf()) {
        val child = users.document(it.id)
        val deletes = listOf(it.reference, child.collection("linkedParents").document(uid))
        if (it.getBoolean(F.IS_INACTIVE) == true) BatchGroup(deletes)
        else BatchGroup(deletes, child.collection("messages").document("removal_$uid") to childMessageToFirestore("removal"))
    }
    parents.mapTo(groups) { BatchGroup(listOf(it.reference, users.document(it.id).collection("linkedChildren").document(uid))) }
    return groups
}

internal suspend fun deleteGroupsInBatches(db: FirebaseFirestore, groups: List<BatchGroup>) {
    val (told, plain) = groups.partition { it.message != null }
    told.forEach { commitToldGroup(db, it) }
    chunkGroups(plain).forEach { commitGroups(db, it, withMessages = false) }
}

private suspend fun commitToldGroup(db: FirebaseFirestore, group: BatchGroup) {
    try {
        commitGroups(db, listOf(group), withMessages = true)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (!e.isPermissionDenied()) throw e
        AppLog.w(BATCH_TAG, "A removal message was refused; deleting the child's links without it", e) {
            group.message?.first?.path.orEmpty()
        }
        commitGroups(db, listOf(group), withMessages = false)
    }
}

internal fun chunkGroups(groups: List<BatchGroup>, limit: Int = MAX_BATCH_WRITES): List<List<BatchGroup>> {
    val chunks = mutableListOf<MutableList<BatchGroup>>()
    var writes = 0
    groups.forEach { group ->
        if (chunks.isEmpty() || writes + group.size > limit) {
            chunks += mutableListOf<BatchGroup>()
            writes = 0
        }
        chunks.last() += group
        writes += group.size
    }
    return chunks
}

private suspend fun commitGroups(db: FirebaseFirestore, chunk: List<BatchGroup>, withMessages: Boolean) {
    val batch = db.batch()
    chunk.forEach { group ->
        group.deletes.forEach { batch.delete(it) }
        if (withMessages) group.message?.let { (ref, data) -> batch.set(ref, data) }
    }
    withTimeoutOrNull(DELETE_BATCH_TIMEOUT) {
        batch.commit().await()
        true
    } ?: throw IOException("Delete batch timed out")
}

internal inline fun <T> Mutex.runIfFree(refused: T, block: () -> T): T {
    if (!tryLock()) return refused
    try {
        return block()
    } finally {
        unlock()
    }
}

internal suspend fun ILocalDataWipe.clearAllUserDataRetrying(): Boolean {
    repeat(LOCAL_WIPE_ATTEMPTS) { attempt ->
        if (attempt > 0) delay(LOCAL_WIPE_RETRY_DELAY)
        try {
            clearAllUserData()
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(BATCH_TAG, "Local wipe after the account deletion failed (attempt ${attempt + 1})", e)
        }
    }
    return false
}

private const val LOCAL_WIPE_ATTEMPTS = 2
private val LOCAL_WIPE_RETRY_DELAY = 500.milliseconds
private const val BATCH_TAG = "SyncTarget"
