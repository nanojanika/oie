package ee.nano.util

import kotlin.test.Test
import kotlin.test.assertEquals

class DateUtilsTest {

    @Test
    fun `dayKey puts a record date on its Tallinn day whatever the device zone`() {
        assertEquals("2026-05-10", DateUtils.dayKey("2026-05-10"), "plain day as is")
        assertEquals("2026-05-10", DateUtils.dayKey("2026-05-09T21:30:00Z"), "00:30 in Tallinn is 21:30Z the day before")
        assertEquals("2026-05-10", DateUtils.dayKey("2026-05-09T23:30:00+01:00"), "an offset is honoured")
        assertEquals("2026-01-10", DateUtils.dayKey("2026-01-09T22:30:00Z"), "winter time is UTC+2")
        assertEquals("2026-05-09", DateUtils.dayKey("2026-05-09T20:59:59Z"), "20:59:59Z in summer is still that Tallinn day")
        assertEquals("2026-05-09", DateUtils.dayKey("2026-05-09T23:30:00"), "a local date-time keeps its own day")
        assertEquals("2026-05-09", DateUtils.dayKey("2026-05-09 23:30:00"), "the Ohuseire row form keeps its own day")
        assertEquals("bad", DateUtils.dayKey("bad"), "short text as is")
    }

    @Test
    fun `daysBetween counts date2 minus date1 in days - signed - from the day part of either argument`() {
        assertEquals(0, DateUtils.daysBetween("2026-07-01", "2026-07-01"))
        assertEquals(1, DateUtils.daysBetween("2026-07-01", "2026-07-02"))
        assertEquals(-1, DateUtils.daysBetween("2026-07-02", "2026-07-01"), "date2 before date1 is negative")
        assertEquals(31, DateUtils.daysBetween("2026-07-01", "2026-08-01"), "across a month end")
        assertEquals(365, DateUtils.daysBetween("2025-07-01", "2026-07-01"), "a common year")
        assertEquals(366, DateUtils.daysBetween("2027-07-01", "2028-07-01"), "a year with 29 February 2028")
        assertEquals(1, DateUtils.daysBetween("2026-07-01 23:00:00", "2026-07-02T01:00:00Z"), "a timestamp counts by its first ten characters")
    }
}
