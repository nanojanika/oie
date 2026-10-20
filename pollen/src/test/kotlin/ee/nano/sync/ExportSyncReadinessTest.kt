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
    fun `self waits until it is known whether the own records are listened to, then for their six collections`() {
        assertFalse("not known yet", signedIn.isSynced("self"))
        assertTrue("not listened to: one phone, no parent", signedIn.copy(ownRecordsListened = false).isSynced("self"))
        val listened = signedIn.copy(ownRecordsListened = true)
        assertFalse(listened.isSynced("self"))
        assertFalse(listened.copy(settledListenerKeys = settled("self", except = "diaryEntries")).isSynced("self"))
        assertTrue(listened.copy(settledListenerKeys = settled("self")).isSynced("self"))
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
            ownRecordsListened = true,
            linkedChildrenLoaded = true,
            settledListenerKeys = settled("self") + settled("child:kid")
        )
        assertTrue(r.allSynced(listOf("self", "child:kid", "nobody")))
        assertFalse(r.allSynced(listOf("self", "child:kid", "child:late")))
    }
}
