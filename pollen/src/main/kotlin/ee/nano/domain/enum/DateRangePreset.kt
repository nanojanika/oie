package ee.nano.domain.enum

import ee.nano.util.AppLanguage
import ee.nano.util.DateUtils
import java.time.LocalDate
import java.time.format.DateTimeFormatter

enum class DateRangePreset(val labelEt: String, val labelEn: String, val days: Int) {
    DAYS_7("7 päeva",  "7 days",  7),
    DAYS_30("30 päeva", "30 days", 30),
    SEASON("3 kuud", "3 months", 90);

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt

    fun toRange(today: String, extraDays: Int = 0): String {
        val formatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
        val end = LocalDate.parse(today)
        val start = end.minusDays((days + extraDays).toLong())
        return "${start.format(formatter)},${end.format(formatter)}"
    }
}
