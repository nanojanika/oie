package ee.nano.ui.analysis.baseline

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomRecord

internal val ee.nano.domain.model.DailyEffectiveness.takenMedication: Boolean get() = isMedicationDay

@Suppress("FunctionName", "LongParameterList")
internal fun DailyEffectiveness(
    date: String,
    dominantOie: OieIndicator?,
    oieSeverity: OieSeverity,
    hasSymptoms: Boolean,
    hasMarkedDay: Boolean = false,
    symptoms: List<SymptomRecord>,
    takenMedication: Boolean,
    isMedicationCourseActive: Boolean = false,
    medications: List<MedicationRecord>
) = ee.nano.domain.model.DailyEffectiveness(
    date = date,
    dominantOie = dominantOie,
    oieSeverity = oieSeverity,
    hasSymptoms = hasSymptoms,
    hasMarkedDay = hasMarkedDay,
    symptoms = symptoms,
    isMedicationDay = takenMedication,
    isMedicationCourseActive = isMedicationCourseActive,
    medications = medications
)
