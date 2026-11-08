@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package ee.nano.sync

import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.WriteBatch
import dev.gitlive.firebase.firestore.ios

internal actual fun DocumentSnapshot.rawData(): RawDocumentData? = ios.data()?.let(::RawDocumentData)

internal actual fun WriteBatch.setRaw(ref: DocumentReference, data: RawDocumentData) {
    @Suppress("UNCHECKED_CAST")
    ios.setData(data.native as Map<Any?, *>, ref.ios, false)
}
