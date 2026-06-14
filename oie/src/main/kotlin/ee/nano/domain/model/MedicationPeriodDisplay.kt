package ee.nano.domain.model

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus

data class MedicationPeriodDisplay(
    val medicationName: String,
    val category:       MedicationCategory,
    val startDate:      String,
    val endDate:        String?,
    val status:         MedicationStatus
) {
    fun coversDate(date: String): Boolean =
        date >= startDate && (endDate == null || date <= endDate)
}
