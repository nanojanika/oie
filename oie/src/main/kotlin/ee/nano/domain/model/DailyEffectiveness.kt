package ee.nano.domain.model

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity

data class DailyEffectiveness(
    val date: String,
    val dominantOie: OieIndicator?,
    val oieSeverity: OieSeverity,
    val hasSymptoms: Boolean,
    val hasMarkedDay: Boolean = false,
    val symptoms: List<SymptomRecord>,
    val isMedicationDay: Boolean,
    val isMedicationCourseActive: Boolean = false,
    val medications: List<MedicationRecord>,
    val runningMedications: List<MedicationRecord> = emptyList(),
    val oieMeasurements: Map<OieIndicator, Float> = emptyMap(),
    val isOieUnknown: Boolean = false
)
