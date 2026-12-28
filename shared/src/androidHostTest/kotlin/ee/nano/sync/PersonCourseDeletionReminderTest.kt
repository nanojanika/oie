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
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SyncState
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakeFirebaseProvider
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.FakeLocalDataWipe
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.syncService
import ee.nano.util.DateUtils
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class PersonCourseDeletionReminderTest {

    @get:Rule
    val appLog = AppLogRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val context = mockk<Context>(relaxed = true)
    private val profileStore = mockk<UserProfileStore>(relaxed = true)
    private val testScope = TestScope(UnconfinedTestDispatcher())
    private val auth = mockk<FirebaseAuth>(relaxed = true)
    private val fake = FakeFirestore()
    private val medications = FakeMedicationRepository()
    private val reminders = FakeMedicationReminderScheduler()
    private val wipe = FakeLocalDataWipe(medications = medications)
    private lateinit var syncService: SyncService

    @Before
    fun setup() {
        mockkStatic(FieldValue::class)
        every { FieldValue.serverTimestamp() } returns mockk()
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
        every { profileStore.get() } returns UserProfile()
        every { context.noBackupFilesDir } returns folder.root
        val user = mockk<FirebaseUser>(relaxed = true)
        every { user.uid } returns UID
        every { user.isAnonymous } returns true
        every { auth.currentUser } returns user
        syncService = syncService(
            context = context,
            scope = testScope,
            profileStore = profileStore,
            medications = medications,
            localDataWipe = wipe,
            reminders = reminders,
            firebase = FakeFirebaseProvider.online(auth, fake.db)
        )
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class, FieldValue::class)
    }

    @Test
    fun `a child's course deleted on another device leaves Room, so the next Room re-plan arms nothing for it`() {
        val root = linkChild()
        adoptCourse(root)
        assertEquals(listOf(COURSE to KID), roomReplan().map { it.remoteId to it.targetUid })

        fake.remove("$root/medicationEntries/$COURSE")
        fake.emit("$root/medicationEntries")
        testScope.runCurrent()

        assertEquals(emptyList<MedicationEntry>(), roomReplan())
        assertTrue(reminders.cancelledKeys.contains(COURSE to KID))
    }

    @Test
    fun `a cache snapshot without the course deletes nothing and keeps its alarm`() {
        val root = linkChild()
        adoptCourse(root)

        fake.remove("$root/medicationEntries/$COURSE")
        fake.emit("$root/medicationEntries", fromCache = true)
        testScope.runCurrent()

        assertEquals(listOf(COURSE), roomReplan().map { it.remoteId })
        assertFalse(reminders.cancelledKeys.contains(COURSE to KID))
        assertTrue(wipe.targetCourseDeletions.isEmpty())
    }

    @Test
    fun `an unsent edit of the course stays in Room`() = runBlocking {
        val root = linkChild()
        adoptCourse(root)
        val row = medications.entries.single()
        medications.updateMedicationEntry(row.copy(syncState = SyncState.PENDING))

        fake.remove("$root/medicationEntries/$COURSE")
        fake.emit("$root/medicationEntries")
        testScope.runCurrent()

        assertEquals(listOf(row.id), medications.entries.map { it.id })
        assertEquals(1, wipe.targetCourseDeletions.size)
    }

    @Test
    fun `a Room row under the course's id but of another course stays`() = runBlocking {
        val root = linkChild()
        fake.seed("$root/medicationEntries/$COURSE", mapOf("medicationId" to RECORD, "startDate" to "2026-01-01", "createdAt" to CREATED))
        fake.emit("$root/medicationEntries")
        medications.insertMedicationWithFreshId(MedicationRecord(id = RECORD, name = "Telfast"))
        val other = medications.insertMedicationEntryWithFreshId(
            MedicationEntry(medicationId = RECORD, startDate = "2026-02-01", createdAt = 555L, remoteId = COURSE, targetUid = KID, reminderEnabled = true)
        )

        fake.remove("$root/medicationEntries/$COURSE")
        fake.emit("$root/medicationEntries")
        testScope.runCurrent()

        assertEquals(listOf(other.id), medications.entries.map { it.id })
        assertEquals(1, wipe.targetCourseDeletions.size)
    }

    @Test
    fun `a managed person's course deleted on another device leaves Room too`() {
        fake.seed("users/$UID/dependents/$DEP", mapOf("nickname" to "Vanaema"))
        fake.emit("users/$UID/dependents")
        val root = "marks/$UID/dependents/$DEP"
        adoptCourse(root)
        assertEquals(listOf(COURSE to DEP), roomReplan().map { it.remoteId to it.targetUid })

        fake.remove("$root/medicationEntries/$COURSE")
        fake.emit("$root/medicationEntries")
        testScope.runCurrent()

        assertEquals(emptyList<MedicationEntry>(), roomReplan())
        assertTrue(reminders.cancelledKeys.contains(COURSE to DEP))
    }

    @Test
    fun `a failed listener's last list and a forgotten person delete nothing through this path`() {
        val root = linkChild()
        adoptCourse(root)
        fake.remove("$root/medicationEntries/$COURSE")
        fake.emitError("$root/medicationEntries", FakeFirestore.permissionDenied())
        testScope.runCurrent()
        assertTrue("a listen error proves nothing", wipe.targetCourseDeletions.isEmpty())
        assertFalse(KID in syncService.personCourses.courses.value)
        assertEquals(1, appLog.count(TAG) { it.startsWith("A person's courses listener failed") })

        fake.remove("users/$UID/linkedChildren/$KID")
        fake.emit("users/$UID/linkedChildren")
        testScope.runCurrent()
        assertTrue("the unlink wipes on its own path", wipe.targetCourseDeletions.isEmpty())
        assertEquals(1, appLog.count(TAG) { it.startsWith("A person's courses are no longer listened to") })
    }

    @Test
    fun `a failed delete is logged and the next server snapshot tries again`() {
        val root = linkChild()
        adoptCourse(root)
        wipe.nextTargetCourseFailure = IllegalStateException("database locked")

        fake.remove("$root/medicationEntries/$COURSE")
        fake.emit("$root/medicationEntries")
        testScope.runCurrent()
        assertEquals(listOf(COURSE), roomReplan().map { it.remoteId })
        assertEquals(1, appLog.count("PersonCourseDeletions") { it.contains("failed") })

        fake.seed("$root/medicationEntries/10", mapOf("medicationId" to RECORD, "startDate" to "2026-01-01"))
        fake.emit("$root/medicationEntries")
        testScope.runCurrent()
        assertEquals(emptyList<MedicationEntry>(), roomReplan())
    }

    @Test
    fun `a replan retries a failed delete`() {
        val root = linkChild()
        adoptCourse(root)
        wipe.nextTargetCourseFailure = IllegalStateException("database locked")
        fake.remove("$root/medicationEntries/$COURSE")
        fake.emit("$root/medicationEntries")
        testScope.runCurrent()
        assertEquals(listOf(COURSE), roomReplan().map { it.remoteId })

        syncService.rescheduleSyncedReminders()
        testScope.runCurrent()

        assertEquals(emptyList<MedicationEntry>(), roomReplan())
    }

    @Test
    fun `a managed person's failed listener and removal elsewhere stop this path, each logged`() {
        fake.seed("users/$UID/dependents/$DEP", mapOf("nickname" to "Vanaema"))
        fake.emit("users/$UID/dependents")
        val root = "marks/$UID/dependents/$DEP"
        adoptCourse(root)
        assertTrue(DEP in syncService.personCourses.courses.value)

        fake.emitError("$root/medicationEntries", FakeFirestore.permissionDenied())
        assertFalse(DEP in syncService.personCourses.courses.value)
        assertEquals(1, appLog.count(TAG) { it.startsWith("A person's courses listener failed") })

        fake.remove("users/$UID/dependents/$DEP")
        fake.emit("users/$UID/dependents")
        testScope.runCurrent()
        assertEquals(1, appLog.count(TAG) { it.startsWith("A person's courses are no longer listened to") })
        assertTrue(wipe.targetCourseDeletions.isEmpty())
    }

    @Test
    fun `a sign-out forgets every person's courses`() {
        val root = linkChild()
        adoptCourse(root)
        val result = mockk<AuthResult>()
        val other = mockk<FirebaseUser>(relaxed = true)
        every { other.uid } returns "other"
        every { result.user } returns other
        every { auth.signInAnonymously() } returns Tasks.forResult(result)

        syncService.signOutAndRestore()

        assertTrue(syncService.personCourses.courses.value.isEmpty())
        assertTrue(appLog.count(TAG, "No person's courses are listened to any more") >= 1)
    }

    private fun linkChild(): String {
        fake.seed("users/$UID/linkedChildren/$KID", mapOf("nickname" to "Mia"))
        fake.emit("users/$UID/linkedChildren")
        return "marks/$KID"
    }

    private fun adoptCourse(root: String, createdAt: Long = CREATED) {
        fake.seed("$root/medicationRecords/$RECORD", mapOf("name" to "Aerius", "isCustom" to true))
        fake.seed(
            "$root/medicationEntries/$COURSE",
            mapOf(
                "medicationId" to RECORD, "startDate" to DateUtils.today(), "reminderEnabled" to true,
                "reminderTime" to "23:59", "createdAt" to createdAt
            )
        )
        fake.emit("$root/medicationRecords")
        fake.emit("$root/medicationEntries")
        testScope.runCurrent()
    }

    private fun roomReplan(): List<MedicationEntry> = runBlocking {
        medications.getActiveMedicationEntries(DateUtils.today()).filter { it.reminderEnabled }
    }

    private companion object {
        const val UID = "parent"
        const val KID = "kid"
        const val TAG = "PersonCourseDeletions"
        const val DEP = "dep"
        const val COURSE = 9L
        const val RECORD = 5L
        const val CREATED = 100L
    }
}
