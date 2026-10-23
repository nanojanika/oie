package ee.nano.notification

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import ee.nano.domain.model.MedicationEntry
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.virtualTimeAppScope
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ReminderFireLogAndroidTest {

    private val context: Application get() = ApplicationProvider.getApplicationContext()

    private val scheduler by lazy {
        MedicationReminderScheduler(context, mockk(relaxed = true), mockk(relaxed = true), TestClock("2026-10-10T08:00:00Z"), virtualTimeAppScope())
    }

    @Before
    fun clearLog() {
        context.getSharedPreferences(ReminderFireLog.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun `the scheduler forgets a removed person's records and, on the wipe, all of them`() {
        ReminderFireLog.record(context, "dep", 7L, 100L)
        ReminderFireLog.record(context, null, 8L, 200L)

        scheduler.cancelRemovedPersonReminders("dep", setOf(7L))
        assertEquals(setOf("self|8"), prefs().all.keys)

        scheduler.forgetAllReminders()
        assertEquals(emptySet<String>(), prefs().all.keys)
    }

    @Test
    fun `cancelling a deleted adopted course forgets its canonical and room id records`() {
        val adopted = MedicationEntry(id = 5L, medicationId = 3L, startDate = "2026-10-01", remoteId = 900L, targetUid = "kid")
        ReminderFireLog.record(context, "kid", 900L, 100L)
        ReminderFireLog.record(context, "kid", 5L, 50L)
        ReminderFireLog.record(context, "kid", 6L, 60L)

        scheduler.cancelDeletedReminder(adopted)

        assertEquals(setOf("kid|6"), prefs().all.keys)
    }

    @Test
    fun `a plain cancel, as an edit makes, keeps the record the replan reads`() {
        val course = MedicationEntry(id = 5L, medicationId = 3L, startDate = "2026-10-01")
        ReminderFireLog.record(context, null, 5L, 100L)

        scheduler.cancelReminder(course)

        assertEquals(100L, ReminderFireLog.lastFired(context, null, 5L))
    }

    private fun prefs() = context.getSharedPreferences(ReminderFireLog.PREFS, Context.MODE_PRIVATE)
}
