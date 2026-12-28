package ee.nano.sync

import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_MEDICATION_TAKEN_LOG
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakePendingCleanupRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class HeldBackWritesTest {

    @get:Rule
    val appLog = AppLogRule()

    private val dependents = MutableStateFlow<List<DependentPerson>>(emptyList())
    private val confirmedFor = MutableStateFlow<String?>(null)
    private val signedIn = MutableStateFlow<String?>(ME)
    private val resolver = DependentTargetResolver(dependents, confirmedFor, MutableStateFlow(emptyList<LinkedChild>()), signedIn)
    private var notSent = 0
    private val order = RemoteWriteOrder()
    private val queue = FakePendingCleanupRepository()
    private val sent = mutableListOf<Pair<String, Boolean>>()

    private fun TestScope.held() = HeldBackWrites(backgroundScope, resolver, order, queue) { notSent++ }

    private fun HeldBackWrites.write(name: String, wanted: () -> Boolean = { true }) =
        route(HeldBackWrites.Write(DEP, ME, FACT, wanted) { isDependent -> sent += name to isDependent }, remoteOnly = true)

    private fun listDependent() {
        dependents.value = listOf(DependentPerson(DEP, "Mari", "👤", 0))
        confirmedFor.value = ME
    }

    @Test
    fun `held writes wait for the answer, then go out in call order to the dependent`() = runTest {
        val held = held()
        held.write("first")
        held.write("second")
        runCurrent()
        assertEquals(emptyList<Pair<String, Boolean>>(), sent)
        assertTrue(held.isHolding(FACT))

        listDependent()
        runCurrent()

        assertEquals(listOf("first" to true, "second" to true), sent)
        assertFalse(held.isHolding(FACT))
    }

    @Test
    fun `a write whose delete was queued during the wait is dropped, read from the queue itself`() = runTest {
        val held = held()
        held.write("upload")
        runCurrent()
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(FACT.kind, FACT.id, FACT.targetUid, 1L))

        listDependent()
        runCurrent()

        assertEquals(emptyList<Pair<String, Boolean>>(), sent)
    }

    @Test
    fun `a write whose delete was issued and acknowledged during the wait is dropped, though its row is gone`() = runTest {
        val held = held()
        held.write("upload")
        runCurrent()
        order.noteDeleteIssued(FACT)

        listDependent()
        runCurrent()

        assertEquals(emptyList<Pair<String, Boolean>>(), sent)
    }

    @Test
    fun `a delete issued before the write was called does not stop it`() = runTest {
        val held = held()
        order.noteDeleteIssued(FACT)
        held.write("upload")

        listDependent()
        runCurrent()

        assertEquals(listOf("upload" to true), sent)
    }

    @Test
    fun `another record's delete does not stop the write`() = runTest {
        val held = held()
        held.write("upload")
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(FACT.kind, FACT.id + 1, FACT.targetUid, 1L))

        listDependent()
        runCurrent()

        assertEquals(listOf("upload" to true), sent)
    }

    @Test
    fun `a write no longer wanted after the wait is dropped`() = runTest {
        val held = held()
        held.write("upload", wanted = { false })

        listDependent()
        runCurrent()

        assertEquals(emptyList<Pair<String, Boolean>>(), sent)
    }

    @Test
    fun `a write is issued under the write order, behind a delete holding it`() = runTest {
        val held = held()
        val release = CompletableDeferred<Unit>()
        backgroundScope.launch { order.lock.withLock { release.await() } }
        held.write("upload")
        listDependent()
        runCurrent()
        assertEquals(emptyList<Pair<String, Boolean>>(), sent)

        release.complete(Unit)
        runCurrent()

        assertEquals(listOf("upload" to true), sent)
    }

    @Test
    fun `a write still unplaced after the wait is dropped and logged, and the next one is not stuck`() = runTest {
        val held = held()
        held.write("lost")
        advanceTimeBy(DependentTargetResolver.DEPENDENTS_WAIT + 1.milliseconds)
        runCurrent()
        assertEquals(1, appLog.count("HeldBackWrites") { it.startsWith("Held write not sent: the dependents list") })
        assertEquals("its caller took it as sent: the card says it was not", 1, notSent)
        assertFalse(held.isHolding(FACT))

        held.write("next")
        listDependent()
        runCurrent()

        assertEquals(listOf("next" to true), sent)
    }

    @Test
    fun `a write that fails is logged and the queue goes on`() = runTest {
        val held = held()
        held.route(HeldBackWrites.Write(DEP, ME, FACT, { true }) { error("Firestore unavailable") }, remoteOnly = true)
        held.write("next")

        listDependent()
        runCurrent()

        assertEquals(1, appLog.count("HeldBackWrites") { it.startsWith("Held write not sent") })
        assertEquals(1, notSent)
        assertEquals(listOf("next" to true), sent)
    }

    @Test
    fun `a previous user's held writes go at once and do not hold up the next user's`() = runTest {
        val held = held()
        val stillMine = { signedIn.value == ME }
        held.write("stale one", wanted = stillMine)
        held.write("stale two", wanted = stillMine)
        runCurrent()

        signedIn.value = OTHER
        held.route(HeldBackWrites.Write(DEP, OTHER, FACT, { true }) { sent += "new user's" to it }, remoteOnly = true)
        dependents.value = listOf(DependentPerson(DEP, "Mari", "👤", 0))
        runCurrent()

        assertEquals("no 3 s wait per stale write", listOf("new user's" to true), sent)
        assertEquals("a user change is no failure", 0, notSent)
    }

    private companion object {
        const val ME = "parent-1"
        const val DEP = "dependent-1"
        const val OTHER = "parent-2"
        val FACT = Tombstone(KIND_DELETE_MEDICATION_TAKEN_LOG, DEP, 4_242L)
    }
}
