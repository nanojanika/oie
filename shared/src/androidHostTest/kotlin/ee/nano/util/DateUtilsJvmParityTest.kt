package ee.nano.util

import ee.nano.testsupport.TestClock
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Random
import java.util.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals

class DateUtilsJvmParityTest {

    private val isoFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("uuuu-MM-dd")
    private val displayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val shortDisplayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM")
    private val random = Random(42)

    private val isoGrid: List<String> = listOf("0000", "0001", "1900", "2000", "2024", "2025", "2026", "2100", "9999").flatMap { y ->
        (0..13).flatMap { m -> (0..33).map { d -> "$y-${"%02d".format(m)}-${"%02d".format(d)}" } }
    } + List(2000) { "%04d-%02d-%02d".format(random.nextInt(10000), random.nextInt(14), random.nextInt(34)) } + listOf(
        "2026-02-29T10:00", "2024-02-30 01:00:00", "2026-09-31", "2026-09-32", "2026-9-01", "2026-09-1",
        "+2026-09-01", "-0001-01-01", "2026/09/01", "2026-0a-01", "2026-09-01Z", "", "invalid", "2026-08"
    )

    private fun pollenIsoDate(iso: String): LocalDate? = try {
        LocalDate.parse(iso.take(10), isoFormatter)
    } catch (_: DateTimeException) {
        null
    }

    @Test
    fun `isoToDisplay and isoToShortDisplay and isoToUtcMillis resolve every grid date as the SMART formatter did`() {
        isoGrid.forEach { iso ->
            val date = pollenIsoDate(iso)
            assertEquals(date?.format(displayFormatter) ?: iso, DateUtils.isoToDisplay(iso), iso)
            assertEquals(date?.format(shortDisplayFormatter) ?: iso, DateUtils.isoToShortDisplay(iso), iso)
            assertEquals(date?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(), DateUtils.isoToUtcMillis(iso), iso)
        }
    }

    @Test
    fun `addDays resolves and adds as LocalDate parse and plusDays did`() {
        repeat(3000) {
            val iso = "%04d-%02d-%02d".format(1900 + random.nextInt(300), 1 + random.nextInt(12), 1 + random.nextInt(31))
            val days = random.nextInt(4000) - 2000
            assertEquals(LocalDate.parse(iso, isoFormatter).plusDays(days.toLong()).format(isoFormatter), DateUtils.addDays(iso, days), "$iso + $days")
        }
    }

    @Test
    fun `utcMillisToIso is Instant ofEpochMilli atZone UTC toLocalDate for every Long`() {
        val millis = listOf(
            Long.MAX_VALUE, Long.MIN_VALUE, Long.MAX_VALUE - 1, Long.MIN_VALUE + 1, 0L, -1L, 1L, -86_400_000L, -86_400_001L,
            86_399_999L, 86_400_000L, -62_167_219_200_000L, -62_167_219_200_001L, 253_402_300_800_000L, 253_402_300_799_999L
        ) + List(3000) { random.nextLong() } + List(3000) { (random.nextDouble() * 4e15 - 2e15).toLong() } +
            List(2000) { random.nextLong() shr random.nextInt(63) }
        millis.forEach { m ->
            assertEquals(Instant.ofEpochMilli(m).atZone(ZoneOffset.UTC).toLocalDate().format(isoFormatter), DateUtils.utcMillisToIso(m), m.toString())
        }
    }

