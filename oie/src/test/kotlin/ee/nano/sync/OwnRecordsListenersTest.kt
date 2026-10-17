package ee.nano.sync

import android.util.Log
import ee.nano.util.DefaultClock
import com.google.firebase.firestore.FieldValue
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakeFirestore
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SweptOwnRecord
import ee.nano.domain.model.OwnMarkIdentity
import ee.nano.testsupport.FakeLocalDataWipe
import ee.nano.testsupport.FakeMedicationReminderScheduler
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OwnRecordsListenersTest {

    @get:Rule
    val appLog = AppLogRule()

    private val scope = TestScope(UnconfinedTestDispatcher())
    private val fake = FakeFirestore()
    private val parentsSettled = MutableStateFlow(true)
    private val hasParents = MutableStateFlow(true)
    private val install = object : InstallRecord {
        override val installId = "this-phone"
        private var registered: String? = null
        override fun registeredOn() = registered
        override fun markRegistered(value: String) { registered = value }
    }
    private val listeners = FirestoreListenerManager()
    private val own = OwnRecordsListeners(
        scope, listeners, { fake.db }, OwnMirror(DiarySyncManager(scope, {}) {}, MedicationSyncManager(scope, DefaultClock(), {}) {}), install,
        OwnRecordsListeners.linkedParents(parentsSettled, hasParents)
    )

    @Before
    fun setup() {
        mockkStatic(FieldValue::class)
        every { FieldValue.serverTimestamp() } returns mockk()
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
    }

    @After
    fun tearDown() = unmockkStatic(Log::class, FieldValue::class)

    @Test
    fun `a reason known before sign-in registers nothing until the session starts`() {
        own.reattach(UID)
        assertTrue(fake.activeListenerPaths.isEmpty())
        assertEquals("not known for a session yet", null, own.listened.value)

        own.start(UID, TODAY)

        assertEquals(true, own.listened.value)
        assertEquals((MARK_COLLECTIONS.map { "marks/$UID/$it" } + "users/$UID/devices").toSet(), fake.activeListenerPaths.toSet())
        assertEquals("registered for the day once the server took it", "$UID@$TODAY", install.registeredOn())
    }

    @Test
    fun `an ended session's waiting retries are cancelled and register nothing`() {
        own.start(UID, TODAY)
        fake.emitError("marks/$UID/quickMarks", FakeFirestore.permissionDenied())
        own.reset()
        listeners.resetAll()
        own.retry(givenUpOnly = false)
        scope.testScheduler.advanceTimeBy(ListenerRetry.MAX_DELAY_MS)
        scope.testScheduler.runCurrent()

        assertTrue(fake.activeListenerPaths.isEmpty())
        assertEquals(null, own.listened.value)
    }

    @Test
    fun `each own collection is published as one value, its ids with their source, and gone on an error`() {
        own.start(UID, TODAY)
        fake.seed("marks/$UID/medicationEntries/1", mapOf("medicationId" to 1L, "startDate" to "2026-10-01"))
        fake.emit("marks/$UID/medicationEntries", fromCache = true)
        assertEquals(setOf(1L) to false, own.collections.value["medicationEntries"]?.let { it.ids to it.fromServer })
        fake.seed("marks/$UID/medicationEntries/2", mapOf("medicationId" to 1L, "startDate" to "2026-10-02"))
        fake.emit("marks/$UID/medicationEntries")
        assertEquals(setOf(1L, 2L) to true, own.collections.value["medicationEntries"]?.let { it.ids to it.fromServer })
        assertEquals("each document with its identity", setOf(1L, 2L), own.collections.value["medicationEntries"]?.identities?.map { it.docId }?.toSet())

        fake.emitError("marks/$UID/medicationEntries", FakeFirestore.permissionDenied())
        assertEquals(null, own.collections.value["medicationEntries"])
    }

    @Test
    fun `a document seen and then missing from a server snapshot is deleted from Room, nothing else is`() {
        val wipe = FakeLocalDataWipe()
        OwnDeletionSweep(scope, own, wipe, FakeMedicationReminderScheduler(), Mutex())
        own.start(UID, TODAY)
        fake.seed("marks/$UID/symptomMarks/1", mapOf("date" to "2026-10-01", "createdAt" to 1L))
        fake.seed("marks/$UID/symptomMarks/2", mapOf("date" to "2026-10-02", "createdAt" to 2L))

        fake.emit("marks/$UID/symptomMarks")
        assertTrue(wipe.ownDeletions.isEmpty())

        fake.remove("marks/$UID/symptomMarks/2")
        fake.emit("marks/$UID/symptomMarks", fromCache = true)
        assertTrue(wipe.ownDeletions.isEmpty())

        fake.seed("marks/$UID/symptomMarks/3", mapOf("date" to "2026-10-03", "createdAt" to 3L))
        fake.emit("marks/$UID/symptomMarks")
        assertEquals(listOf(listOf(OwnMarkIdentity(2L, "2026-10-02", 2L))), wipe.ownDeletions)

        fake.remove("marks/$UID/symptomMarks/3")
        fake.emit("marks/$UID/symptomMarks")
        assertEquals(listOf(listOf(OwnMarkIdentity(2L, "2026-10-02", 2L)), listOf(OwnMarkIdentity(3L, "2026-10-03", 3L))), wipe.ownDeletions)
    }

    @Test
    fun `the sweep re-reads the list, so a document back by then or a session ended deletes nothing`() {
        val wipe = FakeLocalDataWipe()
        val sweepScope = TestScope(StandardTestDispatcher(scope.testScheduler))
        OwnDeletionSweep(sweepScope, own, wipe, FakeMedicationReminderScheduler(), Mutex())
        own.start(UID, TODAY)
        fake.seed("marks/$UID/quickMarks/7", mapOf("date" to "2026-10-01", "icon" to "x"))
        fake.emit("marks/$UID/quickMarks", fromCache = true)
        fake.remove("marks/$UID/quickMarks/7")
        fake.emit("marks/$UID/quickMarks")
        fake.seed("marks/$UID/quickMarks/7", mapOf("date" to "2026-10-01", "icon" to "x"))
        fake.emit("marks/$UID/quickMarks")
        sweepScope.testScheduler.runCurrent()
        assertTrue("back before the sweep ran", wipe.ownDeletions.isEmpty())

        fake.remove("marks/$UID/quickMarks/7")
        fake.emit("marks/$UID/quickMarks")
        own.reset()
        sweepScope.testScheduler.runCurrent()
        assertTrue("the session ended", wipe.ownDeletions.isEmpty())
    }

    @Test
    fun `a link snapshot finding the listeners live keeps their comparison, so a later deletion still reaches the sweep`() {
        val wipe = FakeLocalDataWipe()
        OwnDeletionSweep(scope, own, wipe, FakeMedicationReminderScheduler(), Mutex())
        own.start(UID, TODAY)
        fake.seed("marks/$UID/symptomMarks/4", mapOf("date" to "2026-10-04", "createdAt" to 4L))
        fake.emit("marks/$UID/symptomMarks", fromCache = true)

        own.reattach(UID)
        fake.remove("marks/$UID/symptomMarks/4")
        fake.emit("marks/$UID/symptomMarks")

        assertEquals(listOf(listOf(OwnMarkIdentity(4L, "2026-10-04", 4L))), wipe.ownDeletions)
    }

    @Test
    fun `a swept record comes back when its document does with the same identity, not with another`() {
        val wipe = FakeLocalDataWipe().apply { swept = { SweptOwnRecord(it, mark = SymptomMark(id = it.docId, date = "2026-10-05", createdAt = 5L)) } }
        OwnDeletionSweep(scope, own, wipe, FakeMedicationReminderScheduler(), Mutex())
        own.start(UID, TODAY)
        fake.seed("marks/$UID/symptomMarks/5", mapOf("date" to "2026-10-05", "createdAt" to 5L))
        fake.emit("marks/$UID/symptomMarks")
        fake.remove("marks/$UID/symptomMarks/5")
        fake.emit("marks/$UID/symptomMarks")
        assertEquals(1, wipe.ownDeletions.size)

        fake.seed("marks/$UID/symptomMarks/5", mapOf("date" to "2026-10-05", "createdAt" to 6L))
        fake.emit("marks/$UID/symptomMarks")
        assertTrue(wipe.restored.isEmpty())

        fake.seed("marks/$UID/symptomMarks/5", mapOf("date" to "2026-10-05", "createdAt" to 5L))
        fake.emit("marks/$UID/symptomMarks")
        assertEquals(listOf(5L), wipe.restored.map { it.mark?.id })
    }

    @Test
    fun `a cache list between two server lists hides no deletion`() {
        val wipe = FakeLocalDataWipe()
        OwnDeletionSweep(scope, own, wipe, FakeMedicationReminderScheduler(), Mutex())
        own.start(UID, TODAY)
        fake.seed("marks/$UID/quickMarks/5", mapOf("date" to "2026-10-05", "icon" to "x"))
        fake.emit("marks/$UID/quickMarks")

        fake.remove("marks/$UID/quickMarks/5")
        fake.emit("marks/$UID/quickMarks", fromCache = true)
        assertTrue("a cache list proves nothing", wipe.ownDeletions.isEmpty())
        fake.seed("marks/$UID/quickMarks/6", mapOf("date" to "2026-10-06", "icon" to "y"))
        fake.emit("marks/$UID/quickMarks")

        assertEquals(listOf(5L), wipe.ownDeletions.flatten().map { it.docId })
    }

    @Test
    fun `a deletion whose collection has no server list when the sweep runs waits for one, and an unsent-write list proves none`() {
        val wipe = FakeLocalDataWipe()
        val sweepScope = TestScope(StandardTestDispatcher(scope.testScheduler))
        OwnDeletionSweep(sweepScope, own, wipe, FakeMedicationReminderScheduler(), Mutex())
        own.start(UID, TODAY)
        fake.seed("marks/$UID/symptomMarks/7", mapOf("date" to "2026-10-07", "createdAt" to 7L))
        fake.seed("marks/$UID/symptomMarks/8", mapOf("date" to "2026-10-08", "createdAt" to 8L))
        fake.emit("marks/$UID/symptomMarks")

        fake.remove("marks/$UID/symptomMarks/8")
        fake.emit("marks/$UID/symptomMarks", pendingWrites = true)
        sweepScope.testScheduler.runCurrent()
        assertTrue(wipe.ownDeletions.isEmpty())

        fake.seed("marks/$UID/symptomMarks/8", mapOf("date" to "2026-10-08", "createdAt" to 8L))
        fake.emit("marks/$UID/symptomMarks")
        fake.remove("marks/$UID/symptomMarks/7")
        fake.emit("marks/$UID/symptomMarks")
        fake.seed("marks/$UID/symptomMarks/9", mapOf("date" to "2026-10-09", "createdAt" to 9L))
        fake.emit("marks/$UID/symptomMarks", fromCache = true)
        sweepScope.testScheduler.runCurrent()
        assertTrue(wipe.ownDeletions.isEmpty())

        fake.seed("marks/$UID/symptomMarks/10", mapOf("date" to "2026-10-10", "createdAt" to 10L))
        fake.emit("marks/$UID/symptomMarks")
        sweepScope.testScheduler.runCurrent()
        assertEquals(listOf(listOf(OwnMarkIdentity(7L, "2026-10-07", 7L))), wipe.ownDeletions)
    }

    @Test
    fun `a cached devices list without another install leaves the scope unknown until the server answers`() {
        hasParents.value = false
        own.start(UID, TODAY)
        fake.emit("users/$UID/devices", fromCache = true)
        assertEquals(null, own.listened.value)
        fake.emit("users/$UID/devices")
        assertEquals(false, own.listened.value)
    }

    @Test
    fun `a reset forgets the parents, and a forgotten registration registers again at the next start`() {
        own.start(UID, TODAY)
        own.reset()
        own.forgetRegistration()
        own.start(UID, TODAY)

        assertEquals("waits for the new session's parents list", null, own.listened.value)
        assertEquals(2, fake.writes.count { it.path == "users/$UID/devices/this-phone" })
    }

    private companion object {
        const val UID = "u1"
        const val TODAY = "2026-05-15"
    }
}
