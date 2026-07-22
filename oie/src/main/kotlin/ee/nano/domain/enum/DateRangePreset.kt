package ee.nano.domain.enum

import ee.nano.util.AppLanguage

import java.text.SimpleDateFormat
import java.util.*

enum class DateRangePreset(val labelEt: String, val labelEn: String, val days: Int) {
    DAYS_7("7 päeva",  "7 days",  7),
    DAYS_30("30 päeva", "30 days", 30),
    SEASON("3 kuud", "3 months", 90);

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt

    fun toRange(extraDays: Int = 0): String {
        val fmt = SimpleDateFormat("dd.MM.yyyy", Locale.US)
        val end = Calendar.getInstance()
        val start = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -(days + extraDays)) }
        return "${fmt.format(start.time)},${fmt.format(end.time)}"
    }
}
