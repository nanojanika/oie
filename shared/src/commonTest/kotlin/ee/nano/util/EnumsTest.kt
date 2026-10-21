package ee.nano.util

import ee.nano.domain.enum.TimeSlot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EnumsTest {

    @Test
    fun `a known name reads back - an unknown or differently cased or missing one is null`() {
        TimeSlot.entries.forEach { assertEquals(it, enumOrNull<TimeSlot>(it.name)) }
        assertNull(enumOrNull<TimeSlot>("NOON_SNACK"))
        assertNull(enumOrNull<TimeSlot>(TimeSlot.entries.first().name.lowercase()))
        assertNull(enumOrNull<TimeSlot>(""))
        assertNull(enumOrNull<TimeSlot>(null))
    }
}
