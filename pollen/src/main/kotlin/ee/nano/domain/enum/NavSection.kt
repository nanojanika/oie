package ee.nano.domain.enum

import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

enum class NavSection(val labelKey: String) {
    POLLEN("nav.pollen"),
    DIARY("nav.diary"),
    ANALYSIS("nav.analysis"),
    POLLEN_FORECAST("nav.forecast"),
    SETTINGS("nav.settings");

    fun label(lang: AppLanguage): String = AppStrings.get(labelKey, lang)
}
