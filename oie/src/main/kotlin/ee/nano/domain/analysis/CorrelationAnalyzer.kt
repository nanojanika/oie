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

        val wellbeingDates = symptomMarks.toSet()

        val medicatedDates = if (medicationPeriods.isEmpty() || startIso.isEmpty() || endIso.isEmpty()) {
            emptySet<String>()
        } else {
            DateUtils.generateDateSequence(startIso, endIso).filter { date ->
                medicationPeriods.any { it.isActiveOnDate(date) }
            }.toSet()
        }

        val allDates = if (startIso.isEmpty() || endIso.isEmpty()) {
            emptySet<String>()
        } else {
            DateUtils.generateDateSequence(startIso, endIso).toSet()
        }

        val diarySymptomSeverities = allDiarySymptoms.groupBy { it.diaryEntryId }
            .mapValues { (_, sList) -> sList.maxOfOrNull { it.severity } ?: 3 }
        val allergenSeverities = allergens.groupBy { it.diaryEntryId }
            .mapValues { (_, aList) -> aList.maxOfOrNull { it.severity } ?: 3 }

        val allergyDays = entries.mapNotNull { entry ->
            val sSev = diarySymptomSeverities[entry.id] ?: 0
            val aSev = allergenSeverities[entry.id] ?: 0
            val oSev = if (entry.overallSeverity >= 3) (entry.overallSeverity / 2).coerceIn(1, 5) else 0

            val maxSev = maxOf(sSev, aSev, oSev)
            if (maxSev > 0) entry.date to maxSev else null
        }.toMap()

        val allergyDates = allergyDays.keys

        val symptomsByDate = entries.filter { it.date in allergyDates }
            .associate { entry -> entry.date to allDiarySymptoms.filter { it.diaryEntryId == entry.id } }

        val oieByDate: Map<String, Map<Int, Float>> = oieMeasurements
            .groupBy { it.measured.take(10) }
            .mapValues { (_, readings) ->
                readings.groupBy { it.indicator }
                    .mapValues { (_, r) -> r.maxOfOrNull { it.value.toFloatOrNull() ?: 0f } ?: 0f }
            }

        val positiveOieByDate: Map<String, Map<OieIndicator, Float>> = oieMeasurements
            .mapNotNull { measurement ->
                if (measurement.isForecast) return@mapNotNull null
                val indicator = OieIndicator.fromId(measurement.indicator) ?: return@mapNotNull null
                val value = measurement.value.toFloatOrNull()
                    ?.takeIf { it.isFinite() && it > 0f }
                    ?: return@mapNotNull null
                Triple(measurement.measured.take(10), indicator, value)
            }
            .groupBy { it.first }
            .mapValues { (_, dailyReadings) ->
                dailyReadings.groupBy { it.second }
                    .mapValues { (_, indicatorReadings) -> indicatorReadings.maxOf { it.third } }
            }

        fun oieValuesFor(dates: List<String>): List<OieValueSummary> =
            OieIndicator.entries.mapNotNull { indicator ->
                val dailyMaxima = dates.mapNotNull { date -> positiveOieByDate[date]?.get(indicator) }
                if (dailyMaxima.isEmpty()) return@mapNotNull null
                
                val totalCount = dailyMaxima.size
                val medicatedCount = dates.count { date -> 
                    (positiveOieByDate[date]?.get(indicator) ?: 0f) > 0f && date in medicatedDates 
                }
                val nonMedicatedCount = totalCount - medicatedCount

                val exposedDates = allDates.filter { date ->
                    (positiveOieByDate[date]?.get(indicator) ?: 0f) > 0f
                }
                val exposedCount = exposedDates.size
                val medicatedExposedCount = exposedDates.count { it in medicatedDates }
                val nonMedicatedExposedCount = exposedCount - medicatedExposedCount

                OieValueSummary(
                    indicator = indicator,
                    averageValue = dailyMaxima.average().toFloat(),
                    totalCount = totalCount,
                    medicatedCount = medicatedCount,
                    nonMedicatedCount = nonMedicatedCount,
                    exposedCount = exposedCount,
                    medicatedExposedCount = medicatedExposedCount,
                    nonMedicatedExposedCount = nonMedicatedExposedCount
                )
            }

        val entryDatesById = entries.associate { it.id to it.date }
        val symptomDates = allDiarySymptoms.mapNotNull { diarySymptom ->
            val date = entryDatesById[diarySymptom.diaryEntryId] ?: return@mapNotNull null
            val symptom = symptomMap[diarySymptom.symptomId] ?: SymptomRecord(
                id = diarySymptom.symptomId,
                nameEt = UNKNOWN_RECORDED_SYMPTOM_ET,
                icon = "🤧"
            )
            symptom to date
        }.groupBy({ it.first }, { it.second })

        val wellbeingOieValues = oieValuesFor(symptomMarks)
        val allergySymptomOieValues = symptomDates.entries
            .sortedWith(compareBy<Map.Entry<SymptomRecord, List<String>>> { it.key.nameEt }.thenBy { it.key.id })
            .map { (symptom, dates) ->
                val totalCount = dates.size
                val medicatedCount = dates.count { it in medicatedDates }
                val nonMedicatedCount = totalCount - medicatedCount

                SymptomOieSummary(
                    symptom = symptom,
                    oieValues = oieValuesFor(dates),
                    totalCount = totalCount,
                    medicatedCount = medicatedCount,
                    nonMedicatedCount = nonMedicatedCount
                )
            }

        val allIndicatorIds = oieMeasurements.map { it.indicator }.toSet()

        val wellbeingCorrelations = allIndicatorIds.map { id ->
            val dataPoints = oieByDate.entries
                .mapNotNull { (date, iMap) -> iMap[id]?.let { date to it } }
                .sortedBy { it.first }

            val symptomDays = dataPoints.filter { it.first in wellbeingDates }
            var overlapCount = 0
            symptomDays.forEach { (_, oieValue) ->
                if (oieValue >= 1.0f) overlapCount++
            }

            val overlapRatio = if (symptomDays.isEmpty()) 0f else overlapCount.toFloat() / symptomDays.size

            var strength = when {
                symptomDays.isEmpty() -> CorrelationStrength.NONE
                overlapRatio > 0.60f  -> CorrelationStrength.HIGH
                overlapRatio > 0.30f  -> CorrelationStrength.MODERATE
                overlapRatio > 0.10f  -> CorrelationStrength.LOW
                else                  -> CorrelationStrength.NONE
            }

            val symptomDayValues    = symptomDays.map { it.second }
            val nonSymptomDayValues = dataPoints.filter { it.first !in wellbeingDates }.map { it.second }
            val sAvg  = if (symptomDayValues.isEmpty())    0f else symptomDayValues.average().toFloat()
            val nsAvg = if (nonSymptomDayValues.isEmpty()) 0f else nonSymptomDayValues.average().toFloat()

            strength = boostStrength(strength, overlapRatio, sAvg)

            val sRatio = if (nsAvg < 0.5f) { if (sAvg > 1f) 4f else 1f } else sAvg / nsAvg
            val finalRatio = (overlapRatio * 1000f) + (overlapCount.toFloat()) + (sRatio / 100f)

            IndicatorCorrelation(id, OieIndicator.fromId(id), strength, overlapCount, sAvg, nsAvg, finalRatio, dataPoints)
        }.sortedWith(
            compareByDescending<IndicatorCorrelation> { it.overlapCount }
                .thenByDescending { it.symptomDayAvg }
                .thenByDescending { it.ratio }
        )

        val allergyImpacts = allIndicatorIds.map { id ->
            val dataPoints = oieByDate.entries
                .mapNotNull { (date, iMap) -> iMap[id]?.let { date to it } }
                .sortedBy { it.first }

            val symptomDays = dataPoints.filter { it.first in allergyDates }
            val overlapCount = symptomDays.count { (_, oieValue) -> oieValue > 0f }

            val overlapRatio = if (symptomDays.isEmpty()) 0f else overlapCount.toFloat() / symptomDays.size

            var strength = when {
                symptomDays.isEmpty() -> CorrelationStrength.NONE
                overlapRatio > 0.60f  -> CorrelationStrength.HIGH
                overlapRatio > 0.30f  -> CorrelationStrength.MODERATE
                overlapRatio > 0.10f  -> CorrelationStrength.LOW
                else                  -> CorrelationStrength.NONE
            }

            val symptomDayValues    = symptomDays.map { it.second }
            val nonSymptomDayValues = dataPoints.filter { it.first !in allergyDates }.map { it.second }
            val sAvg  = if (symptomDayValues.isEmpty())    0f else symptomDayValues.average().toFloat()
            val nsAvg = if (nonSymptomDayValues.isEmpty()) 0f else nonSymptomDayValues.average().toFloat()

            strength = boostStrength(strength, overlapRatio, sAvg)

            val sRatio = if (nsAvg < 0.5f) { if (sAvg > 1f) 4f else 1f } else sAvg / nsAvg
            val finalRatio = (overlapRatio * 1000f) + (overlapCount.toFloat()) + (sRatio / 100f)

            val symptomFrequenciesOnOieDays = symptomDays
                .filter { (_, oieValue) -> oieValue > 0f }
                .flatMap { (date, _) -> symptomsByDate[date] ?: emptyList() }
                .groupingBy { it.symptomId }
                .eachCount()
                .mapNotNull { (symptomId, count) ->
                    symptomMap[symptomId]?.let { it to count }
                }
                .sortedByDescending { it.second }


            IndicatorCorrelation(
                indicatorId      = id,
                indicator        = OieIndicator.fromId(id),
                strength         = strength,
                overlapCount     = overlapCount,
                symptomDayAvg    = sAvg,
                nonSymptomDayAvg = nsAvg,
                ratio            = finalRatio,
                dataPoints       = dataPoints,
                symptomFrequencies = symptomFrequenciesOnOieDays
            )
        }.sortedWith(
            compareByDescending<IndicatorCorrelation> { it.overlapCount }
                .thenByDescending { it.symptomDayAvg }
                .thenByDescending { it.ratio }
        )

        val allImpacts = (allergyImpacts + wellbeingCorrelations)
            .filter { it.strength != CorrelationStrength.NONE }

        val indicatorStats = allImpacts.groupBy { it.indicatorId }
            .mapValues { (_, correlations) ->
                val maxOverlap = correlations.maxOf { it.overlapCount }
                val maxStrength = correlations.maxOf { it.strength.ordinal }
                val maxRatio = correlations.maxOf { it.ratio }
                val indicator = correlations.first().indicator
                Triple(maxOverlap, maxStrength, maxRatio) to indicator
            }

        val bestStats = indicatorStats.values.map { it.first }
            .sortedWith(
                compareByDescending<Triple<Int, Int, Float>> { it.first }
                    .thenByDescending { it.second }
                    .thenByDescending { it.third }
            ).firstOrNull()

        val dominantTriggers = if (bestStats == null) emptyList() else {
            indicatorStats.filter { 
                it.value.first.first == bestStats.first &&
                it.value.first.second == bestStats.second
            }
                .mapNotNull { it.value.second }
        }
        val dominantCount = bestStats?.first ?: 0
        val dominantStrength = if (bestStats != null) CorrelationStrength.values()[bestStats.second] else CorrelationStrength.NONE

        val symptomEntriesMap = allDiarySymptoms.groupBy { it.symptomId }
        val symptomFrequency = symptomEntriesMap.entries
            .mapNotNull { (id, dsList) ->
                val symptom = symptomMap[id] ?: return@mapNotNull null
                val entryDates = dsList.mapNotNull { entryDatesById[it.diaryEntryId] }
                val total = entryDates.size
                val medicated = entryDates.count { it in medicatedDates }
                SymptomFrequency(symptom, total, medicated, total - medicated)
            }
            .sortedByDescending { it.totalCount }

        val allergenCountMap = mutableMapOf<Pair<String, AllergenCategory>, Int>()
        allergens.forEach { a ->
            val key = a.name to a.category
            allergenCountMap[key] = (allergenCountMap[key] ?: 0) + 1
        }
        val allergenFrequency = allergenCountMap.entries
            .map { (k, count) -> Triple(k.first, k.second, count) }
            .sortedByDescending { it.third }

        val timePattern = entries.groupingBy { it.timeSlot }.eachCount()

        val wellbeingCount = symptomMarks.size
        val wellbeingMedicatedCount = symptomMarks.count { it in medicatedDates }
        val wellbeingNonMedicatedCount = wellbeingCount - wellbeingMedicatedCount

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
            wellbeingCorrelations = wellbeingCorrelations,
            allergyImpacts        = allergyImpacts,
            dominantTriggers      = dominantTriggers,
            dominantStrength      = dominantStrength,
            dominantCount         = dominantCount,
            symptomFrequency      = symptomFrequency,
            allergenFrequency     = allergenFrequency,
            timeOfDayPattern      = timePattern,
            totalEntries          = entries.size,
            totalSymptomDays      = (wellbeingDates + allergyDates).size,
            totalDays             = totalDays,
            medicationPeriods     = medicationPeriods,
            totalMedicationDays   = totalMedicationDays,
            wellbeingCount        = wellbeingCount,
            wellbeingMedicatedCount = wellbeingMedicatedCount,
            wellbeingNonMedicatedCount = wellbeingNonMedicatedCount,
            isOieDataAvailable = oieMeasurements.isNotEmpty(),
            wellbeingOieValues = wellbeingOieValues,
            allergySymptomOieValues = allergySymptomOieValues
        )
    }

    private fun boostStrength(baseStrength: CorrelationStrength, overlapRatio: Float, sAvg: Float): CorrelationStrength {
        if (overlapRatio > 0.4f && sAvg < 5.0f && baseStrength != CorrelationStrength.NONE) {
            return when (baseStrength) {
                CorrelationStrength.LOW -> CorrelationStrength.MODERATE
                CorrelationStrength.MODERATE -> CorrelationStrength.HIGH
                else -> baseStrength
            }
        }
        return baseStrength
    }

    private fun getThreshold(severity: Int): Float = when (severity) {
        5 -> 1.0f
        4 -> 5.0f
        3 -> 20.0f
        2 -> 50.0f
        1 -> 100.0f
        else -> 20.0f
    }

    private const val UNKNOWN_RECORDED_SYMPTOM_ET = "Märgitud sümptom"
}
