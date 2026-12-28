package ee.nano.domain.enum

import ee.nano.util.AppLanguage
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.format.char
import kotlinx.datetime.minus

enum class DateRangePreset(val labelEt: String, val labelEn: String, val days: Int) {
    DAYS_7("7 päeva",  "7 days",  7),
    DAYS_30("30 päeva", "30 days", 30),
    SEASON("3 kuud", "3 months", 90);

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt

    fun toRange(today: String, extraDays: Int = 0): String {
        val formatter = LocalDate.Format {
            day()
            char('.')
            monthNumber()
            char('.')
            year()
        }
        val end = LocalDate.parse(today)
        val start = end.minus(days + extraDays, DateTimeUnit.DAY)
        return "${formatter.format(start)},${formatter.format(end)}"
    }
}
