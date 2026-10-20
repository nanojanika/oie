package ee.nano.util

import ee.nano.domain.enum.TimeSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EnumsTest {

    @Test
    fun `a known name reads back, an unknown, differently cased or missing one is null`() {
        TimeSlot.entries.forEach { assertEquals(it, enumOrNull<TimeSlot>(it.name)) }
        assertNull(enumOrNull<TimeSlot>("NOON_SNACK"))
        assertNull(enumOrNull<TimeSlot>(TimeSlot.entries.first().name.lowercase()))
        assertNull(enumOrNull<TimeSlot>(""))
        assertNull(enumOrNull<TimeSlot>(null))
    }
}
