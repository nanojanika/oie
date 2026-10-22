package ee.nano.testsupport

import android.content.Context
import ee.nano.domain.model.MedicationEntry
import ee.nano.notification.MedicationReminderScheduler
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import org.junit.Assert.assertEquals
import org.junit.Test

class FakeMedicationReminderSchedulerTest {

    @Test
    fun `a course cancel reaches the same keys as the real scheduler`() {
        val courses = listOf(
            MedicationEntry(id = 5L, medicationId = 3L, startDate = "2026-08-20"),
            MedicationEntry(id = 7L, medicationId = 3L, startDate = "2026-08-20", remoteId = 900L, targetUid = "child-1"),
            MedicationEntry(id = 900L, medicationId = 3L, startDate = "2026-08-20", remoteId = 900L),
        )
        val schedulerKeys = mutableListOf<Pair<Long, String?>>()
        val scheduler = spyk(
            MedicationReminderScheduler(mockk<Context>(relaxed = true), mockk(), mockk(), TestClock("2026-08-20T06:00:00Z"), mockk())
        )
        every { scheduler.cancelReminder(any<Long>(), any()) } answers {
            schedulerKeys += firstArg<Long>() to secondArg<String?>()
        }
        courses.forEach { scheduler.cancelReminder(it) }
        val fake = FakeMedicationReminderScheduler()

        courses.forEach { fake.cancelReminder(it) }

        assertEquals(listOf(5L to null, 900L to "child-1", 7L to "child-1", 900L to null), schedulerKeys)
        assertEquals(schedulerKeys, fake.cancelledKeys)
    }
}
