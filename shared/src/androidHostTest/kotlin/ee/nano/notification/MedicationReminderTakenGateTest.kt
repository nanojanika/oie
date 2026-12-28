package ee.nano.notification

import ee.nano.testsupport.receiverDatabase
import ee.nano.testsupport.receiverProfileStore
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.daysAgo
import io.mockk.coVerifyOrder
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.sync.RemoteDeleteQueue
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.UserProfile
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.SyncAuthState
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.startReceiverGraph
import ee.nano.testsupport.stopReceiverGraph
import ee.nano.util.DateUtils
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class MedicationReminderTakenGateTest {

    private lateinit var app: Application
    private lateinit var originalZone: TimeZone
    private val syncAuth = mockk<SyncAuthState>(relaxed = true)
    private val linkedChildren = mockk<LinkedChildrenData>(relaxed = true)
    private val medicationWrites = mockk<MedicationRemoteWrites>(relaxed = true)
    private val clock = TestClock("2026-06-15T08:00:00Z")

    @Before
    fun setUp() {
        originalZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Tallinn"))
        app = ApplicationProvider.getApplicationContext()
        startReceiverGraph(app, clock)
        every { syncAuth.currentUid } returns MutableStateFlow(PARENT)
        coEvery { syncAuth.awaitCurrentUid(any()) } returns PARENT
    }

    @After
    fun tearDown() {
        stopReceiverGraph()
        TimeZone.setDefault(originalZone)
    }

    @Test
    fun `taken for a closed child's course stores nothing, uploads nothing and reports the rejection`() {
        val entryId = childCourse()
        coEvery { linkedChildren.isInactiveLinkedChild(CHILD) } returns true
        val today = DateUtils.today(clock)

        runBlocking { recordReminderTaken(app, ReminderCourseRef(entryId), CHILD, sync = TakenActionSync(syncAuth, linkedChildren, medicationWrites)) }

        assertNull(runBlocking { dao().getMedicationTakenLogForDate(entryId, today, CHILD) })
        coVerify(exactly = 0) { medicationWrites.uploadMedicationTakenLogAwait(any(), any()) }
        verify(exactly = 1) { medicationWrites.reportWriteRejected() }
    }

    @Test
    fun `taken for an open child's one-day course queues its completion, status only, under its remote id, before the room write`() {
        val entryId = runBlocking {
            val medId = dao().insertMedication(MedicationRecord(name = "Zyrtec"))
            val today = DateUtils.today(clock)
            dao().insertMedicationEntry(
                MedicationEntry(medicationId = medId, startDate = today, endDate = today, targetUid = CHILD, remoteId = 900L, updatedAt = 33L)
            )
        }
        coEvery { linkedChildren.isInactiveLinkedChild(CHILD) } returns false
        val remoteDeletes = mockk<RemoteDeleteQueue>(relaxed = true)
        var statusWhenQueued: MedicationStatus? = null
        coEvery { remoteDeletes.queueStatusChange(900L, MedicationStatus.COMPLETED, 33L, CHILD) } coAnswers {
            statusWhenQueued = dao().getMedicationEntry(entryId)?.status
        }

        runBlocking {
            recordReminderTaken(
                app,
                ReminderCourseRef(entryId, remoteId = 900L),
                CHILD,
                sync = TakenActionSync(syncAuth, linkedChildren, medicationWrites, remoteDeletes)
            )
        }

        assertEquals(MedicationStatus.COMPLETED, runBlocking { dao().getMedicationEntry(entryId) }?.status)
        assertEquals("queued while Room still held the old status", MedicationStatus.ACTIVE, statusWhenQueued)
        coVerify(exactly = 1) { remoteDeletes.queueStatusChange(any(), any(), any(), any()) }
        verify(exactly = 0) { medicationWrites.uploadMedicationEntry(any(), any(), any()) }
    }

    @Test
    fun `without the sync roles a one-day course is still completed in room`() {
        val entryId = runBlocking {
            val medId = dao().insertMedication(MedicationRecord(name = "Zyrtec"))
            val today = DateUtils.today(clock)
            dao().insertMedicationEntry(MedicationEntry(medicationId = medId, startDate = today, endDate = today))
        }

        runBlocking { recordReminderTaken(app, ReminderCourseRef(entryId), null, sync = TakenActionSync()) }

        assertEquals(MedicationStatus.COMPLETED, runBlocking { dao().getMedicationEntry(entryId) }?.status)
    }

    @Test
    fun `taken for an open child's course is stored and a refused upload is reported`() {
        val entryId = childCourse()
        coEvery { linkedChildren.isInactiveLinkedChild(CHILD) } returns false
        coEvery { medicationWrites.uploadMedicationTakenLogAwait(CHILD, any()) } throws FakeFirestore.permissionDenied()
        val today = DateUtils.today(clock)

        runBlocking { recordReminderTaken(app, ReminderCourseRef(entryId), CHILD, sync = TakenActionSync(syncAuth, linkedChildren, medicationWrites)) }

        assertEquals(clock.nowMillis(), runBlocking { dao().getMedicationTakenLogForDate(entryId, today, CHILD) }?.takenAt)
        coVerify(exactly = 1) { medicationWrites.uploadMedicationTakenLogAwait(CHILD, match { it.takenAt == clock.nowMillis() }) }
        verify(exactly = 1) { medicationWrites.reportWriteRejected() }
    }

    @Test
    fun `before the list is known the cached closed flag decides, and nothing is written`() {
        val entryId = childCourse()
        profileStore().savePersonInactive(CHILD, true)
        coEvery { linkedChildren.isInactiveLinkedChild(CHILD) } returns null
        val today = DateUtils.today(clock)

        runBlocking { recordReminderTaken(app, ReminderCourseRef(entryId), CHILD, sync = TakenActionSync(syncAuth, linkedChildren, medicationWrites)) }

        assertNull(runBlocking { dao().getMedicationTakenLogForDate(entryId, today, CHILD) })
        coVerify(exactly = 0) { medicationWrites.uploadMedicationTakenLogAwait(any(), any()) }
        verify(exactly = 1) { medicationWrites.reportWriteRejected() }
    }

    @Test
    fun `a closed own account records nothing for its own course either`() {
        val entryId = runBlocking {
            val medId = dao().insertMedication(MedicationRecord(name = "Zyrtec"))
            dao().insertMedicationEntry(MedicationEntry(medicationId = medId, startDate = DateUtils.daysAgo(3)))
        }
        profileStore().save(UserProfile(isInactive = true))
        val today = DateUtils.today(clock)

        runBlocking { recordReminderTaken(app, ReminderCourseRef(entryId), null, sync = TakenActionSync(syncAuth, linkedChildren, medicationWrites)) }

        assertNull(runBlocking { dao().getMedicationTakenLogForDate(entryId, today, null) })
        coVerify(exactly = 0) { medicationWrites.uploadMedicationTakenLogAwait(any(), any()) }
        verify(exactly = 1) { medicationWrites.reportWriteRejected() }
    }

    @Test
    fun `an offline upload failure is not reported as a rejection`() {
        val entryId = childCourse()
        coEvery { linkedChildren.isInactiveLinkedChild(CHILD) } returns false
        coEvery { medicationWrites.uploadMedicationTakenLogAwait(CHILD, any()) } throws RuntimeException("offline")

        runBlocking { recordReminderTaken(app, ReminderCourseRef(entryId), CHILD, sync = TakenActionSync(syncAuth, linkedChildren, medicationWrites)) }

        verify(exactly = 0) { medicationWrites.reportWriteRejected() }
    }

    @Test
    fun `a taken fact recorded again drops its queued delete before the upload`() {
        val entryId = childCourse()
        coEvery { linkedChildren.isInactiveLinkedChild(CHILD) } returns false
        val remoteDeletes = mockk<RemoteDeleteQueue>(relaxed = true)
        val today = DateUtils.today(clock)

        runBlocking {
            recordReminderTaken(
                app,
                ReminderCourseRef(entryId),
                CHILD,
                sync = TakenActionSync(syncAuth, linkedChildren, medicationWrites, remoteDeletes)
            )
        }

        coVerifyOrder {
            remoteDeletes.dropRemoteDelete(PendingRemoteCleanup.KIND_DELETE_MEDICATION_TAKEN_LOG, medicationTakenFactId(entryId, today), CHILD)
            medicationWrites.uploadMedicationTakenLogAwait(CHILD, any())
        }
    }

    private fun childCourse(): Long = runBlocking {
        val medId = dao().insertMedication(MedicationRecord(name = "Zyrtec"))
        dao().insertMedicationEntry(
            MedicationEntry(medicationId = medId, startDate = DateUtils.daysAgo(3), targetUid = CHILD)
        )
    }

    private fun dao() = receiverDatabase().diaryDao()

    private fun profileStore(): UserProfileStore = receiverProfileStore()

    private companion object {
        const val CHILD = "child-uid"
        const val PARENT = "parent-uid"
    }
}
