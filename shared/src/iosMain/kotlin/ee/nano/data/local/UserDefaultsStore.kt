package ee.nano.data.local

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import platform.Foundation.NSMutableArray
import platform.Foundation.NSNumber
import platform.Foundation.NSUserDefaults

class UserDefaultsStore(private val suiteName: String) : KeyValueStore {

    private val defaults = NSUserDefaults(suiteName = suiteName)

    override fun getString(key: String, default: String?): String? = when (val value = defaults.objectForKey(key)) {
        null -> default
        is String -> value
        else -> wrongType(key, "String")
    }

    override fun getInt(key: String, default: Int): Int = when (val value = defaults.objectForKey(key)) {
        null -> default
        is Int -> value
        is NSNumber -> integerOf(key, value).let { if (it in Int.MIN_VALUE..Int.MAX_VALUE) it.toInt() else wrongType(key, "Int") }
        else -> wrongType(key, "Int")
    }

    override fun getLong(key: String, default: Long): Long = when (val value = defaults.objectForKey(key)) {
        null -> default
        is Long -> value
        is NSNumber -> integerOf(key, value)
        else -> wrongType(key, "Long")
    }

    override fun getBoolean(key: String, default: Boolean): Boolean = when (val value = defaults.objectForKey(key)) {
        null -> default
        is Boolean -> value
        is NSNumber -> if (value.isBooleanNumber()) value.boolValue else wrongType(key, "Boolean")
        else -> wrongType(key, "Boolean")
    }

    override fun getStringSet(key: String, default: Set<String>?): Set<String>? = when (val value = defaults.objectForKey(key)) {
        null -> default
        else -> stringSetOf(key, value)
    }

    override fun contains(key: String): Boolean = defaults.objectForKey(key) != null

    override fun all(): Map<String, Any?> {
        val domain = defaults.persistentDomainForName(suiteName) ?: return emptyMap()
        val typed = LinkedHashMap<String, Any?>(domain.size)
        for ((key, value) in domain) {
            val name = key as String
            typed[name] = typedValue(name, value)
        }
        return typed
    }

    override fun edit(block: KeyValueEditor.() -> Unit) {
        val editor = Editor()
        editor.block()
        editor.applyTo(defaults, suiteName)
    }

    private fun integerOf(key: String, number: NSNumber): Long =
        if (number.isBooleanNumber()) wrongType(key, "a number") else number.longLongValue

    private fun stringSetOf(key: String, value: Any): Set<String> {
        val list = value as? List<*> ?: wrongType(key, "Set<String>")
        val set = LinkedHashSet<String>(list.size)
        for (element in list) set += element as? String ?: wrongType(key, "Set<String>")
        return set
    }

    private fun typedValue(key: String, value: Any?): Any? = when (value) {
        null, is String, is Boolean, is Int -> value
        is Long -> value.intWhenItFits()
        is NSNumber -> if (value.isBooleanNumber()) value.boolValue else value.longLongValue.intWhenItFits()
        is List<*> -> stringSetOf(key, value)
        else -> value
    }

    private fun Long.intWhenItFits(): Any = if (this in Int.MIN_VALUE..Int.MAX_VALUE) toInt() else this

    private fun wrongType(key: String, type: String): Nothing =
        throw ClassCastException("The stored value of '$key' is not $type")

    private class Editor : KeyValueEditor {
        private val puts = LinkedHashMap<String, Any?>()
        private val removals = LinkedHashSet<String>()
        private var clear = false

        override fun putString(key: String, value: String?) = also { puts[key] = value }
        override fun putInt(key: String, value: Int) = also { puts[key] = value }
        override fun putLong(key: String, value: Long) = also { puts[key] = value }
        override fun putBoolean(key: String, value: Boolean) = also { puts[key] = value }
        override fun putStringSet(key: String, value: Set<String>?) = also { puts[key] = value?.toSet() }
        override fun remove(key: String) = also { removals += key }
        override fun clear() = also { clear = true }

        fun applyTo(defaults: NSUserDefaults, suiteName: String) {
            if (clear) defaults.removePersistentDomainForName(suiteName)
            for (key in removals) defaults.removeObjectForKey(key)
            for ((key, value) in puts) {
                when (value) {
                    null -> defaults.removeObjectForKey(key)
                    is String -> defaults.setObject(value, forKey = key)
                    is Int -> defaults.setInteger(value.toLong(), forKey = key)
                    is Long -> defaults.setInteger(value, forKey = key)
                    is Boolean -> defaults.setBool(value, forKey = key)
                    is Set<*> -> defaults.setObject(nsArrayOf(value), forKey = key)
                }
            }
        }

        private fun nsArrayOf(values: Set<*>): NSMutableArray {
            val array = NSMutableArray()
            for (value in values) array.addObject(value as String)
            return array
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun NSNumber.isBooleanNumber(): Boolean {
    val type: CPointer<ByteVar>? = objCType
    return type?.toKString() == "c"
}
