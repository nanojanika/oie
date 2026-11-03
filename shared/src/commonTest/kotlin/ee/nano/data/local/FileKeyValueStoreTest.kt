package ee.nano.data.local

import ee.nano.testsupport.AppLogRecorder
import ee.nano.testsupport.FakeKeyValueStore
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class TempFolder {
    val root = Path(SystemTemporaryDirectory, "store-${Random.nextLong().toULong()}")

    fun make() = SystemFileSystem.createDirectories(root)

    fun file(name: String) = Path(root, name)

    fun remove() = deleteTree(root)

    private fun deleteTree(path: Path) {
        if (!SystemFileSystem.exists(path)) return
        if (SystemFileSystem.metadataOrNull(path)?.isDirectory == true) SystemFileSystem.list(path).forEach(::deleteTree)
        SystemFileSystem.delete(path)
    }
}

class FileKeyValueStoreContractTest : KeyValueStoreContractTest() {
    private val folder = TempFolder()

    @BeforeTest
    fun setUp() = folder.make()

    @AfterTest
    fun tearDown() = folder.remove()

    override fun newStore(): KeyValueStore = FileKeyValueStore(folder.file("store.json").toString())
}

class FileKeyValueStoreTest {

    private val folder = TempFolder()
    private val logs = AppLogRecorder()
    private val path get() = folder.file("medication_reminder_fire_log.json")

    @BeforeTest
    fun setUp() {
        logs.start()
        folder.make()
    }

    @AfterTest
    fun tearDown() {
        folder.remove()
        logs.stop()
    }

    private fun store(legacy: LegacyKeyValues? = null) = FileKeyValueStore(path.toString(), legacy)

    private fun blockedStore(legacy: LegacyKeyValues? = null): FileKeyValueStore {
        val parent = folder.file("not-a-folder")
        SystemFileSystem.sink(parent).buffered().use { it.writeString("x") }
        return FileKeyValueStore(Path(parent, "store.json").toString(), legacy)
    }

    private fun legacyWithValues() = FakeKeyValueStore().apply {
        edit {
            putLong("owner|7", 1_761_000_000_000L)
            putInt("count", 3)
            putString("plan", "{\"next\":1}")
            putBoolean("flag", true)
            putStringSet("set", setOf("a", "b"))
        }
    }

    @Test
    fun `every type is read back by a new instance with its type`() {
        store().edit {
            putLong("owner|7", 1_761_000_000_000L)
            putInt("small", 5)
            putString("text", "Võetud")
            putBoolean("flag", false)
            putStringSet("set", setOf("x", "y"))
        }

        val again = store()
        assertEquals(1_761_000_000_000L, again.getLong("owner|7", 0))
        assertEquals(5, again.getInt("small", 0))
        assertEquals("Võetud", again.getString("text", null))
        assertFalse(again.getBoolean("flag", true))
        assertEquals(setOf("x", "y"), again.getStringSet("set", null))
        assertFailsWith<ClassCastException> { again.getInt("owner|7", 0) }
        assertEquals(5L, again.getLong("small", 0))
        assertFailsWith<ClassCastException> { again.getLong("text", 0) }
    }

    @Test
    fun `a removal and a clear reach the file`() {
        store().edit { putLong("a", 1L).putLong("b", 2L) }
        store().edit { remove("a") }
        assertEquals(mapOf<String, Any?>("b" to 2L), store().all())
        store().edit { clear() }
        assertEquals(emptyMap(), store().all())
    }

    @Test
    fun `an upgrade in place adopts the old store's values and clears it`() {
        val legacy = legacyWithValues()
        val expected = legacy.all()

        assertEquals(expected, store(LegacyKeyValues(legacy, adopt = true)).all())

        assertEquals(emptyMap(), legacy.all())
        assertTrue(SystemFileSystem.exists(path))
        assertEquals(expected, store().all())
    }

    @Test
    fun `a restored or new install drops the old store's values without copying them`() {
        val legacy = legacyWithValues()

        assertEquals(emptyMap(), store(LegacyKeyValues(legacy, adopt = false)).all())

        assertEquals(emptyMap(), legacy.all())
        assertEquals(emptyMap(), store().all())
    }

    @Test
    fun `once the file is there the old store is not read again - only cleared`() {
        store().edit { putLong("mine", 1L) }
        val legacy = legacyWithValues()

        assertEquals(mapOf<String, Any?>("mine" to 1L), store(LegacyKeyValues(legacy, adopt = true)).all())
        assertEquals(emptyMap(), legacy.all())
    }

