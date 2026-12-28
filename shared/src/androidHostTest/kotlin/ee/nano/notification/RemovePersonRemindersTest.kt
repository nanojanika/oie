package ee.nano.notification

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.testsupport.FakePersonCacheRepository
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.virtualTimeAppScope
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class RemovePersonRemindersTest {

    private val context: Application get() = ApplicationProvider.getApplicationContext()
    private val medications = mockk<IMedicationRepository>(relaxed = true)
    private val scheduler by lazy {
        MedicationReminderScheduler(context, medications, mockk(relaxed = true), TestClock("2026-10-10T08:00:00Z"), virtualTimeAppScope())
    }

    @Before
    fun clearLog() {
        context.getSharedPreferences(ReminderFireLog.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun `the person's courses are cancelled under their room and remote ids, then the rows are removed`() = runTest {
        coEvery {
            medications.getAllMedicationEntriesTarget("kid")
        } returns listOf(MedicationEntry(id = 5, medicationId = 1, startDate = DAY, targetUid = "kid", remoteId = 900))
        ReminderFireLog.record(context, "kid", 900L, 100L)
        ReminderFireLog.record(context, "dep", 7L, 200L)
        var removed = false

        scheduler.removePersonWithReminders("kid") { removed = true }

        assertTrue(removed)
        assertEquals(
            "the person's delivered reminders are forgotten",
            setOf("dep|7"),
            context.getSharedPreferences(ReminderFireLog.PREFS, Context.MODE_PRIVATE).all.keys
        )
    }

    @Test
    fun `a replan asked for during a removal reads room only after the rows are gone`() = runTest {
        coEvery { medications.getActiveMedicationEntries(any()) } returns emptyList()
        coEvery { medications.getAllMedicationsUnfilteredOnce() } returns emptyList()
        val rowsGone = CompletableDeferred<Unit>()
        val removal = launch { scheduler.removePersonWithReminders("kid") { rowsGone.await() } }
        runCurrent()

        val replan = launch { scheduler.rescheduleAllRemindersAndAwait() }
        runCurrent()
        coVerify(exactly = 0) { medications.getActiveMedicationEntries(any()) }

        rowsGone.complete(Unit)
        removal.join()
        replan.join()
        coVerify(exactly = 1) { medications.getActiveMedicationEntries(any()) }
    }

    @Test
    fun `a replan from room arms no course of a dependent held after a remote removal`() = runTest {
        val cache = FakePersonCacheRepository().apply { holdRemovedDependent("held", 1L) }
        val replanning = MedicationReminderScheduler(context, medications, cache, TestClock("2026-10-10T08:00:00Z"), virtualTimeAppScope())
        coEvery { medications.getActiveMedicationEntries(any()) } returns listOf(
            MedicationEntry(id = 5, medicationId = 1, startDate = DAY, targetUid = "held", reminderEnabled = true, reminderTime = "20:00"),
            MedicationEntry(id = 6, medicationId = 1, startDate = DAY, targetUid = "dep", reminderEnabled = true, reminderTime = "20:00"),
        )
        coEvery { medications.getAllMedicationsUnfilteredOnce() } returns emptyList()

        replanning.rescheduleAllRemindersAndAwait()

        val alarms = Shadows.shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms
        assertEquals("only the listed dependent's course", 1, alarms.size)
    }

    private companion object {
        const val DAY = "2026-10-10"
    }
}
