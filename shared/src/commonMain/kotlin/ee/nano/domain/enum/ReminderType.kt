package ee.nano.domain.enum

import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

enum class ReminderType(val labelKey: String) {
    DAYS("reminder.days"),
    WEEKLY("reminder.weekly"),
    MONTHLY("reminder.monthly"),
    WEEKDAYS("reminder.weekdays");

    fun label(lang: AppLanguage): String = AppStrings.get(labelKey, lang)
}
