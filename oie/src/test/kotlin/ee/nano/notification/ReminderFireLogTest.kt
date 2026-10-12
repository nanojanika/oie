package ee.nano.notification

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import ee.nano.domain.model.MedicationEntry
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.TestClock
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ReminderFireLogTest {

    private val context: Application get() = ApplicationProvider.getApplicationContext()

    private val scheduler by lazy {
        MedicationReminderScheduler(context, mockk(relaxed = true), mockk(relaxed = true), TestClock("2026-10-10T08:00:00Z"), CoroutineScope(Job()))
    }

    @Before
    fun clearLog() {
        context.getSharedPreferences(ReminderFireLog.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun `forget drops only that person's course`() {
        ReminderFireLog.record(context, null, 7L, 100L)
        ReminderFireLog.record(context, "kid", 7L, 200L)
        ReminderFireLog.record(context, null, 8L, 300L)

        ReminderFireLog.forget(context, null, 7L)

        assertNull(ReminderFireLog.lastFired(context, null, 7L))
        assertEquals(200L, ReminderFireLog.lastFired(context, "kid", 7L))
        assertEquals(300L, ReminderFireLog.lastFired(context, null, 8L))
        assertEquals(setOf("kid|7", "self|8"), prefs().all.keys)
        ReminderFireLog.forget(context, "", 8L)
        assertEquals(setOf("kid|7"), prefs().all.keys)
    }

    @Test
    fun `forgetPerson drops every course of that person only, and clear drops everything`() {
        ReminderFireLog.record(context, "kid", 7L, 100L)
        ReminderFireLog.record(context, "kid", 900L, 200L)
        ReminderFireLog.record(context, "kid2", 7L, 300L)
        ReminderFireLog.record(context, null, 7L, 400L)

        ReminderFireLog.forgetPerson(context, "kid")
        assertEquals(setOf("kid2|7", "self|7"), prefs().all.keys)

        ReminderFireLog.forgetPerson(context, "nobody")
        assertEquals(setOf("kid2|7", "self|7"), prefs().all.keys)

        ReminderFireLog.clear(context)
        assertEquals(emptySet<String>(), prefs().all.keys)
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
