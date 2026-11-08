package ee.nano.sync

import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.WriteBatch

internal class RawDocumentData(val native: Any)

internal expect fun DocumentSnapshot.rawData(): RawDocumentData?

internal expect fun WriteBatch.setRaw(ref: DocumentReference, data: RawDocumentData)
