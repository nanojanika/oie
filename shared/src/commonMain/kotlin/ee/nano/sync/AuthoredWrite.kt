package ee.nano.sync

import dev.gitlive.firebase.firestore.DocumentReference
import ee.nano.data.remote.FirestoreFields

internal suspend fun DocumentReference.setKeepingForeignAuthor(data: Map<String, Any?>, writerUid: String) {
    val author = data[FirestoreFields.AUTHOR_UID]
    if (author == null || author == writerUid) {
        set(data).await()
    } else {
        set(data - FirestoreFields.AUTHOR_UID, merge = true).await()
    }
}
