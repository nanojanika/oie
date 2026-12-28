package ee.nano.testsupport

import ee.nano.data.local.KeyValueEditor
import ee.nano.data.local.KeyValueStore

internal class FakeKeyValueStore : KeyValueStore {
    private val values = mutableMapOf<String, Any?>()

    override fun all(): Map<String, Any?> = values.toMutableMap()
    override fun getString(key: String, default: String?): String? =
        if (values.containsKey(key)) values[key] as String? else default

    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, default: Set<String>?): Set<String>? =
        if (values.containsKey(key)) (values[key] as Set<String>?)?.toMutableSet() else default
    override fun getInt(key: String, default: Int): Int = values[key] as Int? ?: default
    override fun getLong(key: String, default: Long): Long = values[key] as Long? ?: default
    override fun getBoolean(key: String, default: Boolean): Boolean = values[key] as Boolean? ?: default
    override fun contains(key: String): Boolean = values.containsKey(key)

    override fun edit(block: KeyValueEditor.() -> Unit) {
        val editor = FakeEditor()
        editor.block()
        editor.commit()
    }

    private inner class FakeEditor : KeyValueEditor {
        private val pending = mutableMapOf<String, Any?>()
        private val removals = mutableSetOf<String>()
        private var clear = false

        override fun putString(key: String, value: String?) = also { pending[key] = value }
        override fun putStringSet(key: String, value: Set<String>?) = also { pending[key] = value?.toSet() }
        override fun putInt(key: String, value: Int) = also { pending[key] = value }
        override fun putLong(key: String, value: Long) = also { pending[key] = value }
        override fun putBoolean(key: String, value: Boolean) = also { pending[key] = value }
        override fun remove(key: String) = also { removals += key }
        override fun clear() = also { clear = true }

        fun commit() {
            if (clear) values.clear()
            removals.forEach { values.remove(it) }
            for ((key, value) in pending) {
                if (value == null) values.remove(key) else values[key] = value
            }
        }
    }
}
