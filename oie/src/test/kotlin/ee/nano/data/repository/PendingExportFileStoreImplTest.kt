package ee.nano.data.repository

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PendingExportFileStoreImplTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val cacheDir: File get() = temp.root
    private val io = StandardTestDispatcher()
    private val store by lazy { PendingExportFileStoreImpl(cacheDir, io) }

    @Test
    fun `a written csv reads back until it is deleted`() = runTest(io) {
        assertTrue(store.write("a.csv", "x;y\n"))
        assertEquals("x;y\n", store.read("a.csv"))

        store.delete("a.csv")
        assertNull(store.read("a.csv"))
    }

    @Test
    fun `a new write replaces the earlier pending csv and leaves the shared csvs in the cache root alone`() = runTest(io) {
        val shared = File(cacheDir, "b.csv").apply { writeText("shared") }
        store.write("a.csv", "first")

        store.write("b.csv", "second")

        assertNull(store.read("a.csv"))
        assertEquals("second", store.read("b.csv"))
        assertEquals("shared", shared.readText())
    }

    @Test
    fun `a name that is not a plain file name is never written or read`() = runTest(io) {
        File(cacheDir, "outside.csv").writeText("secret")
        listOf("../outside.csv", "sub/a.csv", "", "..", ".").forEach { name ->
            assertFalse(name, store.write(name, "x"))
            assertNull(name, store.read(name))
        }
        store.delete("../outside.csv")
        assertTrue(File(cacheDir, "outside.csv").exists())
    }

    @Test
    fun `deleteAllExcept keeps only the named staging`() = runTest(io) {
        store.write("a.csv", "a")
        File(cacheDir, "pending-save/b.csv").writeText("b")

        store.deleteAllExcept("b.csv")
        assertNull(store.read("a.csv"))
        assertEquals("b", store.read("b.csv"))

        store.deleteAllExcept(null)
        assertNull(store.read("b.csv"))
    }
}
