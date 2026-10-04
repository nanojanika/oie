package ee.nano.testsupport

import android.content.Context
import ee.nano.domain.model.MedicationEntry
import ee.nano.notification.MedicationReminderScheduler
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.Assert.assertEquals
import org.junit.Test

class FakeMedicationReminderSchedulerTest {

    @Test
    fun `a course cancel reaches the same keys as the scheduler object`() {
        val courses = listOf(
            MedicationEntry(id = 5L, medicationId = 3L, startDate = "2026-08-20"),
            MedicationEntry(id = 7L, medicationId = 3L, startDate = "2026-08-20", remoteId = 900L, targetUid = "child-1"),
            MedicationEntry(id = 900L, medicationId = 3L, startDate = "2026-08-20", remoteId = 900L),
        )
        val objectKeys = mutableListOf<Pair<Long, String?>>()
        mockkObject(MedicationReminderScheduler)
        try {
            every { MedicationReminderScheduler.cancelReminder(any(), any<Long>(), any()) } answers {
                objectKeys += secondArg<Long>() to thirdArg<String?>()
            }
            courses.forEach { MedicationReminderScheduler.cancelReminder(mockk<Context>(), it) }
        } finally {
            unmockkObject(MedicationReminderScheduler)
        }
        val fake = FakeMedicationReminderScheduler()

        courses.forEach { fake.cancelReminder(it) }

        assertEquals(listOf(5L to null, 900L to "child-1", 7L to "child-1", 900L to null), objectKeys)
        assertEquals(objectKeys, fake.cancelledKeys)
    }
}
