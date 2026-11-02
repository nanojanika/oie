package ee.nano.sync

import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.Transaction
import dev.gitlive.firebase.firestore.WriteBatch

internal class RawDocumentData(val native: Any)

internal expect fun DocumentSnapshot.rawData(): RawDocumentData?

internal expect fun WriteBatch.setRaw(ref: DocumentReference, data: RawDocumentData)

internal expect fun Transaction.setRaw(ref: DocumentReference, data: RawDocumentData)

internal expect fun RawDocumentData.kept(): Map<String, Any?>

internal expect fun RawDocumentData.readable(): Map<String, Any?>

internal expect fun rawDocumentDataOf(kept: Map<String, Any?>): RawDocumentData

internal data class KeptTimestamp(val seconds: Long, val nanoseconds: Int)

internal data class KeptGeoPoint(val latitude: Double, val longitude: Double)

internal class KeptBlob(val bytes: ByteArray) {
    override fun equals(other: Any?): Boolean = other is KeptBlob && bytes.contentEquals(other.bytes)
    override fun hashCode(): Int = bytes.contentHashCode()
    override fun toString(): String = "KeptBlob(${bytes.size} bytes)"
}
