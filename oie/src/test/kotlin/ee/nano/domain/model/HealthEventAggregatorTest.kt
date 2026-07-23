package ee.nano.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthEventAggregatorTest {

    @Test
    fun `build includes symptom quick marks diary severity and allergens`() {
        val events = HealthEventAggregator.build(
            quickMarkDates = setOf("2026-07-01"),
            symptomSeverityByDate = mapOf("2026-07-02" to 7),
            allergensByDate = mapOf("2026-07-03" to listOf(AllergenEvent("Dust", 4)))
        )

        assertTrue(events.getValue("2026-07-01").hasSymptomEvent)
        assertEquals(7, events.getValue("2026-07-02").symptomSeverity)
        assertEquals(listOf(AllergenEvent("Dust", 4)), events.getValue("2026-07-03").allergens)
    }

    @Test
    fun `build keeps allergen only dates as health events`() {
        val events = HealthEventAggregator.build(
            quickMarkDates = emptySet(),
            symptomSeverityByDate = emptyMap(),
            allergensByDate = mapOf("2026-07-04" to listOf(AllergenEvent("Cat", 3)))
        )

        val event = events.getValue("2026-07-04")
        assertFalse(event.hasSymptomEvent)
        assertTrue(event.hasAllergenEvent)
    }

    @Test
    fun `build includes symptom ids`() {
        val events = HealthEventAggregator.build(
            quickMarkDates = emptySet(),
            symptomSeverityByDate = emptyMap(),
            allergensByDate = emptyMap(),
            symptomIdsByDate = mapOf("2026-07-05" to listOf(101L, 102L))
        )

        assertEquals(listOf(101L, 102L), events.getValue("2026-07-05").symptomIds)
    }
}
