package ee.nano.domain.model

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity

data class DailyEffectiveness(
    val date: String,
    val dominantPollen: PollenIndicator?,
    val pollenSeverity: PollenSeverity,
    val hasSymptoms: Boolean,
    val hasMarkedDay: Boolean = false,
    val symptoms: List<SymptomRecord>,
    val isMedicationDay: Boolean,
    val isMedicationCourseActive: Boolean = false,
    val medications: List<MedicationRecord>,
    val runningMedications: List<MedicationRecord> = emptyList(),
    val pollenMeasurements: Map<PollenIndicator, Float> = emptyMap(),
    val isPollenUnknown: Boolean = false,
    val shown: ShownDay = ShownDay(
        pollen = dominantPollen,
        severity = pollenSeverity,
        hasSymptoms = hasSymptoms,
        hasDayMark = hasMarkedDay,
        doses = DayDoses(if (isMedicationDay) DoseGroup.CHOSEN else DoseGroup.NONE)
    )
)

data class ShownDay(
    val pollen: PollenIndicator?,
    val severity: PollenSeverity,
    val hasSymptoms: Boolean,
    val hasDayMark: Boolean,
    val doses: DayDoses,
    val isCompared: Boolean = true
)
