package ee.nano.sync

import android.content.Context
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakeFirebaseProvider
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.FakeLocalDataWipe
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.syncService
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class SyncServiceChildRequestListenerRetryTest {

    @get:Rule
    val appLog = AppLogRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val context = mockk<Context>(relaxed = true)
    private val profileStore = mockk<UserProfileStore>(relaxed = true)
    private val testScope = TestScope(UnconfinedTestDispatcher())
    private val fake = FakeFirestore()
    private val medications = FakeMedicationRepository()
    private lateinit var syncService: SyncService

    @Before
    fun setup() {
        mockkStatic(FieldValue::class)
        every { FieldValue.serverTimestamp() } returns mockk()
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
        every { profileStore.get() } returns UserProfile()
        every { context.noBackupFilesDir } returns folder.root
        val auth = mockk<FirebaseAuth>(relaxed = true)
        val user = mockk<FirebaseUser>(relaxed = true)
        every { user.uid } returns UID
        every { user.isAnonymous } returns true
        every { auth.currentUser } returns user
        syncService = syncService(
            context = context,
            scope = testScope,
            profileStore = profileStore,
            medications = medications,
            localDataWipe = FakeLocalDataWipe(medications = medications),
            reminders = FakeMedicationReminderScheduler(),
            firebase = FakeFirebaseProvider.online(auth, fake.db)
        )
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class, FieldValue::class)
    }

    @Test
    fun `a deletion request listener refused at link time comes back and shows the request sent after the link`() {
        linkChild()
        fake.emitError("accountDeletionRequests/$KID", FakeFirestore.permissionDenied())
        fake.emitError("roleChangeRequests/$KID", FakeFirestore.permissionDenied())
        fake.seed("accountDeletionRequests/$KID", mapOf("nickname" to "Mia", "avatar" to "🐰"))

        testScope.testScheduler.advanceTimeBy(ListenerRetry.BASE_DELAY + 1.milliseconds)
        testScope.runCurrent()
        fake.emit("accountDeletionRequests/$KID")
        testScope.runCurrent()

        assertEquals(listOf(KID), syncService.accountDeletionRequests.value.map { it.uid })
    }

    @Test
    fun `a role change request listener refused at link time comes back and shows the request sent after the link`() {
        linkChild()
        fake.emitError("accountDeletionRequests/$KID", FakeFirestore.permissionDenied())
        fake.emitError("roleChangeRequests/$KID", FakeFirestore.permissionDenied())
        fake.seed("roleChangeRequests/$KID", mapOf("nickname" to "Mia", "avatar" to "🐰"))

        testScope.testScheduler.advanceTimeBy(ListenerRetry.BASE_DELAY + 1.milliseconds)
        testScope.runCurrent()
        fake.emit("roleChangeRequests/$KID")
        testScope.runCurrent()

        assertEquals(listOf(KID), syncService.roleChangeRequests.value.map { it.uid })
    }

    @Test
    fun `a child unlinked before the retry gets no request listener again`() {
        linkChild()
        fake.emitError("accountDeletionRequests/$KID", FakeFirestore.permissionDenied())
        fake.remove("users/$UID/linkedChildren/$KID")
        fake.emit("users/$UID/linkedChildren")
        testScope.runCurrent()
        fake.seed("accountDeletionRequests/$KID", mapOf("nickname" to "Mia", "avatar" to "🐰"))

        testScope.testScheduler.advanceTimeBy(ListenerRetry.MAX_DELAY)
        testScope.runCurrent()
        fake.emit("accountDeletionRequests/$KID")
        testScope.runCurrent()

        assertTrue(syncService.accountDeletionRequests.value.isEmpty())
    }

    private fun linkChild() {
        fake.seed("users/$UID/linkedChildren/$KID", mapOf("nickname" to "Mia"))
        fake.emit("users/$UID/linkedChildren")
        testScope.runCurrent()
    }

    private companion object {
        const val UID = "parent"
        const val KID = "kid"
    }
}
