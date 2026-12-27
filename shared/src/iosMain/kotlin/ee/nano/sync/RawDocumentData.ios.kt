@file:OptIn(ExperimentalForeignApi::class)
@file:Suppress("TooManyFunctions")

package ee.nano.sync

import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.NativeGeoPoint
import dev.gitlive.firebase.firestore.NativeTimestamp
import dev.gitlive.firebase.firestore.Transaction
import dev.gitlive.firebase.firestore.WriteBatch
import dev.gitlive.firebase.firestore.ios
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSNull
import platform.Foundation.NSNumber
import platform.Foundation.create
import platform.Foundation.numberWithBool
import platform.Foundation.numberWithDouble
import platform.Foundation.numberWithLongLong
import platform.posix.memcpy

internal actual fun DocumentSnapshot.rawData(): RawDocumentData? = ios.data()?.let(::RawDocumentData)

internal actual fun WriteBatch.setRaw(ref: DocumentReference, data: RawDocumentData) {
    @Suppress("UNCHECKED_CAST")
    ios.setData(data.native as Map<Any?, *>, ref.ios, false)
}

internal actual fun Transaction.setRaw(ref: DocumentReference, data: RawDocumentData) {
    @Suppress("UNCHECKED_CAST")
    ios.setData(data.native as Map<Any?, *>, ref.ios, false)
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
    null, is NSNull -> null
    is String -> value
    is NSNumber -> when (value.typeCode()) {
        "c", "B" -> value.boolValue
        "d", "f" -> value.doubleValue
        else -> value.longLongValue
    }
    is NativeTimestamp -> KeptTimestamp(value.seconds, value.nanoseconds)
    is NativeGeoPoint -> KeptGeoPoint(value.latitude, value.longitude)
    is NSData -> KeptBlob(value.toByteArray())
    is List<*> -> value.map { keptValue(it, strict) }
    is Map<*, *> -> keptMap(value, strict)
    else -> {
        require(!strict) { "A value of type ${value::class.simpleName} is not kept" }
        null
    }
}

private fun NSNumber.typeCode(): String? {
    val type: CPointer<ByteVar>? = objCType
    return type?.toKString()
}

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val out = ByteArray(size)
    if (size > 0) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}

internal actual fun rawDocumentDataOf(kept: Map<String, Any?>): RawDocumentData = RawDocumentData(nativeMap(kept))

private fun nativeMap(kept: Map<*, *>): Map<Any?, Any?> = kept.entries.associate { (k, v) -> k to nativeValue(v) }

private fun nativeValue(value: Any?): Any? = when (value) {
    null -> NSNull.`null`()
    is Boolean -> NSNumber.numberWithBool(value)
    is Long -> NSNumber.numberWithLongLong(value)
    is Double -> NSNumber.numberWithDouble(value)
    is KeptTimestamp -> NativeTimestamp(value.seconds, value.nanoseconds)
    is KeptGeoPoint -> NativeGeoPoint(value.latitude, value.longitude)
    is KeptBlob -> value.bytes.toNSData()
    is List<*> -> value.map(::nativeValue)
    is Map<*, *> -> nativeMap(value)
    else -> value
}

@OptIn(BetaInteropApi::class)
private fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }
