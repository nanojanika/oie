package ee.nano.domain.enum

import ee.nano.util.AppLanguage

enum class DiarySubTab(val labelEt: String, val labelEn: String) {
    SYMPTOM("Enesetunne", "Well-being"),
    ALLERGY("Allergia",   "Allergy"),
    MEDICATION("Ravim",   "Medication");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt
}
