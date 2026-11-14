package ee.nano.domain.enum

import ee.nano.util.AppLanguage

enum class DiarySubTab(val labelEt: String, val labelEn: String) {
    SYMPTOM("Päevamärge", "Marked day"),
    ALLERGY("Sümptom",    "Symptom"),
    MEDICATION("Ravim",   "Medication");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt
}
