package ee.nano.sync

import ee.nano.data.local.NoBackupDirectory
import ee.nano.data.local.writeFileAtomically
import ee.nano.util.AppLog
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.random.Random

@Suppress("TooManyFunctions")
class DeletedMarksBackup(private val dir: String) {

    constructor(directory: NoBackupDirectory) : this(directory.file(DIR_NAME))

    data class Batch(val uid: String, val docs: Map<String, Map<String, Any?>>)

    private val folder = Path(dir)
    private val lock = SynchronizedObject()

    fun save(uid: String, docs: Map<String, Map<String, Any?>>): Path? {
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
            makeFolder()
            Path(folder, "${nextIndex()}-${Random.nextLong().toULong().toString(RADIX)}$SUFFIX").also { write(it, text) }
        }
    }

    fun pending(): List<Pair<Path, Batch>> = synchronized(lock) {
        files().mapNotNull { file -> readOrNull(file)?.let { file to it } }
    }

    fun remove(file: Path, paths: Set<String>) {
        synchronized(lock) {
            val batch = if (paths.isNotEmpty() && SystemFileSystem.exists(file)) readOrNull(file) else null
            if (batch == null || batch.docs.keys.none { it in paths }) return
            val left = batch.docs - paths
            try {
                if (left.isEmpty()) drop(file) else write(file, encodeBatch(batch.uid, left.mapValues { (_, d) -> encodeMap(d) }))
            } catch (e: IOException) {
                AppLog.w(TAG, "A deleted records file could not be rewritten", e)
            }
        }
    }

    fun has(file: Path): Boolean = synchronized(lock) { SystemFileSystem.exists(file) }

    fun drop(file: Path) {
        synchronized(lock) {
            try {
                SystemFileSystem.delete(file, mustExist = false)
            } catch (e: IOException) {
                AppLog.w(TAG, "A deleted records file could not be removed", e)
            }
        }
    }

    fun clear(): Boolean = synchronized(lock) {
        val all = entries() ?: return@synchronized false
        val left = all.filterNot(::deleteRecursively)
        if (left.isNotEmpty()) AppLog.w(TAG, "${left.size} deleted records files could not be removed")
        left.isEmpty()
    }

    private fun makeFolder() {
        val metadata = SystemFileSystem.metadataOrNull(folder)
        if (metadata?.isDirectory == true) return
        if (metadata != null) throw IOException("The deleted records' directory could not be made")
        SystemFileSystem.createDirectories(folder)
    }

    private fun entries(): List<Path>? = try {
        if (SystemFileSystem.metadataOrNull(folder)?.isDirectory == true) SystemFileSystem.list(folder).toList() else emptyList()
    } catch (e: IOException) {
        AppLog.w(TAG, "The deleted records' directory could not be listed now", e)
        null
    }

    private fun files(): List<Path> =
        entries().orEmpty().filter { it.name.endsWith(SUFFIX) && SystemFileSystem.metadataOrNull(it)?.isRegularFile == true }
            .sortedBy { indexOf(it) ?: Long.MAX_VALUE }

    private fun nextIndex(): Long = (files().mapNotNull(::indexOf).maxOrNull() ?: 0L) + 1

    private fun readOrNull(file: Path): Batch? {
        val text = try {
            SystemFileSystem.source(file).buffered().use { it.readString() }
        } catch (e: IOException) {
            AppLog.w(TAG, "A deleted records file could not be read now; kept", e)
            return null
        }
        return try {
            decode(text)
        } catch (e: IllegalArgumentException) {
            AppLog.w(TAG, "A deleted records file could not be read; removed", e)
            deleteRecursively(file)
            null
        }
    }

    private fun write(file: Path, text: String) = writeFileAtomically(file.toString(), text.encodeToByteArray())

    private fun deleteRecursively(target: Path): Boolean = try {
        if (SystemFileSystem.metadataOrNull(target)?.isDirectory == true) SystemFileSystem.list(target).forEach(::deleteRecursively)
        SystemFileSystem.delete(target, mustExist = false)
        true
    } catch (e: IOException) {
        false
    }

    companion object {
        private const val TAG = "DeletedMarksBackup"
        const val DIR_NAME = "account_deletion_records"
        private const val SUFFIX = ".json"
        private const val UID = "uid"
        private const val DOCS = "docs"
        private const val RADIX = 16

        private const val MIN_SECONDS = -62_135_596_800L
        private const val MAX_SECONDS = 253_402_300_799L
        private const val NANOS_PER_SECOND = 1_000_000_000L
        private const val MAX_LATITUDE = 90.0
        private const val MAX_LONGITUDE = 180.0

        private const val STRING = "s"
        private const val BOOLEAN = "b"
        private const val LONG = "l"
        private const val DOUBLE = "d"
        private const val TIMESTAMP = "t"
        private const val GEO_POINT = "g"
        private const val BLOB = "y"
        private const val LIST = "a"
        private const val MAP = "m"

        private fun indexOf(file: Path): Long? = file.name.removeSuffix(SUFFIX).substringBefore('-').toLongOrNull()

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
            is KeptTimestamp -> tagged(TIMESTAMP, JsonArray(listOf(JsonPrimitive(value.seconds), JsonPrimitive(value.nanoseconds))))
            is KeptGeoPoint -> tagged(GEO_POINT, JsonArray(listOf(JsonPrimitive(value.latitude.toString()), JsonPrimitive(value.longitude.toString()))))
            is KeptBlob -> tagged(BLOB, JsonArray(value.bytes.map { JsonPrimitive(it) }))
            is List<*> -> tagged(LIST, JsonArray(value.map(::encode)))
            is Map<*, *> -> tagged(MAP, JsonObject(value.entries.associate { (k, v) -> stringKey(k) to encode(v) }))
            else -> throw IllegalArgumentException("A value of type ${value::class.simpleName} is not kept")
        }

        private fun tagged(tag: String, value: JsonElement) = JsonObject(mapOf(tag to value))

        private fun stringKey(key: Any?): String = key as? String ?: throw IllegalArgumentException("A map key that is no string")

        private fun decodeTimestamp(value: JsonElement): KeptTimestamp {
            val parts = value.jsonArray
            require(parts.size == 2) { "Not a timestamp" }
            val seconds = parts[0].jsonPrimitive.long
            val nanos = parts[1].jsonPrimitive.long
            require(seconds in MIN_SECONDS..MAX_SECONDS && nanos in 0 until NANOS_PER_SECOND) { "Not a timestamp" }
            return KeptTimestamp(seconds, nanos.toInt())
        }

        private fun decodeBinary(tag: String, value: JsonElement): Any {
            val parts = value.jsonArray
            if (tag == BLOB) return KeptBlob(parts.map { it.jsonPrimitive.int.toByte() }.toByteArray())
            require(parts.size == 2) { "Not a geo point" }
            val latitude = parts[0].jsonPrimitive.content.toDouble()
            val longitude = parts[1].jsonPrimitive.content.toDouble()
            require(latitude in -MAX_LATITUDE..MAX_LATITUDE && longitude in -MAX_LONGITUDE..MAX_LONGITUDE) { "Not a geo point" }
            return KeptGeoPoint(latitude, longitude)
        }

        private fun decodeMap(element: JsonElement): Map<String, Any?> = element.jsonObject.mapValues { (_, v) -> decodeValue(v) }

        internal fun decodeValue(element: JsonElement): Any? {
            if (element is JsonNull) return null
            val (tag, value) = element.jsonObject.entries.singleOrNull() ?: throw IllegalArgumentException("Not a tagged value")
            return when (tag) {
                STRING -> value.jsonPrimitive.content
                BOOLEAN -> requireNotNull(value.jsonPrimitive.booleanOrNull) { "Not a boolean" }
                LONG -> value.jsonPrimitive.long
                DOUBLE -> value.jsonPrimitive.content.toDouble()
                TIMESTAMP -> decodeTimestamp(value)
                GEO_POINT, BLOB -> decodeBinary(tag, value)
                LIST -> value.jsonArray.map(::decodeValue)
                MAP -> decodeMap(value)
                else -> throw IllegalArgumentException("Unknown tag $tag")
            }
        }
    }
}
