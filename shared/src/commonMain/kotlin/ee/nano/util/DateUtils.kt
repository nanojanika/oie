package ee.nano.util

import kotlinx.datetime.DateTimeArithmeticException
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.format.DateTimeComponents
import kotlinx.datetime.format.DateTimeFormat
import kotlinx.datetime.toLocalDateTime

object DateUtils {

    internal val isoFormatter: DateTimeFormat<LocalDate> = LocalDate.Formats.ISO

    val APP_ZONE: TimeZone = TimeZone.of("Europe/Tallinn")

    fun dayKey(date: String): String {
        if (date.length <= ISO_DATE_LENGTH) return date
        return try {
            val instant = DateTimeComponents.Formats.ISO_DATE_TIME_OFFSET.parse(date).toInstantUsingOffset()
            isoFormatter.format(instant.toLocalDateTime(APP_ZONE).date)
        } catch (_: IllegalArgumentException) {
            date.take(ISO_DATE_LENGTH)
        } catch (_: DateTimeArithmeticException) {
            date.take(ISO_DATE_LENGTH)
        }
    }

    fun daysBetween(iso1: String, iso2: String): Int {
        val d1 = LocalDate.parse(iso1.take(10), isoFormatter)
        val d2 = LocalDate.parse(iso2.take(10), isoFormatter)
        return d1.daysUntil(d2)
    }

    private const val ISO_DATE_LENGTH = 10
}
