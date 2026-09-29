package ee.nano.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportSyncReadinessTest {

    private fun settled(label: String, except: String? = null) =
        MARK_COLLECTIONS.filter { it != except }.map { "$label:$it" }.toSet()

    private val signedIn = ExportSyncReadiness(signedIn = true)

    @Test
    fun `signed out nothing is waited for`() {
        val r = ExportSyncReadiness(signedIn = false)
        assertTrue(r.allSynced(listOf("self", "child:kid", "dependent:d1")))
    }

    @Test
    fun `self waits for the linked-parents list, then only when the user has parents`() {
        assertFalse(signedIn.isSynced("self"))
        assertTrue(signedIn.copy(linkedParentsSettled = true).isSynced("self"))
        val withParents = signedIn.copy(linkedParentsSettled = true, hasLinkedParents = true)
        assertFalse(withParents.isSynced("self"))
        assertFalse(withParents.copy(settledListenerKeys = settled("self", except = "diaryEntries")).isSynced("self"))
        assertTrue(withParents.copy(settledListenerKeys = settled("self")).isSynced("self"))
    }

    @Test
    fun `a child waits for the children list and all six of its collections`() {
        val listed = signedIn.copy(linkedChildrenLoaded = true)
        assertFalse(signedIn.copy(settledListenerKeys = settled("child:kid")).isSynced("child:kid"))
        assertFalse(listed.copy(settledListenerKeys = settled("child:kid", except = "medicationTakenLogs")).isSynced("child:kid"))
        assertFalse(listed.copy(settledListenerKeys = settled("child:other")).isSynced("child:kid"))
        assertTrue(listed.copy(settledListenerKeys = settled("child:kid")).isSynced("child:kid"))
    }

    @Test
    fun `a dependent waits for the dependents list and all six of its collections`() {
        val listed = signedIn.copy(dependentsSettled = true)
        assertFalse(signedIn.copy(settledListenerKeys = settled("dependent:d1")).isSynced("dependent:d1"))
        assertFalse(listed.copy(settledListenerKeys = settled("dependent:d1", except = "quickMarks")).isSynced("dependent:d1"))
        assertTrue(listed.copy(settledListenerKeys = settled("dependent:d1")).isSynced("dependent:d1"))
    }

    @Test
    fun `every selected person must be synced, and an unknown key waits for nothing`() {
        val r = signedIn.copy(
            linkedParentsSettled = true,
            linkedChildrenLoaded = true,
            settledListenerKeys = settled("child:kid")
        )
        assertTrue(r.allSynced(listOf("self", "child:kid", "nobody")))
        assertFalse(r.allSynced(listOf("self", "child:kid", "child:late")))
    }
}
