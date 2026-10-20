package ee.nano.domain.enum

import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderLabelsTest {

    @Test
    fun `reminder types read their labels from the string maps`() {
        assertEquals(
            listOf("Intervalliga", "Iga nädal", "Iga kuu", "Valitud päevadel"),
            ReminderType.entries.map { it.label(AppLanguage.ET) }
        )
        assertEquals(
            listOf("Interval", "Weekly", "Monthly", "Specific days"),
            ReminderType.entries.map { it.label(AppLanguage.EN) }
        )
    }

    @Test
    fun `course statuses read their labels from the string maps`() {
        assertEquals(listOf("Lõpetatud", "Aktiivne", "Planeeritud"), MedicationStatus.entries.map { it.label(AppLanguage.ET) })
        assertEquals(listOf("Completed", "Active", "Planned"), MedicationStatus.entries.map { it.label(AppLanguage.EN) })
    }
}
