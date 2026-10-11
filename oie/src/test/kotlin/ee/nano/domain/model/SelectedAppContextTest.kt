package ee.nano.domain.model

import ee.nano.domain.enum.OieStation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectedAppContextTest {

    @Test
    fun `person target distinguishes self linked child and managed dependent`() {
        assertEquals(PersonTarget.Self, PersonTarget.Self)
        val child: PersonTarget = PersonTarget.LinkedChild("child-1")
        val dependent: PersonTarget = PersonTarget.ManagedDependent("dep-1")
        assertEquals("child-1", (child as PersonTarget.LinkedChild).uid)
        assertEquals("dep-1", (dependent as PersonTarget.ManagedDependent).id)
    }

    @Test
    fun `date range exposes completeness and normalizes invalid iso order`() {
        assertFalse(DateRange().isComplete)
        assertTrue(DateRange("2026-07-01", "2026-07-03").isComplete)
        assertEquals(
            DateRange("2026-07-01", "2026-07-03"),
            DateRange.of("2026-07-03", "2026-07-01")
        )
    }

    @Test
    fun `bounds are the two dates only when both are picked, matching isComplete`() {
        assertEquals("2026-07-01" to "2026-07-03", DateRange("2026-07-01", "2026-07-03").bounds)
        listOf(DateRange(), DateRange("2026-07-01", null), DateRange(null, "2026-07-03"), DateRange(" ", "2026-07-03"), DateRange("2026-07-01", ""))
            .forEach { range ->
                assertNull(range.bounds)
                assertFalse(range.isComplete)
            }
    }

    @Test
    fun `selected app context has local first defaults`() {
        val context = SelectedAppContext()

        assertEquals(PersonTarget.Self, context.activePerson)
        assertEquals(OieStation.DEFAULT, context.station)
        assertFalse(context.dateRange.isComplete)
        assertEquals(emptySet<Long>(), context.monitoredSymptomIds)
        assertEquals(DateRange(), context.forecastDateRange)
    }

    @Test
    fun `selected app context copies independent dimensions`() {
        val updated = SelectedAppContext().copy(
            activePerson = PersonTarget.ManagedDependent("dep-2"),
            station = OieStation.TARTU,
            dateRange = DateRange("2026-07-01", "2026-07-07"),
            monitoredSymptomIds = setOf(42L),
            forecastDateRange = DateRange("2026-08-01", "2026-08-05")
        )

        assertEquals(PersonTarget.ManagedDependent("dep-2"), updated.activePerson)
        assertEquals(OieStation.TARTU, updated.station)
        assertEquals(DateRange("2026-07-01", "2026-07-07"), updated.dateRange)
        assertEquals(setOf(42L), updated.monitoredSymptomIds)
        assertEquals(DateRange("2026-08-01", "2026-08-05"), updated.forecastDateRange)
    }
}
