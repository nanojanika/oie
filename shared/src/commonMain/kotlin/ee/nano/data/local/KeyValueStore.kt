package ee.nano.data.local

interface KeyValueStore {

    fun getString(key: String, default: String?): String?

    fun getInt(key: String, default: Int): Int

    fun getLong(key: String, default: Long): Long

    fun getBoolean(key: String, default: Boolean): Boolean

    fun getStringSet(key: String, default: Set<String>?): Set<String>?

    fun contains(key: String): Boolean

    fun all(): Map<String, Any?>

    fun edit(block: KeyValueEditor.() -> Unit)

    fun commitEdit(block: KeyValueEditor.() -> Unit) = edit(block)
}

interface KeyValueEditor {

    fun putString(key: String, value: String?): KeyValueEditor

    fun putInt(key: String, value: Int): KeyValueEditor

    fun putLong(key: String, value: Long): KeyValueEditor

    fun putBoolean(key: String, value: Boolean): KeyValueEditor

    fun putStringSet(key: String, value: Set<String>?): KeyValueEditor

    fun remove(key: String): KeyValueEditor

    fun clear(): KeyValueEditor
}
