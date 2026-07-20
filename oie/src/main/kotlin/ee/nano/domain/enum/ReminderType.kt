package ee.nano.domain.enum

import ee.nano.util.AppLanguage

enum class ReminderType(val labelEt: String, val labelEn: String) {
    DAYS("Intervalliga",   "Interval"),
    WEEKLY("Iga nädal",    "Weekly"),
    MONTHLY("Iga kuu",     "Monthly"),
    WEEKDAYS("Nädalapäevad", "Weekdays");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt
}
