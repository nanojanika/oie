package ee.nano.sync

import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_CHILD
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_DEPENDENT
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakeLocalDataWipe
import ee.nano.testsupport.LocalRow
import ee.nano.testsupport.LocalTable
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class UnlinkedChildrenTest {

    @get:Rule
    val appLog = AppLogRule()

    private val types = mutableMapOf<String, String>()
    private val kept = mutableSetOf<String>()
    private val store = mockk<ISyncProfileStore>(relaxed = true).apply {
        every { getPersonType(any()) } answers { types[firstArg()] }
        every { clearPerson(any()) } answers { types.remove(firstArg<String>()) }
        every { unlinkedChildIds() } answers { kept.toSet() }
        every { addUnlinkedChildId(any()) } answers { kept += firstArg<String>() }
        every { removeUnlinkedChildIds(any()) } answers { kept -= firstArg<Set<String>>() }
    }
    private val wipe = FakeLocalDataWipe()
    private val cancelled = mutableListOf<String>()

    private fun seed(vararg people: String) =
        wipe.seed(people.flatMap { uid -> listOf(LocalRow(LocalTable.DIARY_ENTRIES, uid), LocalRow(LocalTable.MEDICATION_COURSES, uid)) })

    @Test
    fun `the sweep wipes only children no longer listed, never self, a listed child or a dependent`() = runBlocking {
        seed("gone", "raced", "listed", "dep", "deleting")
        wipe.seed(listOf(LocalRow(LocalTable.DIARY_ENTRIES, null)))
        types += mapOf("gone" to TYPE_CHILD, "listed" to TYPE_CHILD, "dep" to TYPE_DEPENDENT, "deleting" to TYPE_DEPENDENT)
        kept += setOf("raced", "listed", "norows")

        UnlinkedChildren(wipe, store).sweep("me", isListed = { it == "listed" }, dependents = setOf("dep")) { cancelled += it }

        assertEquals(setOf("gone", "raced"), cancelled.toSet())
        assertEquals(setOf(null, "listed", "dep", "deleting"), wipe.rows.map { it.targetUid }.toSet())
        assertEquals(mapOf("listed" to TYPE_CHILD, "dep" to TYPE_DEPENDENT, "deleting" to TYPE_DEPENDENT), types)
        assertTrue("every kept id is settled", kept.isEmpty())
    }

    @Test
    fun `a failed wipe keeps the cached child and the kept id for the next sweep`() = runBlocking {
        val failing = mockk<ILocalDataWipe>()
        coEvery { failing.rowTargets() } returns setOf("gone")
        coEvery { failing.deleteUnlinkedChildData(any()) } throws IllegalStateException("disk")
        types["gone"] = TYPE_CHILD
        kept += "gone"

        UnlinkedChildren(failing, store).sweep("me", { false }, emptySet()) { cancelled += it }

        assertEquals(TYPE_CHILD, types["gone"])
        assertEquals(setOf("gone"), kept)
        assertEquals(1, appLog.count("SyncService") { it.startsWith("Unlinked child local cleanup failed") })
    }

    @Test
    fun `the wipe cancels the reminders first, then deletes the rows, then forgets the person`() = runBlocking {
        seed("kid")
        types["kid"] = TYPE_CHILD
        val unlinked = UnlinkedChildren(wipe, store)
        val generation = unlinked.onUnlinked("kid")

        assertTrue(
            unlinked.wipeUnlinked("kid", generation) {
                assertTrue("rows still there", wipe.rows.isNotEmpty())
                cancelled += "kid"
            }
        )

        assertEquals(listOf("kid"), cancelled)
        assertTrue(wipe.rows.isEmpty())
        verify { store.clearPerson("kid") }
    }

    @Test
    fun `a wipe whose child is listed again, or unlinked again, before it runs deletes nothing`() = runBlocking {
        seed("kid")
        types["kid"] = TYPE_CHILD
        val unlinked = UnlinkedChildren(wipe, store)
        val first = unlinked.onUnlinked("kid")

        unlinked.onListed("kid")
        assertTrue(unlinked.wipeUnlinked("kid", first) { cancelled += "kid" })
        assertTrue(cancelled.isEmpty())
        assertEquals(2, wipe.rows.size)

        val second = unlinked.onUnlinked("kid")
        unlinked.wipeUnlinked("kid", first) { cancelled += "first" }
        assertEquals(2, wipe.rows.size)
        unlinked.wipeUnlinked("kid", second) { cancelled += "second" }
        assertEquals(listOf("second"), cancelled)
        assertTrue(wipe.rows.isEmpty())
    }

    @Test
    fun `a failed own unlink that puts the child back while its wipe runs keeps the rows and the person`() = runBlocking {
        seed("kid")
        types["kid"] = TYPE_CHILD
        val unlinked = UnlinkedChildren(wipe, store)
        val generation = unlinked.onUnlinked("kid")

        unlinked.wipeUnlinked("kid", generation) { unlinked.onListed("kid") }

        assertEquals(2, wipe.rows.size)
        assertEquals(TYPE_CHILD, types["kid"])
        verify(exactly = 0) { store.clearPerson("kid") }
    }

    @Test
    fun `the sweep reads the list again right before each wipe`() = runBlocking {
        seed("a", "b")
        types += mapOf("a" to TYPE_CHILD, "b" to TYPE_CHILD)
        val listed = mutableSetOf<String>()

        UnlinkedChildren(wipe, store).sweep("me", { it in listed }, emptySet()) {
            cancelled += it
            listed += "b"
        }

        assertEquals(listOf("a"), cancelled)
        assertEquals(setOf("b"), wipe.rows.map { it.targetUid }.toSet())
    }

    @Test
    fun `an unlink blocks writes and moves the generation until a snapshot lists the child again`() {
        val unlinked = UnlinkedChildren(wipe, store)
        val before = unlinked.generation("kid")

        unlinked.onUnlinked("kid")
        assertTrue("kid" in unlinked)
        assertEquals(setOf("kid"), kept)
        assertNotEquals(before, unlinked.generation("kid"))

        unlinked.onListed("kid")
        assertFalse("kid" in unlinked)
        assertTrue(kept.isEmpty())
        assertNotEquals("a re-link keeps the moved generation", before, unlinked.generation("kid"))

        unlinked.onUnlinked("kid")
        unlinked.reset()
        assertFalse("a new session carries no block", "kid" in unlinked)
        assertTrue(unlinked.startSweep())
        assertFalse("one sweep per session", unlinked.startSweep())
    }
}
