package ee.nano.notification

import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationReminderTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class MedicationReminderTimeTest {

    @Test
    fun `strict boundaries accept only possible HH mm values`() {
        assertTrue(MedicationReminderTime.isValid("00:00"))
        assertTrue(MedicationReminderTime.isValid("23:59"))

        listOf("24:00", "23:60", "99:99", "8:00", "08:0", "noon", "").forEach {
            assertFalse(it, MedicationReminderTime.isValid(it))
            assertEquals(MedicationReminderTime.DEFAULT, MedicationReminderTime.normalize(it))
        }
        assertEquals(MedicationReminderTime.DEFAULT, MedicationReminderTime.normalize(null))
    }

    @Test
    fun `scheduler normalizes malformed synced time without throwing`() {
        val zone = ZoneId.systemDefault()
        val date = LocalDate.of(2030, 1, 15)
        val beforeEight = date.atTime(7, 0).atZone(zone).toInstant().toEpochMilli()
        val entry = MedicationEntry(
            id = 1,
            medicationId = 2,
            startDate = date.toString(),
            endDate = date.toString(),
            reminderEnabled = true,
            reminderTime = "99:99",
            reminderType = ReminderType.DAYS
        )

        val trigger = MedicationReminderScheduler.nextValidOccurrence(entry, beforeEight)

        assertNotNull(trigger)
        assertEquals(8, trigger?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).hour })
        assertEquals(0, trigger?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).minute })
    }
}
