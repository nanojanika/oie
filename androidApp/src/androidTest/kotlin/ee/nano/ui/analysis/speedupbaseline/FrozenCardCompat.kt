package ee.nano.ui.analysis.speedupbaseline

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomRecord

internal val ee.nano.domain.model.DailyEffectiveness.takenMedication: Boolean get() = isMedicationDay

@Suppress("FunctionName", "LongParameterList")
internal fun DailyEffectiveness(
    date: String,
    dominantPollen: PollenIndicator?,
    pollenSeverity: PollenSeverity,
    hasSymptoms: Boolean,
    hasMarkedDay: Boolean = false,
    symptoms: List<SymptomRecord>,
    takenMedication: Boolean,
    isMedicationCourseActive: Boolean = false,
    medications: List<MedicationRecord>
) = ee.nano.domain.model.DailyEffectiveness(
    date = date,
    dominantPollen = dominantPollen,
    pollenSeverity = pollenSeverity,
    hasSymptoms = hasSymptoms,
    hasMarkedDay = hasMarkedDay,
    symptoms = symptoms,
    isMedicationDay = takenMedication,
    isMedicationCourseActive = isMedicationCourseActive,
    medications = medications
)
