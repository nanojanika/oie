package ee.nano.sync

import ee.nano.domain.model.LinkedParent
import ee.nano.domain.sync.RelationCommands
import ee.nano.testsupport.FakeSyncRoles
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class PairingControllerTest {

    private val roles = FakeSyncRoles().apply { pairingCode = "ABC123" }
    private var onCodeDeleted: (() -> Unit)? = null
    private val relations = object : RelationCommands by roles {
        override fun listenToPairingCodeDeletion(code: String, onDeleted: () -> Unit) {
            onCodeDeleted = onDeleted
        }
    }
    private val unlinked = mutableListOf<String>()

    private fun TestScope.controller() = PairingController(backgroundScope, relations) { unlinked += it }

    @Test
    fun `a generated code expires after ten minutes`() = runTest {
        val pairing = controller()

        pairing.generatePairingCode()
        runCurrent()
        assertEquals("ABC123", pairing.pairingCode.value)
        assertEquals(PairingStatus.GENERATED, pairing.pairingStatus.value)

        advanceTimeBy(10.minutes - 1.milliseconds)
        runCurrent()
        assertEquals(PairingStatus.GENERATED, pairing.pairingStatus.value)
        advanceTimeBy(1.milliseconds)
        runCurrent()
        assertEquals(PairingStatus.EXPIRED, pairing.pairingStatus.value)
    }

    @Test
    fun `the expiry counts only the time the rules still give the code, and the expired code is withdrawn`() = runTest {
        roles.pairingCodeAgeMs = 2 * 60 * 1000L
        val pairing = controller()

        pairing.generatePairingCode()
        runCurrent()
        advanceTimeBy(8.minutes - 1.milliseconds)
        runCurrent()
        assertEquals(PairingStatus.GENERATED, pairing.pairingStatus.value)
        assertTrue(roles.calls.none { it.name == "withdrawPairingCode" })

        advanceTimeBy(1.milliseconds)
        runCurrent()
        assertEquals(PairingStatus.EXPIRED, pairing.pairingStatus.value)
        assertEquals(listOf(listOf<Any?>("ABC123")), roles.calls.filter { it.name == "withdrawPairingCode" }.map { it.args })
    }

    @Test
    fun `after a parent linked, the share card makes a new code that can link another parent`() = runTest {
        val pairing = controller()
        pairing.generatePairingCode()
        runCurrent()
        pairing.onLinkedParents(listOf(LinkedParent("p", "Ema", "🦊")))
        assertEquals(PairingStatus.SUCCESS, pairing.pairingStatus.value)
        assertTrue(shareTapMakesCode(pairing.pairingCode.value, pairing.pairingStatus.value))

        roles.pairingCode = "XYZ789"
        pairing.generatePairingCode()
        runCurrent()
        assertEquals("XYZ789", pairing.pairingCode.value)
        assertEquals(PairingStatus.GENERATED, pairing.pairingStatus.value)

        pairing.onLinkedParents(listOf(LinkedParent("p", "Ema", "🦊")))
        assertEquals("the first parent re-sent is no success", PairingStatus.GENERATED, pairing.pairingStatus.value)
        pairing.onLinkedParents(listOf(LinkedParent("p", "Ema", "🦊"), LinkedParent("q", "Isa", "🐻")))
        assertEquals(PairingStatus.SUCCESS, pairing.pairingStatus.value)
    }

    @Test
    fun `the share card makes a code only when none is shown or the shown one is used up`() {
        assertTrue(shareTapMakesCode(null, PairingStatus.IDLE))
        assertTrue(shareTapMakesCode("ABC123", PairingStatus.SUCCESS))
        PairingStatus.entries.filter { it != PairingStatus.SUCCESS }.forEach { status ->
            assertEquals("a $status code is shown again", false, shareTapMakesCode("ABC123", status))
        }
    }

    @Test
    fun `a parent appearing succeeds and cancels the expiry`() = runTest {
        val pairing = controller()
        pairing.generatePairingCode()
        runCurrent()

        pairing.onLinkedParents(emptyList())
        assertEquals(PairingStatus.GENERATED, pairing.pairingStatus.value)
        assertEquals("the expiry is pending", 1, pendingJobs())
        pairing.onLinkedParents(listOf(LinkedParent("p", "Ema", "🦊")))
        assertEquals(PairingStatus.SUCCESS, pairing.pairingStatus.value)
        runCurrent()
        assertEquals("the expiry is cancelled, not merely ignored", 0, pendingJobs())
    }

    @Test
    fun `a parent list re-sent with no new parent is no success`() = runTest {
        val pairing = controller()
        pairing.onLinkedParents(listOf(LinkedParent("p", "Ema", "🦊")))
        pairing.generatePairingCode()
        runCurrent()

        pairing.onLinkedParents(listOf(LinkedParent("p", "Emme", "🦊")))
        assertEquals(PairingStatus.GENERATED, pairing.pairingStatus.value)
        pairing.onLinkedParents(listOf(LinkedParent("p", "Emme", "🦊"), LinkedParent("q", "Isa", "🐻")))
        assertEquals(PairingStatus.SUCCESS, pairing.pairingStatus.value)
    }

    @Test
    fun `a reset forgets the code, and the old code's deletion changes nothing`() = runTest {
        val pairing = controller()
        pairing.generatePairingCode()
        runCurrent()
        val oldCodeDeleted = onCodeDeleted!!

        pairing.reset()
        assertNull(pairing.pairingCode.value)
        assertEquals(PairingStatus.IDLE, pairing.pairingStatus.value)
        runCurrent()
        assertEquals("the expiry is cancelled", 0, pendingJobs())

        roles.pairingCode = "NEW456"
        pairing.generatePairingCode()
        runCurrent()
        oldCodeDeleted()
        assertEquals(PairingStatus.GENERATED, pairing.pairingStatus.value)
    }

    @Test
    fun `a deleted code fails, and only while it is still waiting`() = runTest {
        val pairing = controller()
        pairing.generatePairingCode()
        runCurrent()

        onCodeDeleted!!.invoke()
        assertEquals(PairingStatus.FAILED, pairing.pairingStatus.value)

        pairing.generatePairingCode()
        runCurrent()
        pairing.onLinkedParents(listOf(LinkedParent("p", "Ema", "🦊")))
        onCodeDeleted!!.invoke()
        assertEquals(PairingStatus.SUCCESS, pairing.pairingStatus.value)
    }

    @Test
    fun `a regenerated code restarts the expiry`() = runTest {
        val pairing = controller()
        pairing.generatePairingCode()
        runCurrent()
        advanceTimeBy(6.minutes)

        pairing.generatePairingCode()
        runCurrent()
        advanceTimeBy(6.minutes)
        runCurrent()
        assertEquals("the first code's deadline has passed", PairingStatus.GENERATED, pairing.pairingStatus.value)
        assertEquals("only the new expiry is pending", 1, pendingJobs())

        advanceTimeBy(4.minutes)
        runCurrent()
        assertEquals("expired ten minutes after the new code", PairingStatus.EXPIRED, pairing.pairingStatus.value)
    }

    private fun TestScope.pendingJobs() = backgroundScope.coroutineContext[Job]!!.children.count { it.isActive }

    @Test
    fun `no code leaves the status idle`() = runTest {
        roles.pairingCode = null
        val pairing = controller()

        pairing.generatePairingCode()
        runCurrent()

        assertNull(pairing.pairingCode.value)
        assertEquals(PairingStatus.IDLE, pairing.pairingStatus.value)
    }

    @Test
    fun `codes are linked upper-cased and an unlink reports the child`() = runTest {
        val pairing = controller()

        pairing.linkChildByCode("abc", allowExistingUpdate = true)
        runCurrent()
        pairing.unlinkChild("child")

        assertEquals(listOf(FakeSyncRoles.Call("linkChildByCode", listOf("ABC", true)), FakeSyncRoles.Call("unlinkChild", listOf("child"))), roles.calls)
        assertEquals(listOf("child"), unlinked)
    }
}
