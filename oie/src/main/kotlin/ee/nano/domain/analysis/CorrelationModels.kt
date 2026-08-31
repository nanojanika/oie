package ee.nano.domain.analysis

import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.SymptomRecord
import ee.nano.util.AppLanguage

enum class CorrelationStrength {
    NONE,
    LOW,
    MODERATE,
    HIGH;

    fun displayName(lang: AppLanguage): String {
        return when (this) {
            NONE -> if (lang == AppLanguage.ET) "Puudub" else "None"
            LOW -> if (lang == ee.nano.util.AppLanguage.ET) "Nõrk" else "Low"
            MODERATE -> if (lang == ee.nano.util.AppLanguage.ET) "Mõõdukas" else "Moderate"
            HIGH -> if (lang == ee.nano.util.AppLanguage.ET) "Tugev" else "Strong"
        }
    }
}

data class IndicatorCorrelation(
    val indicatorId: Int,
    val indicator:   OieIndicator?,
    val strength:    CorrelationStrength,
    val overlapCount: Int,
    val symptomDayAvg: Float,
    val nonSymptomDayAvg: Float,
    val ratio: Float,
    val dataPoints: List<Pair<String, Float>>,
    val symptomFrequencies: List<Pair<SymptomRecord, Int>> = emptyList()
)

data class OieValueSummary(
    val indicator: OieIndicator,
    val averageValue: Float,
    val totalCount: Int = 0,
    val medicatedCount: Int = 0,
    val nonMedicatedCount: Int = 0,
    val exposedCount: Int = 0,
    val medicatedExposedCount: Int = 0,
    val nonMedicatedExposedCount: Int = 0
)

data class SymptomOieSummary(
    val symptom: SymptomRecord,
    val oieValues: List<OieValueSummary>,
    val totalCount: Int = 0,
    val medicatedCount: Int = 0,
    val nonMedicatedCount: Int = 0
)

data class SymptomFrequency(
    val symptom: SymptomRecord,
    val totalCount: Int,
    val medicatedCount: Int,
    val nonMedicatedCount: Int
)

data class CorrelationResult(
    val wellbeingCorrelations: List<IndicatorCorrelation>,
    val allergyImpacts:        List<IndicatorCorrelation>,
    val dominantTriggers:      List<OieIndicator>,
    val dominantStrength:      CorrelationStrength,
    val dominantCount:         Int = 0,
    val symptomFrequency:      List<SymptomFrequency>,
    val allergenFrequency:     List<Triple<String, AllergenCategory, Int>>,
    val timeOfDayPattern:      Map<TimeSlot, Int>,
    val totalEntries:          Int,
    val totalSymptomDays:      Int,
    val totalDays:             Int = 0,
    val medicationPeriods:     List<MedicationPeriodDisplay> = emptyList(),
    val totalMedicationDays:   Int = 0,
    val wellbeingCount:        Int = 0,
    val wellbeingMedicatedCount: Int = 0,
    val wellbeingNonMedicatedCount: Int = 0,
    val isOieDataAvailable: Boolean = true,
    val wellbeingOieValues: List<OieValueSummary> = emptyList(),
    val allergySymptomOieValues: List<SymptomOieSummary> = emptyList()
)
