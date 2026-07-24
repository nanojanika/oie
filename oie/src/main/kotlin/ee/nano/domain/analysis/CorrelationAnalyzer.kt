package ee.nano.domain.analysis

import ee.nano.util.DateUtils
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.SymptomRecord

enum class CorrelationStrength {
    NONE,
    LOW,
    MODERATE,
    HIGH;

    fun displayName(lang: ee.nano.util.AppLanguage): String {
        return when (this) {
            NONE -> if (lang == ee.nano.util.AppLanguage.ET) "Puudub" else "None"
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
    val symptomDayAvg: Float,
    val nonSymptomDayAvg: Float,
    val ratio: Float,
    val dataPoints: List<Pair<String, Float>>
)

data class CorrelationResult(
    val indicatorCorrelations: List<IndicatorCorrelation>,
    val dominantTrigger:       OieIndicator?,
    val dominantStrength:      CorrelationStrength,
    val symptomFrequency:      List<Pair<SymptomRecord, Int>>,
    val allergenFrequency:     List<Triple<String, AllergenCategory, Int>>,
    val timeOfDayPattern:      Map<TimeSlot, Int>,
    val totalEntries:          Int,
    val totalSymptomDays:      Int,
    val totalDays:             Int = 0,
    val medicationPeriods:     List<MedicationPeriodDisplay> = emptyList(),
    val totalMedicationDays:   Int = 0
)



object CorrelationAnalyzer {

    fun analyze(
        entries:             List<DiaryEntry>,
        symptomMarks:        List<String> = emptyList(),
        allDiarySymptoms:    List<DiarySymptom>,
        symptoms:            List<SymptomRecord>,
        allergens:           List<AllergenEntry>,
        oieMeasurements:  List<OieMeasurement>,
        medicationPeriods:   List<MedicationPeriodDisplay> = emptyList(),
        startIso:            String = "",
        endIso:              String = ""
    ): CorrelationResult {
        val symptomMap = symptoms.associateBy { it.id }

        val entriesByDate = entries.groupBy { it.date }
        val allergenEntryIds = allergens.map { it.diaryEntryId }.toSet()
        val allergenDates = entries.filter { it.id in allergenEntryIds }.map { it.date }.toSet()

        val symptomDates = (entriesByDate
            .filter { (_, dayEntries) -> dayEntries.any { it.overallSeverity >= 3 } }
            .keys + symptomMarks + allergenDates).toSet()

        val oieByDate: Map<String, Map<Int, Float>> = oieMeasurements
            .groupBy { it.measured.take(10) }
            .mapValues { (_, readings) ->
                readings.groupBy { it.indicator }
                    .mapValues { (_, r) -> r.maxOfOrNull { it.value.toFloatOrNull() ?: 0f } ?: 0f }
            }

        val allIndicatorIds = oieMeasurements.map { it.indicator }.toSet()

        val indicatorCorrelations = allIndicatorIds.map { id ->
            val dataPoints = oieByDate.entries
                .mapNotNull { (date, iMap) -> iMap[id]?.let { date to it } }
                .sortedBy { it.first }

            val symptomDayValues    = dataPoints.filter { it.first in symptomDates }.map { it.second }
            val nonSymptomDayValues = dataPoints.filter { it.first !in symptomDates }.map { it.second }

            val sAvg  = if (symptomDayValues.isEmpty())    0f else symptomDayValues.average().toFloat()
            val nsAvg = if (nonSymptomDayValues.isEmpty()) 0f else nonSymptomDayValues.average().toFloat()

            val ratio = if (nsAvg < 0.5f) {
                if (sAvg > 1f) 4f else 1f
            } else sAvg / nsAvg

            val strength = when {
                sAvg < 1f   -> CorrelationStrength.NONE
                ratio < 1.2f -> CorrelationStrength.NONE
                ratio < 1.8f -> CorrelationStrength.LOW
                ratio < 2.5f -> CorrelationStrength.MODERATE
                else         -> CorrelationStrength.HIGH
            }

            IndicatorCorrelation(
                indicatorId      = id,
                indicator        = OieIndicator.fromId(id),
                strength         = strength,
                symptomDayAvg    = sAvg,
                nonSymptomDayAvg = nsAvg,
                ratio            = ratio,
                dataPoints       = dataPoints
            )
        }.sortedWith(
            compareByDescending<IndicatorCorrelation> { it.strength.ordinal }
                .thenByDescending { it.ratio }
        )

        val dominant = indicatorCorrelations.firstOrNull { it.strength != CorrelationStrength.NONE }

        val symptomCountMap = mutableMapOf<Long, Int>()
        allDiarySymptoms.forEach { ds -> symptomCountMap[ds.symptomId] = (symptomCountMap[ds.symptomId] ?: 0) + 1 }
        val symptomFrequency = symptomCountMap.entries
            .mapNotNull { (id, count) -> symptomMap[id]?.let { it to count } }
            .sortedByDescending { it.second }

        val allergenCountMap = mutableMapOf<Pair<String, AllergenCategory>, Int>()
        allergens.forEach { a ->
            val key = a.name to a.category
            allergenCountMap[key] = (allergenCountMap[key] ?: 0) + 1
        }
        val allergenFrequency = allergenCountMap.entries
            .map { (k, count) -> Triple(k.first, k.second, count) }
            .sortedByDescending { it.third }

        val timePattern = entries.groupingBy { it.timeSlot }.eachCount()

        val totalMedicationDays: Int = if (medicationPeriods.isEmpty() || startIso.isEmpty() || endIso.isEmpty()) {
            0
        } else {
            DateUtils.generateDateSequence(startIso, endIso).count { date ->
                medicationPeriods.any { it.coversDate(date) }
            }
        }

        val totalDays = if (startIso.isNotEmpty() && endIso.isNotEmpty()) {
            DateUtils.generateDateSequence(startIso, endIso).count()
        } else 0

        return CorrelationResult(
            indicatorCorrelations = indicatorCorrelations,
            dominantTrigger       = dominant?.indicator,
            dominantStrength      = dominant?.strength ?: CorrelationStrength.NONE,
            symptomFrequency      = symptomFrequency,
            allergenFrequency     = allergenFrequency,
            timeOfDayPattern      = timePattern,
            totalEntries          = entries.size,
            totalSymptomDays      = symptomDates.size,
            totalDays             = totalDays,
            medicationPeriods     = medicationPeriods,
            totalMedicationDays   = totalMedicationDays
        )
    }
}
