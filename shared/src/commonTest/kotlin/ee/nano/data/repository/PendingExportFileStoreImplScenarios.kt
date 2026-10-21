package ee.nano.data.repository

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

abstract class PendingExportFileStoreImplScenarios {

    protected lateinit var files: CacheFileSystem

    protected abstract fun newCacheFileSystem(): CacheFileSystem

    private val io = StandardTestDispatcher()
    private lateinit var store: PendingExportFileStoreImpl

    @BeforeTest
    fun setUpStore() {
        files = newCacheFileSystem()
        store = PendingExportFileStoreImpl(files, io)
    }

    @Test
    fun `a written csv reads back until it is deleted`() = runTest(io) {
        assertTrue(store.write("a.csv", "x;y\n"))
        assertEquals("x;y\n", store.read("a.csv"))

        store.delete("a.csv")
        assertNull(store.read("a.csv"))
    }

    @Test
    fun `a new write replaces the earlier pending csv and leaves the shared csvs in the cache root alone`() = runTest(io) {
        val shared = "b.csv".also { files.writeText(it, "shared") }
        store.write("a.csv", "first")

        store.write("b.csv", "second")

        assertNull(store.read("a.csv"))
        assertEquals("second", store.read("b.csv"))
        assertEquals("shared", files.readText(shared))
    }

    @Test
    fun `a name that is not a plain file name is never written or read`() = runTest(io) {
        files.writeText("outside.csv", "secret")
        listOf("../outside.csv", "sub/a.csv", "", "..", ".").forEach { name ->
            assertFalse(store.write(name, "x"), name)
            assertNull(store.read(name), name)
        }
        store.delete("../outside.csv")
        assertTrue(files.exists("outside.csv"))
    }

    @Test
    fun `deleteAllExcept keeps only the named staging`() = runTest(io) {
        store.write("a.csv", "a")
        files.writeText("pending-save/b.csv", "b")

        store.deleteAllExcept("b.csv")
        assertNull(store.read("a.csv"))
        assertEquals("b", store.read("b.csv"))

        store.deleteAllExcept(null)
        assertNull(store.read("b.csv"))
    }
}
