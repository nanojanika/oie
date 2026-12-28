package ee.nano.testsupport

import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.sync.SyncService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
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

        roles.settleFailedListener("child:u2:symptomMarks")

        assertEquals(setOf("child:u2:symptomMarks"), roles.settledListenerKeys.value)
        assertTrue(roles.childrenSymptomMarks.value.isEmpty())
    }

    @Test
    fun `an inactive child is unknown until the children are loaded`() = runTest {
        val roles = FakeSyncRoles()
        roles.linkedChildren.value = listOf(LinkedChild("u2", "Laps", "🦊", 0, isInactive = true))

        assertNull(roles.isInactiveLinkedChild("u2"))
        roles.linkedChildrenLoaded.value = true
        assertEquals(true, roles.isInactiveLinkedChild("u2"))
        assertEquals(false, roles.isInactiveLinkedChild("u3"))
    }

    @Test
    fun `an available fake waits for the first children snapshot and answers once it lands`() = runTest {
        val roles = FakeSyncRoles().apply {
            isAvailable.value = true
            linkedChildren.value = listOf(LinkedChild("u2", "Laps", "🦊", 0, isInactive = true))
        }
        launch {
            delay(SyncService.FIRST_CHILDREN_SNAPSHOT_WAIT - 1.milliseconds)
            roles.linkedChildrenLoaded.value = true
        }

        assertEquals(true, roles.isInactiveLinkedChild("u2"))
        assertEquals(SyncService.FIRST_CHILDREN_SNAPSHOT_WAIT.inWholeMilliseconds - 1, currentTime)
    }

    @Test
    fun `an available fake gives up after the wait and an unavailable one does not wait`() = runTest {
        val roles = FakeSyncRoles().apply { isAvailable.value = true }

        assertNull(roles.isInactiveLinkedChild("u2"))
        assertEquals(SyncService.FIRST_CHILDREN_SNAPSHOT_WAIT.inWholeMilliseconds, currentTime)

        roles.isAvailable.value = false
        assertNull(roles.isInactiveLinkedChild("u2"))
        assertEquals(SyncService.FIRST_CHILDREN_SNAPSHOT_WAIT.inWholeMilliseconds, currentTime)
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
    fun `an awaited write is recorded and then throws the configured failure`() = runTest {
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

    @Test
    fun `a fetch is recorded and then throws the configured failure`() = runTest {
        val roles = FakeSyncRoles().apply { fetchFailure = IllegalStateException("offline") }

        try {
            roles.fetchSymptomMarks("u1")
            fail("expected the configured failure")
        } catch (e: IllegalStateException) {
            assertEquals("offline", e.message)
        }
        assertEquals(listOf(FakeSyncRoles.Call("fetchSymptomMarks", listOf("u1"))), roles.calls)
    }

    @Test
    fun `the deletions answer their result fields until a test replaces the answer`() = runTest {
        val roles = FakeSyncRoles().apply {
            deleteAccountResult = false
            deleteDependentResult = false
        }

        assertFalse(roles.deleteAccount())
        assertFalse(roles.deleteDependent("p", "d"))

        roles.deleteAccountAnswer = { true }
        roles.deleteDependentAnswer = { parent, dep -> parent == "p" && dep == "d" }
        assertTrue(roles.deleteAccount())
        assertTrue(roles.deleteDependent("p", "d"))
        assertEquals(listOf("deleteAccount", "deleteDependent", "deleteAccount", "deleteDependent"), roles.callNames())
    }
}