    @Test
    fun `a failed write keeps the old store for the next start`() {
        val legacy = legacyWithValues()
        val expected = legacy.all()
        val blocked = blockedStore(LegacyKeyValues(legacy, adopt = true))

        assertEquals(expected, blocked.all())
        assertEquals(expected, legacy.all())
        assertEquals(1, logs.count("FileKeyValueStore") { it.startsWith("The adopted values could not be written") })
    }

    @Test
    fun `a failed write is thrown by commitEdit and logged by edit - the value stays in memory`() {
        val blocked = blockedStore()

        assertFailsWith<IOException> { blocked.commitEdit { putLong("a", 1L) } }
        blocked.edit { putLong("b", 2L) }

        assertEquals(mapOf<String, Any?>("a" to 1L, "b" to 2L), blocked.all())
        assertEquals(1, logs.count("FileKeyValueStore") { it.startsWith("A value could not be written") })
    }

    @Test
    fun `a damaged file reads as empty and the next edit replaces it`() {
        write("{not json")

        val store = store(LegacyKeyValues(legacyWithValues(), adopt = true))
        assertEquals(emptyMap(), store.all())
        assertEquals(1, logs.count("FileKeyValueStore") { it.startsWith("The values' file is damaged and reads as empty") })
        store.edit { putLong("a", 1L) }

        assertEquals(mapOf<String, Any?>("a" to 1L), store().all())
    }

    @Test
    fun `a damaged entry is skipped and the rest kept`() {
        write(
            """{"good":{"t":"l","v":5},"bad":{"t":"i","v":"x"},"odd":{"t":"q","v":1},"flat":7,""" +
                """"set":{"t":"set","v":["a",1]},"text":{"t":"s","v":"ok"}}"""
        )

        assertEquals(mapOf<String, Any?>("good" to 5L, "text" to "ok"), store().all())
    }

    @Test
    fun `a drop is recorded by an empty file - so a later start that counts as existing adopts nothing`() {
        val restored = legacyWithValues()
        store(LegacyKeyValues(restored, adopt = false)).all()
        assertEquals("{}", read())

        val laterSuite = legacyWithValues()
        assertEquals(emptyMap(), store(LegacyKeyValues(laterSuite, adopt = true)).all())
        assertEquals(emptyMap(), laterSuite.all())
    }

    @Test
    fun `an adopted small long that the old store reports as an int still reads as a long`() {
        val legacy = FakeKeyValueStore().apply { edit { putInt("owner|7", 5) } }

        assertEquals(5L, store(LegacyKeyValues(legacy, adopt = true)).getLong("owner|7", 0))
        assertEquals(5L, store().getLong("owner|7", 0))
    }

    @Test
    fun `an old store that cannot be read is kept - and an old value of no key-value type is skipped`() {
        val values = legacyWithValues()
        val unreadable = object : KeyValueStore by values {
            override fun all(): Map<String, Any?> = throw IllegalStateException("broken")
        }
        assertEquals(emptyMap(), store(LegacyKeyValues(unreadable, adopt = true)).all())
        assertEquals(5, values.all().size)

        val odd = object : KeyValueStore by FakeKeyValueStore() {
            override fun all(): Map<String, Any?> = mapOf("date" to 1.5, "ok" to 2L)
        }
        assertEquals(mapOf<String, Any?>("ok" to 2L), FileKeyValueStore(folder.file("odd.json").toString(), LegacyKeyValues(odd, adopt = true)).all())
    }

    @Test
    fun `a file that cannot be read is not overwritten by an edit`() {
        SystemFileSystem.createDirectories(path)
        val store = store()

        assertEquals(emptyMap(), store.all())
        assertFailsWith<IOException> { store.commitEdit { putLong("a", 1L) } }
        assertEquals(emptyMap(), store.all())
        assertTrue(SystemFileSystem.metadataOrNull(path)?.isDirectory == true)
    }

    @Test
    fun `the file holds typed json`() {
        store().edit { putLong("owner|7", 1_761_000_000_000L) }

        assertEquals("""{"owner|7":{"t":"l","v":1761000000000}}""", read())
    }

    private fun write(text: String) = SystemFileSystem.sink(path).buffered().use { it.writeString(text) }

    private fun read(): String = SystemFileSystem.source(path).buffered().use { it.readString() }
}
