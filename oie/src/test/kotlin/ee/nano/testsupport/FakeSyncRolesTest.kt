package ee.nano.testsupport

import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationTakenLog
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FakeSyncRolesTest {

    @Test
    fun `settled flags move independently of the loaded flags`() {
        val roles = FakeSyncRoles()

        roles.linkedParentsSettled.value = true
        roles.dependentsSettled.value = true

        assertFalse(roles.linkedParentsLoaded.value)
        assertFalse(roles.hasLinkedParents.value)
        assertTrue(roles.dependents.value.isEmpty())
    }

    @Test
    fun `a failed listener counts as settled without delivering data`() {
        val roles = FakeSyncRoles()

        roles.settleFailedListener("child:u2:quickMarks")

        assertEquals(setOf("child:u2:quickMarks"), roles.settledListenerKeys.value)
        assertTrue(roles.childrenQuickMarks.value.isEmpty())
    }

    @Test
    fun `an inactive child is unknown until the children are loaded`() = runBlocking {
        val roles = FakeSyncRoles()
        roles.linkedChildren.value = listOf(LinkedChild("u2", "Laps", "🦊", 0, isInactive = true))

        assertNull(roles.isInactiveLinkedChild("u2"))
        roles.linkedChildrenLoaded.value = true
        assertEquals(true, roles.isInactiveLinkedChild("u2"))
        assertEquals(false, roles.isInactiveLinkedChild("u3"))
    }

    @Test
    fun `write rejected is raised by a report and cleared by a dismiss`() {
        val roles = FakeSyncRoles()

        roles.reportWriteRejected()
        assertTrue(roles.writeRejected.value)
        roles.dismissWriteRejected()
        assertFalse(roles.writeRejected.value)
    }

    @Test
    fun `an awaited write is recorded and then throws the configured failure`() = runBlocking {
        val roles = FakeSyncRoles().apply { awaitFailure = IllegalStateException("No user") }
        val log = MedicationTakenLog(medicationEntryId = 1L, date = "2026-10-03", takenAt = 0L)

        try {
            roles.uploadMedicationTakenLogAwait("u1", log)
            fail("expected the configured failure")
        } catch (e: IllegalStateException) {
            assertEquals("No user", e.message)
        }
        assertEquals(listOf(FakeSyncRoles.Call("uploadMedicationTakenLogAwait", listOf("u1", log))), roles.calls)
    }
}
