package ee.nano.domain.enum

import ee.nano.util.AppLanguage

enum class ActiveTab(val labelEt: String, val labelEn: String) {
    CURRENT("Trendid",   "Trends"),
    HISTORY("Väärtused", "Values");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt

    companion object {
        fun fromSavedName(name: String?): ActiveTab = entries.firstOrNull { it.name == name } ?: CURRENT
    }
}
