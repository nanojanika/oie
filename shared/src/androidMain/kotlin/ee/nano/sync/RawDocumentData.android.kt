package ee.nano.sync

import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.WriteBatch
import dev.gitlive.firebase.firestore.android

internal actual fun DocumentSnapshot.rawData(): RawDocumentData? = android.data?.let(::RawDocumentData)

internal actual fun WriteBatch.setRaw(ref: DocumentReference, data: RawDocumentData) {
    android.set(ref.android, data.native)
}
