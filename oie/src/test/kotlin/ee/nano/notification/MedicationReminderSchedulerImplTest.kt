package ee.nano.notification

import android.content.Context
import ee.nano.domain.model.MedicationEntry
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verifySequence
import org.junit.After
import org.junit.Before
import org.junit.Test

class MedicationReminderSchedulerImplTest {

    private val appContext = mockk<Context>()
    private val context = mockk<Context> { every { applicationContext } returns appContext }
    private val entry = MedicationEntry(id = 5L, medicationId = 3L, startDate = "2026-08-20", remoteId = 900L, targetUid = "child-1")

    @Before
    fun mockObject() {
        mockkObject(MedicationReminderScheduler)
        every { MedicationReminderScheduler.scheduleReminder(any(), any(), any(), any(), any()) } returns Unit
        every { MedicationReminderScheduler.cancelReminder(any(), any<Long>(), any()) } returns Unit
        every { MedicationReminderScheduler.cancelReminder(any(), any<MedicationEntry>()) } returns Unit
        every { MedicationReminderScheduler.cancelAndScheduleNext(any(), any(), any(), any(), any()) } returns Unit
        every { MedicationReminderScheduler.rescheduleAllReminders(any()) } returns Unit
    }

    @After
    fun unmockObject() = unmockkObject(MedicationReminderScheduler)

    @Test
    fun `every port call reaches the object with the application context and the same arguments`() {
        val port = MedicationReminderSchedulerImpl(context)

        port.scheduleReminder(entry, "Zyrtec", "Mari", isCustom = true)
        port.cancelReminder(7L, "child-1")
        port.cancelReminder(entry)
        port.cancelAndScheduleNext(entry, "Zyrtec", null, isCustom = false)
        port.rescheduleAllReminders()

        verifySequence {
            MedicationReminderScheduler.scheduleReminder(appContext, entry, "Zyrtec", "Mari", true)
            MedicationReminderScheduler.cancelReminder(appContext, 7L, "child-1")
            MedicationReminderScheduler.cancelReminder(appContext, entry)
            MedicationReminderScheduler.cancelAndScheduleNext(appContext, entry, "Zyrtec", null, false)
            MedicationReminderScheduler.rescheduleAllReminders(appContext)
        }
    }

    @Test
    fun `the port's defaults are the object's`() {
        val port = MedicationReminderSchedulerImpl(context)

        port.scheduleReminder(entry, "Zyrtec", isCustom = false)
        port.cancelReminder(7L)
        port.cancelAndScheduleNext(entry, "Zyrtec", isCustom = false)

        verifySequence {
            MedicationReminderScheduler.scheduleReminder(appContext, entry, "Zyrtec", null, false)
            MedicationReminderScheduler.cancelReminder(appContext, 7L, null)
            MedicationReminderScheduler.cancelAndScheduleNext(appContext, entry, "Zyrtec", null, false)
        }
    }
}
