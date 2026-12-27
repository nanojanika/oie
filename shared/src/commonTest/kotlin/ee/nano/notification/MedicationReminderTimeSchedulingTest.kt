package ee.nano.notification

import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.util.DateUtils
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.TransitionHandler.Companion.USE_OFFSET_BEFORE
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Instant

class MedicationReminderTimeSchedulingTest {

    @Test
    fun `scheduler normalizes malformed synced time without throwing`() {
        val zone = DateUtils.APP_ZONE
        val date = LocalDate(2030, 1, 15)
        val beforeEight = date.atTime(7, 0).toInstant(zone, USE_OFFSET_BEFORE).toEpochMilliseconds()
        val entry = MedicationEntry(
            id = 1,
            medicationId = 2,
            startDate = date.toString(),
            endDate = date.toString(),
            reminderEnabled = true,
            reminderTime = "99:99",
            reminderType = ReminderType.DAYS
        )

        val trigger = assertNotNull(ReminderPlanning.nextValidOccurrence(entry, beforeEight))

        assertEquals(8, Instant.fromEpochMilliseconds(trigger).toLocalDateTime(zone).hour)
        assertEquals(0, Instant.fromEpochMilliseconds(trigger).toLocalDateTime(zone).minute)
    }
}
