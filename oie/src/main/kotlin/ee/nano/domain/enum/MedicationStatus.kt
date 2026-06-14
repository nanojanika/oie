package ee.nano.domain.enum

import ee.nano.util.AppLanguage

enum class MedicationStatus(val labelEt: String, val labelEn: String) {
    COMPLETED("Lõpetatud",   "Completed"),
    ACTIVE("Aktiivne",       "Active"),
    PLANNED("Planeeritud",   "Planned");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt
}
