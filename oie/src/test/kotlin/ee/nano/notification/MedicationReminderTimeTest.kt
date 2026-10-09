package ee.nano.notification

import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationReminderTime
import ee.nano.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.time.LocalDate

@RunWith(Parameterized::class)
class MedicationReminderTimeTest(private val stored: String?, private val valid: Boolean, private val normalized: String) {

    @Test
    fun `only a possible HH mm value is valid`() {
        assertEquals(valid, stored != null && MedicationReminderTime.isValid(stored))
    }

    @Test
    fun `a legacy short hour or minute is padded and anything else becomes the default`() {
        assertEquals(normalized, MedicationReminderTime.normalize(stored))
    }

    companion object {
        private val DEFAULT = MedicationReminderTime.DEFAULT

        @JvmStatic
        @Parameterized.Parameters(name = "\"{0}\"")
        fun cases(): List<Array<Any?>> = listOf(
            arrayOf("00:00", true, "00:00"),
            arrayOf("23:59", true, "23:59"),
            arrayOf("9:30", false, "09:30"),
            arrayOf("9:5", false, "09:05"),
            arrayOf("08:0", false, "08:00"),
            arrayOf("0:0", false, "00:00"),
            arrayOf(" 7:15 ", false, "07:15"),
            arrayOf("7:00", false, "07:00"),
            arrayOf("8:00", false, "08:00"),
            arrayOf("24:00", false, DEFAULT),
            arrayOf("23:60", false, DEFAULT),
            arrayOf("99:99", false, DEFAULT),
            arrayOf("9:60", false, DEFAULT),
            arrayOf("24:0", false, DEFAULT),
            arrayOf("123:00", false, DEFAULT),
            arrayOf("09:300", false, DEFAULT),
            arrayOf("9:", false, DEFAULT),
            arrayOf(":30", false, DEFAULT),
            arrayOf("noon", false, DEFAULT),
            arrayOf("", false, DEFAULT),
            arrayOf("９:30", false, DEFAULT),
            arrayOf(null, false, DEFAULT),
        )
    }
}

class MedicationReminderTimeSchedulingTest {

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
