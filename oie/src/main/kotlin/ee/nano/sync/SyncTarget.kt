package ee.nano.sync

import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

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
    "quickMarks", "symptomMarks", "diaryEntries", "medicationEntries", "medicationRecords", "medicationTakenLogs"
)

internal const val DELETE_BATCH_TIMEOUT_MS = 30_000L

internal suspend fun deleteInBatches(db: FirebaseFirestore, refs: List<DocumentReference>) {
    refs.chunked(500).forEach { chunk ->
        val batch = db.batch()
        chunk.forEach { batch.delete(it) }
        withTimeoutOrNull(DELETE_BATCH_TIMEOUT_MS) { batch.commit().await(); true }
            ?: throw IOException("Delete batch timed out")
    }
}

internal suspend fun CollectionReference.serverDocs(): List<DocumentSnapshot> = get(Source.SERVER).await().documents
