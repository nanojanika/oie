package ee.nano.domain.enum

import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

enum class MedicationStatus(val labelKey: String) {
    COMPLETED("med.status.completed"),
    ACTIVE("med.status.active"),
    PLANNED("med.status.planned");

    fun label(lang: AppLanguage): String = AppStrings.get(labelKey, lang)
}
