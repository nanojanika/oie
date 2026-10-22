package ee.nano.sync

import com.google.firebase.Timestamp
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.GeoPoint
import ee.nano.util.AppLog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class DeletedMarksBackup(private val dir: File) {

    data class Batch(val uid: String, val docs: Map<String, Map<String, Any?>>)

    private val lock = Any()

    fun save(uid: String, docs: Map<String, Map<String, Any?>>): File? {
        val encoded = docs.mapNotNull { (path, data) ->
            try {
                path to encodeMap(data)
            } catch (e: IllegalArgumentException) {
                AppLog.w(TAG, "A deleted record holds a value that is not kept; left out", e)
                null
            }
        }.toMap()
        if (encoded.isEmpty()) return null
        val text = encodeBatch(uid, encoded)
        return synchronized(lock) {
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("The deleted records' directory could not be made")
            File(dir, "${nextIndex()}-${java.util.UUID.randomUUID()}$SUFFIX").also { write(it, text) }
        }
    }

    fun pending(): List<Pair<File, Batch>> = synchronized(lock) {
        files().mapNotNull { file -> readOrNull(file)?.let { file to it } }
    }

    fun remove(file: File, paths: Set<String>) {
        synchronized(lock) {
            val batch = if (paths.isNotEmpty() && file.exists()) readOrNull(file) else null
            if (batch == null || batch.docs.keys.none { it in paths }) return
            val left = batch.docs - paths
            try {
                if (left.isEmpty()) drop(file) else write(file, encodeBatch(batch.uid, left.mapValues { (_, d) -> encodeMap(d) }))
            } catch (e: IOException) {
                AppLog.w(TAG, "A deleted records file could not be rewritten", e)
            }
        }
    }

    fun drop(file: File) {
        synchronized(lock) { if (file.exists() && !file.delete()) AppLog.w(TAG, "A deleted records file could not be removed") }
    }

    fun clear(): Boolean = synchronized(lock) {
        val left = dir.listFiles().orEmpty().filterNot { it.deleteRecursively() }
        if (left.isNotEmpty()) AppLog.w(TAG, "${left.size} deleted records files could not be removed")
        left.isEmpty()
    }

    private fun files(): List<File> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(SUFFIX) }.orEmpty().sortedBy { indexOf(it) ?: Long.MAX_VALUE }

    private fun nextIndex(): Long = (files().mapNotNull(::indexOf).maxOrNull() ?: 0L) + 1

    private fun readOrNull(file: File): Batch? = try {
        decode(file.readText())
    } catch (e: IOException) {
        AppLog.w(TAG, "A deleted records file could not be read now; kept", e)
        null
    } catch (e: IllegalArgumentException) {
        AppLog.w(TAG, "A deleted records file could not be read; removed", e)
        file.delete()
        null
    }

    private fun write(file: File, text: String) {
        val tmp = File(dir, file.name + ".tmp")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            if (!tmp.renameTo(file)) throw IOException("A deleted records file could not be renamed into place")
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    companion object {
        private const val TAG = "DeletedMarksBackup"
        const val DIR_NAME = "account_deletion_records"
        private const val SUFFIX = ".json"
        private const val UID = "uid"
        private const val DOCS = "docs"

        private const val STRING = "s"
        private const val BOOLEAN = "b"
        private const val LONG = "l"
        private const val DOUBLE = "d"
        private const val TIMESTAMP = "t"
        private const val GEO_POINT = "g"
        private const val BLOB = "y"
        private const val LIST = "a"
        private const val MAP = "m"

        private fun indexOf(file: File): Long? = file.name.removeSuffix(SUFFIX).substringBefore('-').toLongOrNull()

        private fun encodeBatch(uid: String, docs: Map<String, JsonObject>): String =
            JsonObject(mapOf(UID to JsonPrimitive(uid), DOCS to JsonObject(docs))).toString()

        internal fun decode(text: String): Batch {
            val root = Json.parseToJsonElement(text).jsonObject
            val uid = root[UID]?.jsonPrimitive?.content
            require(!uid.isNullOrBlank()) { "No uid" }
            val docs = (root[DOCS] ?: throw IllegalArgumentException("No documents")).jsonObject.mapValues { (_, data) -> decodeMap(data) }
            return Batch(uid, docs)
        }

        private fun encodeMap(data: Map<String, Any?>): JsonObject = JsonObject(data.mapValues { (_, v) -> encode(v) })

        internal fun encode(value: Any?): JsonElement = when (value) {
            null -> JsonNull
            is String -> tagged(STRING, JsonPrimitive(value))
            is Boolean -> tagged(BOOLEAN, JsonPrimitive(value))
            is Long, is Int, is Short, is Byte -> tagged(LONG, JsonPrimitive((value as Number).toLong()))
            is Double, is Float -> tagged(DOUBLE, JsonPrimitive((value as Number).toDouble().toString()))
            is Timestamp -> tagged(TIMESTAMP, JsonArray(listOf(JsonPrimitive(value.seconds), JsonPrimitive(value.nanoseconds))))
            is GeoPoint -> tagged(GEO_POINT, JsonArray(listOf(JsonPrimitive(value.latitude.toString()), JsonPrimitive(value.longitude.toString()))))
            is Blob -> tagged(BLOB, JsonArray(value.toBytes().map { JsonPrimitive(it) }))
            is List<*> -> tagged(LIST, JsonArray(value.map(::encode)))
            is Map<*, *> -> tagged(MAP, JsonObject(value.entries.associate { (k, v) -> stringKey(k) to encode(v) }))
            else -> throw IllegalArgumentException("A value of type ${value.javaClass.simpleName} is not kept")
        }

        private fun tagged(tag: String, value: JsonElement) = JsonObject(mapOf(tag to value))

        private fun stringKey(key: Any?): String = key as? String ?: throw IllegalArgumentException("A map key that is no string")

        private fun decodeBinary(tag: String, value: JsonElement): Any {
            val parts = value.jsonArray
            if (tag == BLOB) return Blob.fromBytes(parts.map { it.jsonPrimitive.int.toByte() }.toByteArray())
            require(parts.size == 2) { "Not a geo point" }
            return GeoPoint(parts[0].jsonPrimitive.content.toDouble(), parts[1].jsonPrimitive.content.toDouble())
        }

        private fun decodeMap(element: JsonElement): Map<String, Any?> = element.jsonObject.mapValues { (_, v) -> decodeValue(v) }

        internal fun decodeValue(element: JsonElement): Any? {
            if (element is JsonNull) return null
            val (tag, value) = element.jsonObject.entries.singleOrNull() ?: throw IllegalArgumentException("Not a tagged value")
            return when (tag) {
                STRING -> value.jsonPrimitive.content
                BOOLEAN -> value.jsonPrimitive.boolean
                LONG -> value.jsonPrimitive.long
                DOUBLE -> value.jsonPrimitive.content.toDouble()
                TIMESTAMP -> value.jsonArray.let {
                    require(it.size == 2) { "Not a timestamp" }
                    Timestamp(it[0].jsonPrimitive.long, it[1].jsonPrimitive.long.toInt())
                }
                GEO_POINT, BLOB -> decodeBinary(tag, value)
                LIST -> value.jsonArray.map(::decodeValue)
                MAP -> decodeMap(value)
                else -> throw IllegalArgumentException("Unknown tag $tag")
            }
        }
    }
}
