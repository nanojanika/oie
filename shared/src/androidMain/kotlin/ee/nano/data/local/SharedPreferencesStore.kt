package ee.nano.data.local

import android.content.Context
import android.content.SharedPreferences

class SharedPreferencesStore(private val prefs: SharedPreferences) : KeyValueStore {

    override fun getString(key: String, default: String?): String? = prefs.getString(key, default)

    override fun getInt(key: String, default: Int): Int = prefs.getInt(key, default)

    override fun getLong(key: String, default: Long): Long = prefs.getLong(key, default)

    override fun getBoolean(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)

    override fun getStringSet(key: String, default: Set<String>?): Set<String>? =
        prefs.getStringSet(key, null)?.toSet() ?: default

    override fun contains(key: String): Boolean = prefs.contains(key)

    override fun all(): Map<String, Any?> = prefs.all.toMap()

    override fun edit(block: KeyValueEditor.() -> Unit) {
        val editor = prefs.edit()
        Editor(editor).block()
        editor.apply()
    }

    override fun commitEdit(block: KeyValueEditor.() -> Unit) {
        val editor = prefs.edit()
        Editor(editor).block()
        check(editor.commit()) { "Prefs not written to disk" }
    }

    private class Editor(private val editor: SharedPreferences.Editor) : KeyValueEditor {
        override fun putString(key: String, value: String?) = also { editor.putString(key, value) }
        override fun putInt(key: String, value: Int) = also { editor.putInt(key, value) }
        override fun putLong(key: String, value: Long) = also { editor.putLong(key, value) }
        override fun putBoolean(key: String, value: Boolean) = also { editor.putBoolean(key, value) }
        override fun putStringSet(key: String, value: Set<String>?) = also { editor.putStringSet(key, value) }
        override fun remove(key: String) = also { editor.remove(key) }
        override fun clear() = also { editor.clear() }
    }
}

fun Context.keyValueStore(name: String): KeyValueStore =
    SharedPreferencesStore(getSharedPreferences(name, Context.MODE_PRIVATE))
