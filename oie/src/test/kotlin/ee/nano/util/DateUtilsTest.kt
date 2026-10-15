package ee.nano.util

import ee.nano.testsupport.TestClock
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
    fun `dayKey puts a record date on its Tallinn day whatever the device zone`() {
        val previousTimeZone = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))

            assertEquals("plain day as is", "2026-05-10", DateUtils.dayKey("2026-05-10"))
            assertEquals("00:30 in Tallinn is 21:30Z the day before", "2026-05-10", DateUtils.dayKey("2026-05-09T21:30:00Z"))
            assertEquals("an offset is honoured", "2026-05-10", DateUtils.dayKey("2026-05-09T23:30:00+01:00"))
            assertEquals("winter time is UTC+2", "2026-01-10", DateUtils.dayKey("2026-01-09T22:30:00Z"))
            assertEquals("20:59:59Z in summer is still that Tallinn day", "2026-05-09", DateUtils.dayKey("2026-05-09T20:59:59Z"))
            assertEquals("a local date-time keeps its own day", "2026-05-09", DateUtils.dayKey("2026-05-09T23:30:00"))
            assertEquals("the Ohuseire row form keeps its own day", "2026-05-09", DateUtils.dayKey("2026-05-09 23:30:00"))
            assertEquals("short text as is", "bad", DateUtils.dayKey("bad"))
        } finally {
            TimeZone.setDefault(previousTimeZone)
        }
    }

    @Test
    fun `currentHour is the Tallinn hour by the clock`() {
        fun at(iso: String) = TestClock(iso)

        assertEquals("summer time is UTC+3", 14, DateUtils.currentHour(at("2026-07-04T11:17:30Z")))
        assertEquals("winter time is UTC+2", 0, DateUtils.currentHour(at("2026-01-09T22:30:00Z")))
        assertEquals("the last hour of the day", 23, DateUtils.currentHour(at("2026-07-04T20:59:59Z")))
        assertEquals("just before the spring change", 2, DateUtils.currentHour(at("2026-03-29T00:59:59Z")))
        assertEquals("just after the spring change", 4, DateUtils.currentHour(at("2026-03-29T01:00:00Z")))
        assertEquals("the first 03:xx in autumn", 3, DateUtils.currentHour(at("2026-10-25T00:30:00Z")))
        assertEquals("the second 03:xx in autumn", 3, DateUtils.currentHour(at("2026-10-25T01:30:00Z")))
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
    fun `formatFullDate's fast path matches the formatter path`() {
        fun reference(iso: String, lang: AppLanguage): String = try {
            val date = LocalDate.parse(iso.take(10), DateUtils.isoFormatter)
            val months = if (lang == AppLanguage.EN) DateUtils.ENGLISH_MONTHS_FULL else DateUtils.ESTONIAN_MONTHS_FULL
            val day = if (lang == AppLanguage.EN) "${date.dayOfMonth}" else "${date.dayOfMonth}."
            "$day ${months[date.monthValue - 1]} ${date.year}"
        } catch (_: java.time.DateTimeException) {
            iso
        }
        val years = listOf("0000", "0001", "1900", "2000", "2024", "2025", "2026", "2100", "9999")
        val samples = years.flatMap { y ->
            (0..13).flatMap { m -> (0..32).map { d -> "$y-${"%02d".format(m)}-${"%02d".format(d)}" } }
        } + listOf(
            "2026-02-29T10:00", "2024-02-30 01:00:00", "2026-09-31", "2026-09-32", "2026-9-01", "2026-09-1",
            "+2026-09-01", "-0001-01-01", "2026/09/01", "2026-0a-01", "2026-09-01Z", "", "invalid", "2026-08"
        )
        AppLanguage.entries.forEach { lang ->
            samples.forEach { iso -> assertEquals(iso, reference(iso, lang), DateUtils.formatFullDate(iso, lang)) }
        }
        assertEquals("30. september 2026", DateUtils.formatFullDate("2026-09-31", AppLanguage.ET))
        assertEquals("2026-09-32", DateUtils.formatFullDate("2026-09-32", AppLanguage.ET))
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
