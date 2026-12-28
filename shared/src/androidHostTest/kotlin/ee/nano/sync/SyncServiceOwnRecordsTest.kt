package ee.nano.sync

import android.content.Context
import ee.nano.testsupport.today
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.OwnMarkIdentity
import ee.nano.domain.model.SweptOwnRecord
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakeFirebaseProvider
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.FakeLocalDataWipe
import ee.nano.testsupport.syncService
import ee.nano.testsupport.TestInstallRecord
import ee.nano.util.DateUtils
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SyncServiceOwnRecordsTest {

    @get:Rule
    val appLog = AppLogRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val context = mockk<Context>(relaxed = true)
    private val profileStore = mockk<UserProfileStore>(relaxed = true)
    private val testScope = TestScope(UnconfinedTestDispatcher())
    private val auth = mockk<FirebaseAuth>(relaxed = true)
    private val fake = FakeFirestore()
    private val wipe = FakeLocalDataWipe()
    private val install = TestInstallRecord()
    private lateinit var syncService: SyncService

    @Before
    fun setup() {
        mockkStatic(FieldValue::class)
        every { FieldValue.serverTimestamp() } returns mockk()
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
        every { profileStore.get() } returns UserProfile()
        every { context.noBackupFilesDir } returns folder.root
        every { auth.currentUser } returns user(UID)
        syncService = syncService(
            context = context,
            scope = testScope,
            profileStore = profileStore,
            localDataWipe = wipe,
            firebase = FakeFirebaseProvider.online(auth, fake.db),
            installRecord = install
        )
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class, FieldValue::class)
    }

    @Test
    fun `one phone without a parent listens to no own collection, and registers this install for the day`() {
        noParents()
        fake.emit("users/$UID/devices")

        assertEquals(false, syncService.ownRecordsListened.value)
        assertTrue(ownListenerPaths().isEmpty())
        val installId = install.installId
        assertTrue(fake.writes.any { it.op == FakeFirestore.Op.SET && it.path == "users/$UID/devices/$installId" })
        assertEquals("$UID@${DateUtils.today()}", install.registration)
    }

    @Test
    fun `another install seen in the last 60 days turns the own listeners on, an older one does not`() {
        noParents()
        fake.seed("users/$UID/devices/old", mapOf("lastSeen" to System.currentTimeMillis() - 61 * DAY))
        fake.emit("users/$UID/devices")
        assertEquals(false, syncService.ownRecordsListened.value)

        fake.seed("users/$UID/devices/tablet", mapOf("lastSeen" to System.currentTimeMillis() - DAY))
        fake.emit("users/$UID/devices")

        assertEquals(true, syncService.ownRecordsListened.value)
        assertEquals(MARK_COLLECTIONS.map { "marks/$UID/$it" }.toSet(), ownListenerPaths().toSet())
    }

    @Test
    fun `the last parent leaving with no other install ends the own listeners and empties the mirror`() {
        fake.seed("users/$UID/linkedParents/par")
        fake.emit("users/$UID/linkedParents")
        fake.emit("users/$UID/devices")
        assertEquals(true, syncService.ownRecordsListened.value)
        fake.seed("marks/$UID/symptomMarks/1", mapOf("date" to "2026-05-02"))
        fake.emit("marks/$UID/symptomMarks")
        assertEquals(listOf("2026-05-02"), syncService.remoteOwnSymptomMarks.value.map { it.date })

        fake.remove("users/$UID/linkedParents/par")
        fake.emit("users/$UID/linkedParents")

        assertEquals(false, syncService.ownRecordsListened.value)
        assertTrue(ownListenerPaths().isEmpty())
        assertTrue(syncService.remoteOwnSymptomMarks.value.isEmpty())
        assertTrue("an emptied mirror deletes nothing from Room", wipe.ownDeletions.isEmpty())
    }

    @Test
    fun `a failed own listener comes back after its backoff, a given-up one on the foreground, a waiting one on reload`() {
        withParent()
        val path = "marks/$UID/symptomMarks"

        fake.emitError(path, FakeFirestore.permissionDenied())
        assertEquals(0, active(path))
        testScope.advanceTimeBy(ListenerRetry.BASE_DELAY_MS)
        testScope.runCurrent()
        assertEquals(1, active(path))

        repeat(ListenerRetry.MAX_ATTEMPTS) {
            fake.emitError(path, FakeFirestore.permissionDenied())
            testScope.advanceTimeBy(ListenerRetry.MAX_DELAY_MS)
            testScope.runCurrent()
        }
        assertEquals(0, active(path))
        syncService.retryGivenUpListeners()
        assertEquals(1, active(path))

        fake.emitError(path, FakeFirestore.permissionDenied())
        assertEquals(0, active(path))
        syncService.reloadOwnData()
        assertEquals(1, active(path))
    }

    @Test
    fun `a link snapshot leaves an own listener that waits for its retry to the retry`() {
        withParent()
        val path = "marks/$UID/diaryEntries"
        fake.emitError(path, FakeFirestore.permissionDenied())

        fake.emit("users/$UID/linkedParents", fromCache = true)
        fake.emit("users/$UID/linkedParents")

        assertEquals(0, active(path))
        testScope.advanceTimeBy(ListenerRetry.BASE_DELAY_MS)
        testScope.runCurrent()
        assertEquals(1, active(path))
    }

    @Test
    fun `a uid switch empties the own mirror at once and no registration of the old account survives`() {
        withParent()
        fake.seed("marks/$UID/symptomMarks/1", mapOf("date" to "2026-05-02"))
        fake.emit("marks/$UID/symptomMarks")
        fake.emitError("marks/$UID/symptomMarks", FakeFirestore.permissionDenied())
        val result = mockk<AuthResult>()
        every { result.user } returns user(OTHER)
        every { auth.signInAnonymously() } returns Tasks.forResult(result)

        syncService.signOutAndRestore()

        assertEquals(OTHER, syncService.currentUid.value)
        assertTrue(syncService.remoteOwnSymptomMarks.value.isEmpty())
        testScope.advanceTimeBy(ListenerRetry.MAX_DELAY_MS)
        testScope.runCurrent()
        assertTrue(fake.activeListenerPaths.none { it.startsWith("marks/$UID/") || it.startsWith("users/$UID/") })
    }

    @Test
    fun `a mark the parent wrote is kept in Room and is not taken away by the unlink (6_10)`() {
        withParent()
        fake.seed("marks/$UID/symptomMarks/7", mapOf("date" to "2026-10-17", "createdAt" to 7L, "updatedAt" to 70L))
        fake.emit("marks/$UID/symptomMarks")
        assertEquals(listOf(7L), wipe.adopted.filterIsInstance<SymptomMark>().map { it.id })

        fake.remove("users/$UID/linkedParents/par")
        fake.emit("users/$UID/linkedParents")

        assertTrue("the mirror is emptied", syncService.remoteOwnSymptomMarks.value.isEmpty())
        assertTrue("the kept row is not swept", wipe.ownDeletions.isEmpty())
    }

    @Test
    fun `a mark deleted on the other phone leaves this phone's Room, a record still on the server stays`() {
        withParent()
        fake.seed("marks/$UID/symptomMarks/1", mapOf("date" to "2026-05-01", "createdAt" to 1L))
        fake.seed("marks/$UID/symptomMarks/2", mapOf("date" to "2026-05-02", "createdAt" to 2L))
        fake.emit("marks/$UID/symptomMarks", fromCache = true)
        fake.remove("marks/$UID/symptomMarks/2")
        fake.emit("marks/$UID/symptomMarks")

        assertEquals(listOf(listOf(OwnMarkIdentity(2L, "2026-05-02", 2L))), wipe.ownDeletions)
    }

    @Test
    fun `the other phone's tap removes this phone's mark and its undo brings it back`() {
        withParent()
        val mark = SymptomMark(id = 6L, date = "2026-05-06", createdAt = 6L)
        wipe.swept = { SweptOwnRecord(it, mark = mark) }
        fake.seed("marks/$UID/symptomMarks/6", mapOf("date" to "2026-05-06", "createdAt" to 6L))
        fake.emit("marks/$UID/symptomMarks")

        fake.remove("marks/$UID/symptomMarks/6")
        fake.emit("marks/$UID/symptomMarks")
        assertEquals(listOf(listOf(OwnMarkIdentity(6L, "2026-05-06", 6L))), wipe.ownDeletions)

        fake.seed("marks/$UID/symptomMarks/6", mapOf("date" to "2026-05-06", "createdAt" to 6L, "updatedAt" to 99L))
        fake.emit("marks/$UID/symptomMarks")
        assertEquals(listOf(mark), wipe.restored.map { it.mark })
    }

    @Test
    fun `an account deletion removes this install's device document and forgets its registration`() = kotlinx.coroutines.test.runTest {
        noParents()
        val installId = install.installId
        assertTrue(fake.data("users/$UID/devices/$installId") != null)

        syncService.deleteAccount()

        assertEquals(null, fake.data("users/$UID/devices/$installId"))
        assertEquals("", install.registration)
    }

    private fun noParents() = fake.emit("users/$UID/linkedParents")

    private fun withParent() {
        fake.seed("users/$UID/linkedParents/par")
        fake.emit("users/$UID/linkedParents")
        fake.emit("users/$UID/devices")
        assertEquals(true, syncService.ownRecordsListened.value)
    }

    private fun ownListenerPaths() = fake.activeListenerPaths.filter { it.startsWith("marks/$UID/") }

    private fun active(path: String) = fake.activeListenerPaths.count { it == path }

    private fun user(uid: String) = mockk<FirebaseUser>(relaxed = true).also {
        every { it.uid } returns uid
        every { it.isAnonymous } returns true
    }

    private companion object {
        const val UID = "u1"
        const val OTHER = "u2"
        const val DAY = 86_400_000L
    }
}
