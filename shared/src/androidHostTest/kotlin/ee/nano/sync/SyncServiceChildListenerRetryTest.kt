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
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class SyncServiceChildListenerRetryTest {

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
    fun `a child's course listeners refused at link time come back after one retry and deliver the courses`() {
        val root = linkChild()
        fake.emitError("$root/medicationEntries", FakeFirestore.permissionDenied())
        fake.emitError("$root/medicationRecords", FakeFirestore.permissionDenied())
        seedCourse(root)

        testScope.testScheduler.advanceTimeBy(ListenerRetry.BASE_DELAY + 1.milliseconds)
        testScope.runCurrent()
        fake.emit("$root/medicationRecords")
        fake.emit("$root/medicationEntries")
        testScope.runCurrent()

        assertEquals(listOf(COURSE), syncService.childrenMedicationEntries.value[KID].orEmpty().map { it.remoteId ?: it.id })
        assertEquals(listOf("Aerius"), syncService.childrenMedicationRecords.value[KID].orEmpty().map { it.name })
    }

    @Test
    fun `a child unlinked before the retry is not listened to again`() {
        val root = linkChild()
        fake.emitError("$root/medicationEntries", FakeFirestore.permissionDenied())
        fake.remove("users/$UID/linkedChildren/$KID")
        fake.emit("users/$UID/linkedChildren")
        testScope.runCurrent()
        seedCourse(root)

        testScope.testScheduler.advanceTimeBy(ListenerRetry.MAX_DELAY)
        testScope.runCurrent()
        fake.emit("$root/medicationEntries")
        testScope.runCurrent()

        assertFalse(KID in syncService.childrenMedicationEntries.value)
    }

    private fun linkChild(): String {
        fake.seed("users/$UID/linkedChildren/$KID", mapOf("nickname" to "Mia"))
        fake.emit("users/$UID/linkedChildren")
        testScope.runCurrent()
        return "marks/$KID"
    }

    private fun seedCourse(root: String) {
        fake.seed("$root/medicationRecords/$RECORD", mapOf("name" to "Aerius", "isCustom" to true))
        fake.seed("$root/medicationEntries/$COURSE", mapOf("medicationId" to RECORD, "startDate" to "2026-10-20"))
    }

    private companion object {
        const val UID = "parent"
        const val KID = "kid"
        const val COURSE = 9L
        const val RECORD = 5L
    }
}
