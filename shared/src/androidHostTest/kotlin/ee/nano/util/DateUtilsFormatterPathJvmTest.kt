package ee.nano.util

import java.time.DateTimeException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.test.Test
import kotlin.test.assertEquals

class DateUtilsFormatterPathJvmTest {

    private val isoFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("uuuu-MM-dd")

    @Test
    fun `formatFullDate's fast path matches the formatter path`() {
        fun reference(iso: String, lang: AppLanguage): String = try {
            val date = LocalDate.parse(iso.take(10), isoFormatter)
            val months = if (lang == AppLanguage.EN) DateUtils.ENGLISH_MONTHS_FULL else DateUtils.ESTONIAN_MONTHS_FULL
            val day = if (lang == AppLanguage.EN) "${date.dayOfMonth}" else "${date.dayOfMonth}."
            "$day ${months[date.monthValue - 1]} ${date.year}"
        } catch (_: DateTimeException) {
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
            samples.forEach { iso -> assertEquals(reference(iso, lang), DateUtils.formatFullDate(iso, lang), iso) }
        }
        assertEquals("30. september 2026", DateUtils.formatFullDate("2026-09-31", AppLanguage.ET))
        assertEquals("2026-09-32", DateUtils.formatFullDate("2026-09-32", AppLanguage.ET))
    }
}
