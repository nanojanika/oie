package ee.nano.domain.enum

import ee.nano.util.AppLanguage

enum class MedicationCategory(val labelEt: String, val labelEn: String, val icon: String) {
    ANTIHISTAMINE("Antihistamiin",  "Antihistamine",  "💊"),
    NASAL_SPRAY("Ninasprei",        "Nasal spray",    "👃"),
    EYE_DROPS("Silmatilgad",        "Eye drops",      "👁"),
    CORTICOSTEROID("Kortikosteroid","Corticosteroid", "💉"),
    DECONGESTANT("Dekongestant",    "Decongestant",   "🫁"),
    IMMUNOTHERAPY("Immunoteraapia", "Immunotherapy",  "🧬"),
    OTHER("Muu",                    "Other",          "💊");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt
}
