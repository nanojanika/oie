package ee.nano.sync

import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FirebaseFirestoreException
import dev.gitlive.firebase.firestore.Query
import dev.gitlive.firebase.firestore.QuerySnapshot
import dev.gitlive.firebase.firestore.Timestamp
import dev.gitlive.firebase.firestore.WriteBatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

internal class ListenerRegistration(private val job: Job) {
    fun remove() = job.cancel()
}

internal enum class MetadataChanges { INCLUDE }

private fun listenerScope(): CoroutineScope = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.Unconfined)

internal fun Query.addSnapshotListener(
    listener: (QuerySnapshot?, FirebaseFirestoreException?) -> Unit,
): ListenerRegistration = addSnapshotListener(includeMetadataChanges = false, listener)

private fun Query.addSnapshotListener(
    includeMetadataChanges: Boolean,
    listener: (QuerySnapshot?, FirebaseFirestoreException?) -> Unit,
): ListenerRegistration {
    val scope = listenerScope()
    val job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        snapshots(includeMetadataChanges)
            .catch { error ->
                val firestoreError = error as? FirebaseFirestoreException
                if (firestoreError != null) listener(null, firestoreError) else throw error
            }
            .collect { listener(it, null) }
    }
    job.invokeOnCompletion { scope.cancel() }
    return ListenerRegistration(job)
}

internal fun Query.addSnapshotListener(
    metadataChanges: MetadataChanges,
    listener: (QuerySnapshot?, FirebaseFirestoreException?) -> Unit,
): ListenerRegistration = addSnapshotListener(metadataChanges == MetadataChanges.INCLUDE, listener)

internal fun DocumentReference.addSnapshotListener(
    listener: (DocumentSnapshot?, FirebaseFirestoreException?) -> Unit,
): ListenerRegistration = addSnapshotListener(includeMetadataChanges = false, listener)

private fun DocumentReference.addSnapshotListener(
    includeMetadataChanges: Boolean,
    listener: (DocumentSnapshot?, FirebaseFirestoreException?) -> Unit,
): ListenerRegistration {
    val scope = listenerScope()
    val job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        snapshots(includeMetadataChanges)
            .catch { error ->
                val firestoreError = error as? FirebaseFirestoreException
                if (firestoreError != null) listener(null, firestoreError) else throw error
            }
            .collect { listener(it, null) }
    }
    job.invokeOnCompletion { scope.cancel() }
    return ListenerRegistration(job)
}

internal fun DocumentReference.addSnapshotListener(
    metadataChanges: MetadataChanges,
    listener: (DocumentSnapshot?, FirebaseFirestoreException?) -> Unit,
): ListenerRegistration = addSnapshotListener(metadataChanges == MetadataChanges.INCLUDE, listener)

internal suspend fun <T> T.await(): T = this

internal fun DocumentSnapshot.getString(field: String): String? = get<String?>(field)
internal fun DocumentSnapshot.getLong(field: String): Long? =
    runCatching { get<Long?>(field) }.getOrNull()
        ?: runCatching { get<Int?>(field)?.toLong() }.getOrNull()
        ?: runCatching { get<Double?>(field)?.toLong() }.getOrNull()
internal fun DocumentSnapshot.getBoolean(field: String): Boolean? = get<Boolean?>(field)

internal fun DocumentSnapshot.getTimestampMillis(field: String): Long? =
    runCatching { get<Timestamp?>(field)?.toEpochMilliseconds() }.getOrNull() ?: getLong(field)

internal fun Timestamp.toEpochMilliseconds(): Long = seconds * 1_000L + nanoseconds / 1_000_000L

internal suspend fun DocumentReference.update(field: String, value: Any?) {
    updateFields { field to value }
}

internal fun WriteBatch.update(reference: DocumentReference, field: String, value: Any?): WriteBatch =
    updateFields(reference) { field to value }
