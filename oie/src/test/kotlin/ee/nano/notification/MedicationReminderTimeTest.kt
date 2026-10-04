package ee.nano.notification

import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationReminderTime
import ee.nano.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MedicationReminderTimeTest {

    @Test
    fun `strict boundaries accept only possible HH mm values`() {
        assertTrue(MedicationReminderTime.isValid("00:00"))
        assertTrue(MedicationReminderTime.isValid("23:59"))

        listOf("24:00", "23:60", "99:99", "8:00", "08:0", "noon", "").forEach {
            assertFalse(it, MedicationReminderTime.isValid(it))
        }
        listOf("24:00", "23:60", "99:99", "9:60", "24:0", "123:00", "09:300", "9:", ":30", "noon", "", "９:30").forEach {
            assertEquals(it, MedicationReminderTime.DEFAULT, MedicationReminderTime.normalize(it))
        }
        assertEquals(MedicationReminderTime.DEFAULT, MedicationReminderTime.normalize(null))
    }

    @Test
    fun `normalize pads a legacy single-digit hour or minute`() {
        mapOf(
            "9:30" to "09:30",
            "9:5" to "09:05",
            "08:0" to "08:00",
            "0:0" to "00:00",
            "23:59" to "23:59",
            " 7:15 " to "07:15"
        ).forEach { (stored, expected) ->
            assertEquals(stored, expected, MedicationReminderTime.normalize(stored))
        }
    }

    @Test
    fun `scheduler normalizes malformed synced time without throwing`() {
        val zone = DateUtils.APP_ZONE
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
