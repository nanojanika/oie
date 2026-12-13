package ee.nano.util

import ee.nano.testsupport.TestClock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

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
        assertEquals("2026-03-28", DateUtils.dayKey("2026-03-28T22:30:00.Z"), "a bare decimal point falls back to the first ten characters")
    }

    @Test
    fun `currentHour is the Tallinn hour by the clock`() {
        fun at(iso: String) = TestClock(iso)

        assertEquals(14, DateUtils.currentHour(at("2026-07-04T11:17:30Z")), "summer time is UTC+3")
        assertEquals(0, DateUtils.currentHour(at("2026-01-09T22:30:00Z")), "winter time is UTC+2")
        assertEquals(23, DateUtils.currentHour(at("2026-07-04T20:59:59Z")), "the last hour of the day")
        assertEquals(2, DateUtils.currentHour(at("2026-03-29T00:59:59Z")), "just before the spring change")
        assertEquals(4, DateUtils.currentHour(at("2026-03-29T01:00:00Z")), "just after the spring change")
        assertEquals(3, DateUtils.currentHour(at("2026-10-25T00:30:00Z")), "the first 03:xx in autumn")
        assertEquals(3, DateUtils.currentHour(at("2026-10-25T01:30:00Z")), "the second 03:xx in autumn")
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
    fun `formatFullDate resolves a day past the month's end as the formatter's SMART parse did`() {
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
        val millis = assertNotNull(DateUtils.isoToUtcMillis(iso))
        assertEquals(iso, DateUtils.utcMillisToIso(millis))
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

    @Test
    fun `the iso parse resolves a day the month lacks to its last day and rejects every other non-date`() {
        assertEquals("28.02.2026", DateUtils.isoToDisplay("2026-02-30"))
        assertEquals("29.02.2024", DateUtils.isoToDisplay("2024-02-30 01:00:00"))
        assertEquals("28.02.1900", DateUtils.isoToDisplay("1900-02-29"), "1900 is not a leap year")
        assertEquals("29.02.2000", DateUtils.isoToDisplay("2000-02-29"), "2000 is a leap year")
        assertEquals("30.04.2026", DateUtils.isoToDisplay("2026-04-31"))
        assertEquals("30.11.2026", DateUtils.isoToDisplay("2026-11-31"))
        assertEquals("01.01.0001", DateUtils.isoToDisplay("0000-01-01"), "year 0 is a date, written as its year of era")
        assertEquals("31.12.9999", DateUtils.isoToDisplay("9999-12-31"))
        assertEquals("01.09.2026", DateUtils.isoToDisplay("2026-09-01Z"), "the first ten characters count")
        listOf("2026-09-32", "2026-13-11", "2026-00-10", "2026-01-00", "+2026-09-01", "-0001-01-01", "2026-9-01", "2026-09-1",
            "2026/09/01", "2026-0a-01", "", "invalid", "2026-08").forEach { iso ->
            assertEquals(iso, DateUtils.isoToDisplay(iso), "not a date, so as is: $iso")
            assertEquals(iso, DateUtils.isoToShortDisplay(iso), "not a date, so as is: $iso")
            assertNull(DateUtils.isoToUtcMillis(iso), "not a date, so no millis: $iso")
        }
        assertEquals("28.05.2026", DateUtils.isoToApiFormat("2026-05-28"))
    }

    @Test
    fun `displayToIso resolves as the display formatter's SMART parse did`() {
        assertEquals("2026-02-28", DateUtils.displayToIso("30.02.2026"))
        assertEquals("2026-04-30", DateUtils.displayToIso("31.04.2026"))
        assertEquals("2024-02-29", DateUtils.displayToIso("29.02.2024"))
        assertEquals("2023-02-28", DateUtils.displayToIso("29.02.2023"))
        assertEquals("0001-05-28", DateUtils.displayToIso("28.05.0001"))
        assertEquals("9999-05-28", DateUtils.displayToIso("28.05.9999"))
        assertEquals("+12026-05-28", DateUtils.displayToIso("28.05.+12026"), "a fifth digit needs the plus, as EXCEEDS_PAD read it")
        assertEquals("+12026-05-28", DateUtils.displayToIso("28.05.+0000012026"), "leading zeros count towards the width only")
        assertEquals("+999999999-05-28", DateUtils.displayToIso("28.05.+999999999"), "the largest year of era")
        listOf("32.01.2026", "00.01.2026", "28.00.2026", "28.13.2026", "28.05.0000", "28.05.12026", "28.05.+2026", "28.05.-2026",
            "28.05.+1000000000", "28.5.2026", "8.05.2026", "28.05.2026x", "28.05.202", " 28.05.2026", "28.05.2026 ", "28-05-2026",
            "28.05.0000000000000000001", "28.05.+00000000000000000001", "", "invalid").forEach { display ->
            assertNull(DateUtils.displayToIso(display), "not a display date: [$display]")
        }
    }

    @Test
    fun `today and daysAgo are Tallinn days by the clock`() {
        assertEquals("2026-05-10", DateUtils.today(TestClock("2026-05-09T21:30:00Z")), "00:30 in Tallinn is the next day")
        assertEquals("2026-05-09", DateUtils.today(TestClock("2026-05-09T20:59:59Z")))
        assertEquals("2026-02-28", DateUtils.daysAgo(TestClock("2026-03-01T12:00:00Z"), 1))
        assertEquals("2026-03-01", DateUtils.daysAgo(TestClock("2026-03-01T12:00:00Z"), 0))
        assertEquals("2025-12-31", DateUtils.daysAgo(TestClock("2026-01-30T12:00:00Z"), 30))
    }

    @Test
    fun `generateDateSequence walks both bounds inclusive and yields nothing for an empty or reversed or unparsable range`() {
        assertEquals(listOf("2026-02-27", "2026-02-28", "2026-03-01", "2026-03-02"), DateUtils.generateDateSequence("2026-02-27", "2026-03-02").toList())
        assertEquals(listOf("2026-07-02"), DateUtils.generateDateSequence("2026-07-02", "2026-07-02 01:00:00").toList(), "the first ten characters of a bound count")
        assertEquals(listOf("2026-02-28", "2026-03-01"), DateUtils.generateDateSequence("2026-02-30", "2026-03-01").toList(), "a lenient bound")
        assertEquals(emptyList(), DateUtils.generateDateSequence("2026-03-02", "2026-02-27").toList(), "reversed")
        assertEquals(emptyList(), DateUtils.generateDateSequence("", "2026-02-27").toList())
        assertEquals(emptyList(), DateUtils.generateDateSequence("2026-02-27", "").toList())
        assertEquals(emptyList(), DateUtils.generateDateSequence("2026-02-27", "bad").toList(), "an unparsable bound")
        assertEquals(emptyList(), DateUtils.generateDateSequence("2026-02-32", "2026-03-01").toList(), "an unparsable bound")
    }

    @Test
    fun `parseIsoUtcInstantToBasis writes the Tallinn wall clock of a UTC instant`() {
        assertEquals("2026-05-28 13:15:00", DateUtils.parseIsoUtcInstantToBasis("2026-05-28T10:15:00Z"), "summer time is UTC+3")
        assertEquals("2026-01-29 01:15:00", DateUtils.parseIsoUtcInstantToBasis("2026-01-28T23:15:00Z"), "winter time is UTC+2, the next day")
        assertEquals("2026-05-28 11:15:00", DateUtils.parseIsoUtcInstantToBasis("2026-05-28T10:15:00+02:00"), "an offset is honoured")
        assertEquals("2026-05-28 13:15:00", DateUtils.parseIsoUtcInstantToBasis("2026-05-28t10:15:00z"), "lowercase t and z")
        assertEquals("2026-05-28 13:15:00", DateUtils.parseIsoUtcInstantToBasis("2026-05-28T10:15:00.5Z"), "a fraction is dropped")
        assertEquals("2026-03-29 04:00:00", DateUtils.parseIsoUtcInstantToBasis("2026-03-29T01:00:00Z"), "just after the spring change")
        assertEquals("2026-03-29 00:30:00", DateUtils.parseIsoUtcInstantToBasis("2026-03-29T00:30:00+02"), "an hour-only offset is read: 22:30Z, still winter time")
        assertNull(DateUtils.parseIsoUtcInstantToBasis("2026-03-29T24:00:00Z"), "24:00:00 is not a time")
        assertNull(DateUtils.parseIsoUtcInstantToBasis("2026-06-30T23:59:60Z"), "a leap second is not a time")
        assertNull(DateUtils.parseIsoUtcInstantToBasis("2026-05-28T10:15:00"), "no offset is not an instant")
        assertNull(DateUtils.parseIsoUtcInstantToBasis("2026-05-28 10:15:00"))
        assertNull(DateUtils.parseIsoUtcInstantToBasis("invalid"))
        assertNull(DateUtils.parseIsoUtcInstantToBasis(""))
    }

    @Test
    fun `formatMonthLabel names the month in the language or by its number when out of range`() {
        assertEquals("Mai 2026", DateUtils.formatMonthLabel(2026, 5))
        assertEquals("May 2026", DateUtils.formatMonthLabel(2026, 5, AppLanguage.EN))
        assertEquals("Detsember 2025", DateUtils.formatMonthLabel(2025, 12, AppLanguage.ET))
        assertEquals("13 2026", DateUtils.formatMonthLabel(2026, 13))
        assertEquals("0 2026", DateUtils.formatMonthLabel(2026, 0, AppLanguage.EN))
    }

    @Test
    fun `a month label starts with a capital and a date inside text stays lowercase`() {
        assertEquals("November 2026", DateUtils.formatMonthLabel(2026, 11, AppLanguage.ET))
        assertEquals("26. september 2026", DateUtils.formatFullDate("2026-09-26", AppLanguage.ET))
    }

    @Test
    fun `standalone short month labels start with a capital and the in-text short names stay lowercase`() {
        assertEquals(
            listOf("Jaan", "Veeb", "Mär", "Apr", "Mai", "Juun", "Juul", "Aug", "Sept", "Okt", "Nov", "Dets"),
            DateUtils.shortMonthLabels(AppLanguage.ET)
        )
        assertEquals(DateUtils.ENGLISH_MONTHS_SHORT, DateUtils.shortMonthLabels(AppLanguage.EN))
        assertEquals("okt", DateUtils.ESTONIAN_MONTHS_SHORT[9])
    }

    private fun utcMidnightMillis(year: Int): Long =
        LocalDate(year, 1, 1).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
}
