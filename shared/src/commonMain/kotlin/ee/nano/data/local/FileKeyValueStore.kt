package ee.nano.data.local

import ee.nano.util.AppLog
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

class LegacyKeyValues(val store: KeyValueStore, val adopt: Boolean)

@Suppress("TooManyFunctions")
class FileKeyValueStore(private val path: String, private val legacy: LegacyKeyValues? = null) : KeyValueStore {

    private val lock = SynchronizedObject()
    private var loaded: MutableMap<String, Any>? = null

    private fun current(): MutableMap<String, Any>? = loaded ?: load()?.also { loaded = it }

    override fun getString(key: String, default: String?): String? = read(key, default, "String") { it as? String }

    override fun getInt(key: String, default: Int): Int = read(key, default, "Int") { it as? Int }

    override fun getLong(key: String, default: Long): Long = read(key, default, "Long") { (it as? Long) ?: (it as? Int)?.toLong() }

    override fun getBoolean(key: String, default: Boolean): Boolean = read(key, default, "Boolean") { it as? Boolean }

    override fun getStringSet(key: String, default: Set<String>?): Set<String>? =
        read(key, default, "Set<String>") { value -> (value as? Set<*>)?.mapTo(LinkedHashSet()) { it as String } }

    override fun contains(key: String): Boolean = synchronized(lock) { current()?.containsKey(key) == true }

    override fun all(): Map<String, Any?> =
        synchronized(lock) { current().orEmpty().mapValuesTo(LinkedHashMap()) { (_, v) -> copyOf(v) } }

    override fun edit(block: KeyValueEditor.() -> Unit) {
        try {
            commitEdit(block)
        } catch (e: IOException) {
            AppLog.w(TAG, "A value could not be written to its file", e)
        }
    }

    override fun commitEdit(block: KeyValueEditor.() -> Unit) {
        val editor = Editor()
        editor.block()
        synchronized(lock) {
            val values = current() ?: throw IOException("The values' file could not be read, so it is not overwritten")
            editor.applyTo(values)
            write(values)
        }
    }

    private inline fun <T> read(key: String, default: T, type: String, cast: (Any) -> T?): T = synchronized(lock) {
        val value = current()?.get(key) ?: return@synchronized default
        cast(value) ?: throw ClassCastException("The stored value of '$key' is not $type")
    }

    private fun load(): MutableMap<String, Any>? {
        val file = Path(path)
        if (!SystemFileSystem.exists(file)) return adoptLegacy()
        dropLegacy()
        return readFile(file)
    }

    private fun adoptLegacy(): MutableMap<String, Any> {
        val adopted = if (legacy?.adopt == true) readLegacy(legacy.store) else LinkedHashMap()
        if (adopted == null) return LinkedHashMap()
        try {
            write(adopted)
            dropLegacy()
        } catch (e: IOException) {
            AppLog.w(TAG, "The adopted values could not be written to their file", e)
        }
        return adopted
    }

    private fun readLegacy(store: KeyValueStore): MutableMap<String, Any>? {
        val all = try {
            store.all()
        } catch (e: Exception) {
            AppLog.w(TAG, "The old store could not be read", e)
            return null
        }
        val values = LinkedHashMap<String, Any>()
        for ((key, value) in all) {
            val kept = value?.takeIf(::isKeyValueType)
            if (kept != null) values[key] = copyOf(kept) else AppLog.w(TAG, "An old value of no key-value type is skipped")
        }
        return values
    }

    private fun dropLegacy() {
        val store = legacy?.store ?: return
        try {
            if (store.all().isNotEmpty()) store.edit { clear() }
        } catch (e: Exception) {
            AppLog.w(TAG, "The old store could not be cleared", e)
        }
    }

