package ee.nano.domain.analysis

import ee.nano.util.*
import ee.nano.ui.theme.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.analysis.*
import ee.nano.data.local.*
import ee.nano.data.remote.*
import ee.nano.sync.*
import ee.nano.sync.firestore.*
import ee.nano.notification.*
import ee.nano.ui.common.*
import ee.nano.ui.navigation.*
import ee.nano.ui.oie.*
import ee.nano.ui.diary.*
import ee.nano.ui.analysis.*
import ee.nano.ui.settings.*
import ee.nano.ui.auth.*
import ee.nano.app.*

enum class CorrelationStrength(val labelEt: String) {
    NONE("Puudub"),
    LOW("Nõrk"),
    MODERATE("Mõõdukas"),
    HIGH("Tugev")
}

data class IndicatorCorrelation(
    val indicatorId: Int,
    val indicator:   OieIndicator?,
    val strength:    CorrelationStrength,
    val symptomDayAvg: Float,
    val nonSymptomDayAvg: Float,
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
    val medicationPeriods:     List<MedicationPeriodDisplay> = emptyList(),
    val totalMedicationDays:   Int = 0
)

private fun generateDateSequence(start: String, end: String): Sequence<String> = sequence {
    if (start.isEmpty() || end.isEmpty() || start > end) return@sequence
    val cal = java.util.Calendar.getInstance()
    val parts = start.split("-")
    if (parts.size != 3) return@sequence
    cal.set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt(), 0, 0, 0)
    cal.set(java.util.Calendar.MILLISECOND, 0)
    while (true) {
        val iso = "%04d-%02d-%02d".format(
            cal.get(java.util.Calendar.YEAR),
            cal.get(java.util.Calendar.MONTH) + 1,
            cal.get(java.util.Calendar.DAY_OF_MONTH)
        )
        if (iso > end) break
        yield(iso)
        cal.add(java.util.Calendar.DAY_OF_MONTH, 1)
    }
}

object CorrelationAnalyzer {

    fun analyze(
        entries:             List<DiaryEntry>,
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

        val symptomDates = entriesByDate
            .filter { (_, dayEntries) -> dayEntries.any { it.overallSeverity >= 4 } }
            .keys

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
                dataPoints       = dataPoints
            )
        }.sortedByDescending { it.strength.ordinal }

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
            generateDateSequence(startIso, endIso).count { date ->
                medicationPeriods.any { it.coversDate(date) }
            }
        }

        return CorrelationResult(
            indicatorCorrelations = indicatorCorrelations,
            dominantTrigger       = dominant?.indicator,
            dominantStrength      = dominant?.strength ?: CorrelationStrength.NONE,
            symptomFrequency      = symptomFrequency,
            allergenFrequency     = allergenFrequency,
            timeOfDayPattern      = timePattern,
            totalEntries          = entries.size,
            totalSymptomDays      = symptomDates.size,
            medicationPeriods     = medicationPeriods,
            totalMedicationDays   = totalMedicationDays
        )
    }
}
