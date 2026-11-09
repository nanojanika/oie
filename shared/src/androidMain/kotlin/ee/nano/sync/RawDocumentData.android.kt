package ee.nano.sync

import com.google.firebase.Timestamp
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.GeoPoint
import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.Transaction
import dev.gitlive.firebase.firestore.WriteBatch
import dev.gitlive.firebase.firestore.android

internal actual fun DocumentSnapshot.rawData(): RawDocumentData? = android.data?.let(::RawDocumentData)

internal actual fun WriteBatch.setRaw(ref: DocumentReference, data: RawDocumentData) {
    android.set(ref.android, data.native)
}

internal actual fun Transaction.setRaw(ref: DocumentReference, data: RawDocumentData) {
    android.set(ref.android, data.native)
}

internal actual fun RawDocumentData.kept(): Map<String, Any?> {
    val data = native as? Map<*, *> ?: throw IllegalArgumentException("Not a document's data")
    return keptMap(data, strict = true)
}

internal actual fun RawDocumentData.readable(): Map<String, Any?> = (native as? Map<*, *>)?.let { keptMap(it, strict = false) }.orEmpty()

private fun keptMap(data: Map<*, *>, strict: Boolean): Map<String, Any?> = buildMap {
    data.forEach { (k, v) ->
        val key = k as? String
        if (key == null) {
            require(!strict) { "A map key that is no string" }
            return@forEach
        }
        put(key, keptValue(v, strict))
    }
}

private fun keptValue(value: Any?, strict: Boolean): Any? = when (value) {
    null, is String, is Boolean -> value
    is Long, is Int, is Short, is Byte -> (value as Number).toLong()
    is Double, is Float -> (value as Number).toDouble()
    is Timestamp -> KeptTimestamp(value.seconds, value.nanoseconds)
    is GeoPoint -> KeptGeoPoint(value.latitude, value.longitude)
    is Blob -> KeptBlob(value.toBytes())
    is List<*> -> value.map { keptValue(it, strict) }
    is Map<*, *> -> keptMap(value, strict)
    else -> {
        require(!strict) { "A value of type ${value.javaClass.simpleName} is not kept" }
        null
    }
}

internal actual fun rawDocumentDataOf(kept: Map<String, Any?>): RawDocumentData = RawDocumentData(nativeMap(kept))

private fun nativeMap(kept: Map<*, *>): Map<String, Any?> = kept.entries.associate { (k, v) -> k as String to nativeValue(v) }

private fun nativeValue(value: Any?): Any? = when (value) {
    is KeptTimestamp -> Timestamp(value.seconds, value.nanoseconds)
    is KeptGeoPoint -> GeoPoint(value.latitude, value.longitude)
    is KeptBlob -> Blob.fromBytes(value.bytes)
    is List<*> -> value.map(::nativeValue)
    is Map<*, *> -> nativeMap(value)
    else -> value
}