    @Test
    fun `displayToIso parses as the dd-MM-yyyy formatter did`() {
        val displays = List(3000) { "%02d.%02d.%04d".format(random.nextInt(34), random.nextInt(14), random.nextInt(10000)) } + listOf(
            "28.05.2026", "30.02.2026", "31.04.2026", "32.01.2026", "00.01.2026", "28.00.2026", "28.13.2026", "28.05.0000", "28.05.0001",
            "28.05.9999", "28.05.12026", "28.05.+12026", "28.05.-2026", "28.05.+2026", "28.5.2026", "8.05.2026", "28.05.2026x", "28.05.202",
            "28.05.999999999", "28.05.+999999999", "28.05.+1000000000", "28.05.+0000012026", "28.05.0000000000000000001",
            "28.05.00000000000000000001", "28.05.+00000000000000000001", " 28.05.2026", "28-05-2026", "28.05.2026 ", "29.02.2024", "29.02.2023", "", "x"
        )
        displays.forEach { display ->
            val expected = try {
                LocalDate.parse(display, displayFormatter).format(isoFormatter)
            } catch (_: DateTimeException) {
                null
            }
            assertEquals(expected, DateUtils.displayToIso(display), "[$display]")
        }
    }

    @Test
    fun `generateDateSequence walks as the LocalDate loop did`() {
        val bounds = listOf(
            "2026-02-27" to "2026-03-02", "2026-02-30" to "2026-03-01", "2024-02-27" to "2024-03-01", "2026-12-30" to "2027-01-02",
            "2026-07-02 01:00:00" to "2026-07-02", "2026-03-02" to "2026-02-27", "" to "2026-01-01", "2026-01-01" to "",
            "bad" to "2026-01-01", "2026-01-01" to "bad", "2026-02-32" to "2026-03-01", "0000-12-30" to "0001-01-02", "9999-12-30" to "9999-12-31"
        )
        bounds.forEach { (start, end) ->
            val expected = buildList {
                if (start.isNotEmpty() && end.isNotEmpty() && start <= end) {
                    try {
                        var current = LocalDate.parse(start.take(10), isoFormatter)
                        val last = LocalDate.parse(end.take(10), isoFormatter)
                        while (!current.isAfter(last)) {
                            add(current.format(isoFormatter))
                            current = current.plusDays(1)
                        }
                    } catch (_: DateTimeException) {
                    }
                }
            }
            assertEquals(expected, DateUtils.generateDateSequence(start, end).toList(), "$start..$end")
        }
    }

    @Test
    fun `dayKey and currentHour and today read the Tallinn day under a New York device zone`() {
        val previousTimeZone = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))

            assertEquals("2026-05-10", DateUtils.dayKey("2026-05-10"), "plain day as is")
            assertEquals("2026-05-10", DateUtils.dayKey("2026-05-09T21:30:00Z"), "00:30 in Tallinn is 21:30Z the day before")
            assertEquals("2026-05-10", DateUtils.dayKey("2026-05-09T23:30:00+01:00"), "an offset is honoured")
            assertEquals("2026-01-10", DateUtils.dayKey("2026-01-09T22:30:00Z"), "winter time is UTC+2")
            assertEquals("2026-05-09", DateUtils.dayKey("2026-05-09T20:59:59Z"), "20:59:59Z in summer is still that Tallinn day")
            assertEquals("2026-05-09", DateUtils.dayKey("2026-05-09T23:30:00"), "a local date-time keeps its own day")
            assertEquals("2026-05-09", DateUtils.dayKey("2026-05-09 23:30:00"), "the Ohuseire row form keeps its own day")
            assertEquals("bad", DateUtils.dayKey("bad"), "short text as is")

            assertEquals(14, DateUtils.currentHour(TestClock("2026-07-04T11:17:30Z")), "summer time is UTC+3")
            assertEquals(0, DateUtils.currentHour(TestClock("2026-01-09T22:30:00Z")), "winter time is UTC+2")
            assertEquals("2026-05-10", DateUtils.today(TestClock("2026-05-09T21:30:00Z")), "00:30 in Tallinn is the next day")
            assertEquals("2026-07-02", DateUtils.today(TestClock("2026-07-01T22:30:00Z")), "22:30Z is 18:30 in New York and 01:30 in Tallinn")
        } finally {
            TimeZone.setDefault(previousTimeZone)
        }
    }
}
