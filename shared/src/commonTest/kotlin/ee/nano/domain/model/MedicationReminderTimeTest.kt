package ee.nano.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals

class MedicationReminderTimeTest {

    @Test
    fun `only a possible HH mm value is valid`() {
        cases.forEach { (stored, valid) ->
            assertEquals(valid, stored != null && MedicationReminderTime.isValid(stored), "\"$stored\"")
        }
    }

    @Test
    fun `a legacy short hour or minute is padded and anything else becomes the default`() {
        cases.forEach { (stored, _, normalized) ->
            assertEquals(normalized, MedicationReminderTime.normalize(stored), "\"$stored\"")
        }
    }

    private data class Case(val stored: String?, val valid: Boolean, val normalized: String)

    private companion object {
        private val DEFAULT = MedicationReminderTime.DEFAULT

        val cases = listOf(
            Case("00:00", true, "00:00"),
            Case("23:59", true, "23:59"),
            Case("9:30", false, "09:30"),
            Case("9:5", false, "09:05"),
            Case("08:0", false, "08:00"),
            Case("0:0", false, "00:00"),
            Case(" 7:15 ", false, "07:15"),
            Case("7:00", false, "07:00"),
            Case("8:00", false, "08:00"),
            Case("24:00", false, DEFAULT),
            Case("23:60", false, DEFAULT),
            Case("99:99", false, DEFAULT),
            Case("9:60", false, DEFAULT),
            Case("24:0", false, DEFAULT),
            Case("123:00", false, DEFAULT),
            Case("09:300", false, DEFAULT),
            Case("9:", false, DEFAULT),
            Case(":30", false, DEFAULT),
            Case("noon", false, DEFAULT),
            Case("", false, DEFAULT),
            Case("９:30", false, DEFAULT),
            Case(null, false, DEFAULT),
        )
    }
}
