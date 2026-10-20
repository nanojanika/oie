package ee.nano.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals

class ReminderWeekdaysTest {

    @Test
    fun `parse reads the listed weekdays - ascending - and drops what the schedule never fires on`() {
        val cases = listOf(
            "" to emptyList(),
            "   " to emptyList(),
            "," to emptyList(),
            "3" to listOf(3),
            "1,3" to listOf(1, 3),
            " 1 , 3 ,5 " to listOf(1, 3, 5),
            "7,1,3" to listOf(1, 3, 7),
            "3,3,1" to listOf(1, 3),
            "1,x,3" to listOf(1, 3),
            "1,,3," to listOf(1, 3),
            "1.5,2" to listOf(2),
            "0,8,-1,7" to listOf(7),
            "mon,tue" to emptyList(),
        )
        cases.forEach { (stored, expected) ->
            assertEquals(expected, ReminderWeekdays.parse(stored).toList(), "\"$stored\"")
        }
    }

    @Test
    fun `format writes the stored form - ascending - once each - within 1 to 7`() {
        val cases = listOf(
            emptySet<Int>() to "",
            setOf(3) to "3",
            setOf(3, 1) to "1,3",
            setOf(7, 2, 5) to "2,5,7",
            setOf(0, 1, 8) to "1",
            setOf(9) to "",
        )
        cases.forEach { (days, expected) -> assertEquals(expected, ReminderWeekdays.format(days), days.toString()) }
    }

    @Test
    fun `a stored value survives a parse and format unchanged - and the entry reads it parsed`() {
        listOf("", "1", "1,3", "1,2,3,4,5,6,7").forEach { stored ->
            assertEquals(stored, ReminderWeekdays.format(ReminderWeekdays.parse(stored)))
        }
        val entry = MedicationEntry(medicationId = 3L, startDate = "2026-05-04", reminderWeekdays = "5, 1,9")
        assertEquals(setOf(1, 5), entry.weekdaySet)
    }
}