    private fun readFile(file: Path): MutableMap<String, Any>? {
        val text = try {
            SystemFileSystem.source(file).buffered().use { it.readString() }
        } catch (e: IOException) {
            AppLog.w(TAG, "The values' file could not be read", e)
            return null
        }
        return parseObject(text)?.let(::decode) ?: LinkedHashMap()
    }

    private fun parseObject(text: String): JsonObject? {
        val json = try {
            Json.parseToJsonElement(text)
        } catch (e: SerializationException) {
            AppLog.w(TAG, "The values' file is damaged and reads as empty", e)
            return null
        }
        if (json !is JsonObject) AppLog.w(TAG, "The values' file is no object and reads as empty")
        return json as? JsonObject
    }

    private fun write(map: Map<String, Any>) {
        val json = JsonObject(map.mapValues { (_, value) -> encode(value) })
        writeFileAtomically(path, json.toString().encodeToByteArray())
    }

    private class Editor : KeyValueEditor {
        private val puts = LinkedHashMap<String, Any?>()
        private val removals = LinkedHashSet<String>()
        private var clear = false

        override fun putString(key: String, value: String?) = also { puts[key] = value }
        override fun putInt(key: String, value: Int) = also { puts[key] = value }
        override fun putLong(key: String, value: Long) = also { puts[key] = value }
        override fun putBoolean(key: String, value: Boolean) = also { puts[key] = value }
        override fun putStringSet(key: String, value: Set<String>?) = also { puts[key] = value?.let { LinkedHashSet(it) } }
        override fun remove(key: String) = also { removals += key }
        override fun clear() = also { clear = true }

        fun applyTo(values: MutableMap<String, Any>) {
            if (clear) values.clear()
            for (key in removals) values.remove(key)
            for ((key, value) in puts) if (value == null) values.remove(key) else values[key] = value
        }
    }

    private companion object {
        const val TAG = "FileKeyValueStore"
        const val TYPE = "t"
        const val VALUE = "v"

        fun isKeyValueType(value: Any): Boolean =
            value is String || value is Int || value is Long || value is Boolean || (value is Set<*> && value.all { it is String })

        fun copyOf(value: Any): Any = if (value is Set<*>) LinkedHashSet(value) else value

        fun encode(value: Any): JsonElement = when (value) {
            is String -> typed("s", JsonPrimitive(value))
            is Int -> typed("i", JsonPrimitive(value))
            is Long -> typed("l", JsonPrimitive(value))
            is Boolean -> typed("b", JsonPrimitive(value))
            is Set<*> -> typed("set", JsonArray(value.map { JsonPrimitive(it as String) }))
            else -> throw IllegalArgumentException("A ${value::class} is no key-value type")
        }

        fun typed(type: String, value: JsonElement) = JsonObject(mapOf(TYPE to JsonPrimitive(type), VALUE to value))

        fun decode(json: JsonObject): MutableMap<String, Any> {
            val values = LinkedHashMap<String, Any>()
            for ((key, element) in json) {
                val value = try {
                    decodeEntry(element)
                } catch (e: IllegalArgumentException) {
                    AppLog.w(TAG, "A damaged value is skipped", e)
                    null
                }
                if (value != null) values[key] = value else AppLog.w(TAG, "A value of no known type is skipped")
            }
            return values
        }

        private fun decodeEntry(element: JsonElement): Any? {
            val entry = element.jsonObject
            val value = entry[VALUE]
            val type = entry[TYPE]?.jsonPrimitive?.content
            return when {
                value == null -> null
                type == "s" -> value.textOrNull()
                type == "i" -> value.jsonPrimitive.intOrNull
                type == "l" -> value.jsonPrimitive.longOrNull
                type == "b" -> value.jsonPrimitive.booleanOrNull
                type == "set" -> value.jsonArray.map { it.textOrNull() }.takeIf { null !in it }?.filterNotNullTo(LinkedHashSet())
                else -> null
            }
        }

        private fun JsonElement.textOrNull(): String? = jsonPrimitive.takeIf { it.isString }?.content
    }
}
