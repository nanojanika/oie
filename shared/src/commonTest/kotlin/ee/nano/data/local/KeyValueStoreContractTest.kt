package ee.nano.data.local

import ee.nano.testsupport.FakeKeyValueStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

abstract class KeyValueStoreContractTest {

    protected abstract fun newStore(): KeyValueStore

    private val store: KeyValueStore by lazy { newStore() }

    @Test
    fun `an absent key reads as the default of every type and is not contained`() {
        assertNull(store.getString("s", null))
        assertEquals("d", store.getString("s", "d"))
        assertEquals(7, store.getInt("i", 7))
        assertEquals(7_000_000_000L, store.getLong("l", 7_000_000_000L))
        assertTrue(store.getBoolean("b", true))
        assertNull(store.getStringSet("set", null))
        val default = setOf("x")
        assertEquals(default, store.getStringSet("set", default))
        assertFalse(store.contains("s"))
        assertEquals(emptyMap<String, Any?>(), store.all())
    }

    @Test
    fun `a put of each type reads back as that type - is contained - and is in the snapshot`() {
        store.edit {
            putString("s", "Mari")
            putInt("i", 25)
            putLong("l", 7_000_000_000L)
            putBoolean("b", true)
            putBoolean("f", false)
            putStringSet("set", setOf("uid-a", "uid-b"))
        }

        assertEquals("Mari", store.getString("s", null))
        assertEquals(25, store.getInt("i", 0))
        assertEquals(7_000_000_000L, store.getLong("l", 0L))
        assertTrue(store.getBoolean("b", false))
        assertFalse(store.getBoolean("f", true))
        assertEquals(setOf("uid-a", "uid-b"), store.getStringSet("set", null))
        listOf("s", "i", "l", "b", "f", "set").forEach { assertTrue(store.contains(it), it) }
        assertEquals<Map<String, Any?>>(
            mapOf("s" to "Mari", "i" to 25, "l" to 7_000_000_000L, "b" to true, "f" to false, "set" to setOf("uid-a", "uid-b")),
            store.all()
        )
    }

    @Test
    fun `a committed edit applies as an edit does - clear first - then the removals - then the puts`() {
        store.edit { putString("a", "old").putString("b", "old").putStringSet("set", setOf("x")) }

        store.commitEdit {
            putStringSet("set", setOf("x", "y"))
            remove("a")
            putString("b", "new")
            clear()
        }

        assertNull(store.getString("a", null))
        assertEquals("new", store.getString("b", null))
        assertEquals(setOf("x", "y"), store.getStringSet("set", null))
    }

    @Test
    fun `the snapshot is a copy that a later edit does not change`() {
        store.edit { putString("s", "one") }
        val snapshot = store.all()

        store.edit { putString("s", "two").putInt("i", 1) }

        assertEquals(mapOf<String, Any?>("s" to "one"), snapshot)
        assertEquals<Map<String, Any?>>(mapOf("s" to "two", "i" to 1), store.all())
    }

    @Test
    fun `an edit applies clear first - then the removals - then the puts`() {
        store.edit { putString("a", "old").putString("b", "old").putString("c", "old") }

        store.edit {
            putString("a", "new")
            remove("b")
            clear()
            remove("d")
            putString("d", "new")
        }

        assertEquals<Map<String, Any?>>(mapOf("a" to "new", "d" to "new"), store.all())
    }

    @Test
    fun `a removal of an absent key and a clear of an empty store are no-ops`() {
        store.edit { remove("nothing") }
        store.edit { clear() }
        assertEquals(emptyMap<String, Any?>(), store.all())
    }

    @Test
    fun `a put of a null string or set removes the key`() {
        store.edit { putString("s", "Mari").putStringSet("set", setOf("x")) }

        store.edit { putString("s", null).putStringSet("set", null) }

        assertFalse(store.contains("s"))
        assertFalse(store.contains("set"))
        assertEquals(emptyMap<String, Any?>(), store.all())
    }

    @Test
    fun `reads inside the edit block see the state before the edit`() {
        store.edit { putString("uid", "uid-a") }
        var seen: String? = null

        store.edit {
            putString("uid", "uid-b")
            seen = store.getString("uid", null)
        }

        assertEquals("uid-a", seen)
        assertEquals("uid-b", store.getString("uid", null))
    }

    @Test
    fun `a value read as another type throws ClassCastException`() {
        store.edit {
            putString("s", "yes")
            putInt("i", 2)
            putBoolean("b", true)
            putStringSet("set", setOf("x"))
        }

        assertFailsWith<ClassCastException> { store.getString("i", null) }
        assertFailsWith<ClassCastException> { store.getString("b", null) }
        assertFailsWith<ClassCastException> { store.getString("set", null) }
        assertFailsWith<ClassCastException> { store.getBoolean("s", false) }
        assertFailsWith<ClassCastException> { store.getBoolean("i", false) }
        assertFailsWith<ClassCastException> { store.getInt("s", 0) }
        assertFailsWith<ClassCastException> { store.getInt("b", 0) }
        assertFailsWith<ClassCastException> { store.getLong("s", 0L) }
        assertFailsWith<ClassCastException> { store.getLong("b", 0L) }
        assertFailsWith<ClassCastException> { store.getStringSet("s", null) }
        assertFailsWith<ClassCastException> { store.getStringSet("i", null) }
        assertEquals("yes", store.getString("s", null))
        assertEquals(2, store.getInt("i", 0))
    }

    @Test
    fun `a stored set is a copy of what was put - and what is read is a copy of what is stored`() {
        val put = mutableSetOf("a")
        store.edit { putStringSet("set", put) }
        put += "b"
        assertEquals(setOf("a"), store.getStringSet("set", null))

        val read = store.getStringSet("set", null)
        store.edit { putStringSet("set", setOf("c")) }
        assertEquals(setOf("a"), read)
        assertEquals(setOf("c"), store.getStringSet("set", null))
    }

    @Test
    fun `a put of an existing key replaces its value - of any type`() {
        store.edit { putString("k", "text") }
        store.edit { putInt("k", 1) }
        assertEquals(1, store.getInt("k", 0))
        assertFailsWith<ClassCastException> { store.getString("k", null) }
        assertEquals(mapOf<String, Any?>("k" to 1), store.all())
    }
}

class FakeKeyValueStoreContractTest : KeyValueStoreContractTest() {
    override fun newStore(): KeyValueStore = FakeKeyValueStore()
}
