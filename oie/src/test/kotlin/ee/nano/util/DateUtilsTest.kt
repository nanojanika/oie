package ee.nano.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.TimeZone

class DateUtilsTest {

    @Test
    fun `formatIsoInstantToLocalDisplay uses Estonian card date-time shape`() {
        val previousTimeZone = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Tallinn"))

            assertEquals(
                "04.07.2026, 14:17",
                DateUtils.formatIsoInstantToLocalDisplay("2026-07-04T11:17:30.489Z", AppLanguage.ET)
            )
        } finally {
            TimeZone.setDefault(previousTimeZone)
        }
    }

    @Test
    fun `nextDay accepts full timestamps`() {
        assertEquals("2026-07-03", DateUtils.nextDay("2026-07-02 01:00:00"))
    }

    @Test
    fun `formatFullDate handles Estonian and English long dates`() {
        val iso = "2026-08-11T14:49:51"
        assertEquals("11. august 2026", DateUtils.formatFullDate(iso, AppLanguage.ET))
        assertEquals("11 August 2026", DateUtils.formatFullDate(iso, AppLanguage.EN))
    }

    @Test
    fun `formatFullDate puts the ordinal dot in Estonian only`() {
        assertEquals("1. mai 2026", DateUtils.formatFullDate("2026-05-01", AppLanguage.ET))
        assertEquals("1 May 2026", DateUtils.formatFullDate("2026-05-01", AppLanguage.EN))
        assertEquals("31 December 2026", DateUtils.formatFullDate("2026-12-31", AppLanguage.EN))
    }

    @Test
    fun `formatFullDate returns original string on invalid format`() {
        assertEquals("invalid", DateUtils.formatFullDate("invalid"))
        assertEquals("2026-13-11", DateUtils.formatFullDate("2026-13-11"))
        assertEquals("2026-08", DateUtils.formatFullDate("2026-08"))
    }

    @Test
    fun `isoToShortDisplay formats correctly`() {
        assertEquals("02.07", DateUtils.isoToShortDisplay("2026-07-02"))
        assertEquals("02.07", DateUtils.isoToShortDisplay("2026-07-02 10:00:00"))
        assertEquals("invalid", DateUtils.isoToShortDisplay("invalid"))
    }

    @Test
    fun `isoToUtcMillis and back to iso preserves date`() {
        val iso = "2026-07-02"
        val millis = DateUtils.isoToUtcMillis(iso)
        assertNotNull(millis)
        assertEquals(iso, DateUtils.utcMillisToIso(millis!!))
    }

    @Test
    fun `utcMillisToIso formats a day before the epoch`() {
        assertEquals("1969-12-31", DateUtils.utcMillisToIso(-86_400_000L))
    }

    @Test
    fun `utcMillisToIso prints proleptic years before 1 and past 9999`() {
        assertEquals("0000-01-01", DateUtils.utcMillisToIso(utcMidnightMillis(0)))
        assertEquals("-0001-01-01", DateUtils.utcMillisToIso(utcMidnightMillis(-1)))
        assertEquals("+10000-01-01", DateUtils.utcMillisToIso(utcMidnightMillis(10_000)))
    }

    @Test
    fun `utcMillisToIso formats millis past the old epoch-seconds bounds up to the Long range`() {
        assertEquals("+2000000-01-01", DateUtils.utcMillisToIso(utcMidnightMillis(2_000_000)))
        assertEquals("+292278994-08-17", DateUtils.utcMillisToIso(Long.MAX_VALUE))
        assertEquals("-292275055-05-16", DateUtils.utcMillisToIso(Long.MIN_VALUE))
    }

    @Test
    fun `four-digit iso dates still parse and resolve as before`() {
        assertEquals("2026-03-01", DateUtils.addDays("2026-02-28", 1))
        assertEquals("2026-02-28", DateUtils.addDays("2026-02-30", 0))
        assertEquals("2026-05-28", DateUtils.displayToIso("28.05.2026"))
    }

    private fun utcMidnightMillis(year: Int): Long =
        LocalDate.of(year, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
}
