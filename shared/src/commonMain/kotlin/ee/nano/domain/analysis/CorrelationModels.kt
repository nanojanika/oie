package ee.nano.domain.analysis

import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.SymptomDayCount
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
    val indicator:   PollenIndicator?,
    val strength:    CorrelationStrength,
    val overlapCount: Int,
    val overlapRatio: Float,
    val markedDayAvg: Float,
    val nonMarkedDayAvg: Float,
    val ratio: Float,
    val dataPoints: List<DayValue>,
    val symptomFrequencies: List<SymptomDayCount> = emptyList()
)

data class DayValue(
    val date: String,
    val value: Float
)

data class AllergenCount(
    val name: String,
    val category: AllergenCategory,
    val count: Int
)

data class PollenValueSummary(
    val indicator: PollenIndicator,
    val averageValue: Float,
    val totalCount: Int = 0,
    val medicatedCount: Int = 0,
    val nonMedicatedCount: Int = 0,
    val exposedCount: Int = 0,
    val medicatedExposedCount: Int = 0,
    val nonMedicatedExposedCount: Int = 0,
    val otherMedicineCount: Int = 0
)

data class SymptomPollenSummary(
    val symptom: SymptomRecord,
    val pollenValues: List<PollenValueSummary>,
    val totalCount: Int = 0,
    val medicatedCount: Int = 0,
    val nonMedicatedCount: Int = 0,
    val otherMedicineCount: Int = 0
)

data class SymptomFrequency(
    val symptom: SymptomRecord,
    val totalCount: Int,
    val medicatedCount: Int,
    val nonMedicatedCount: Int,
    val otherMedicineCount: Int = 0
)

data class CorrelationResult(
    val markedDayCorrelations: List<IndicatorCorrelation>,
    val allergyImpacts:        List<IndicatorCorrelation>,
    val dominantTriggers:      List<PollenIndicator>,
    val dominantStrength:      CorrelationStrength,
    val dominantCount:         Int = 0,
    val symptomFrequency:      List<SymptomFrequency>,
    val allergenFrequency:     List<AllergenCount>,
    val timeOfDayPattern:      Map<TimeSlot, Int>,
    val totalEntries:          Int,
    val totalSymptomDays:      Int,
    val totalDays:             Int = 0,
    val medicationPeriods:     List<MedicationPeriodDisplay> = emptyList(),
    val totalMedicationDays:   Int = 0,
    val markedDayCount:        Int = 0,
    val markedDayMedicatedCount: Int = 0,
    val markedDayNonMedicatedCount: Int = 0,
    val markedDayOtherMedicineCount: Int = 0,
    val isPollenDataAvailable: Boolean = true,
    val markedDayPollenValues: List<PollenValueSummary> = emptyList(),
    val allergySymptomPollenValues: List<SymptomPollenSummary> = emptyList(),
    val savedCopyUpTo: String? = null,
    val filter: OverlapFilter = OverlapFilter()
)
