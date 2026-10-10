package ee.nano.domain.analysis

import ee.nano.util.DateUtils
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.SymptomDayCount
import ee.nano.domain.model.SymptomRecord

data class DatedStation(val date: String, val station: OieStation)

private class AllergyDayEntry(val entry: DiaryEntry, val record: DatedStation, val strength: Int)

private class TriggerStats(val overlapCount: Int, val strengthOrdinal: Int, val best: IndicatorCorrelation)

private class IndicatorScore(
    val strength: CorrelationStrength,
    val overlapCount: Int,
    val overlapRatio: Float,
    val dayAvg: Float,
    val nonDayAvg: Float,
    val sRatio: Float
)

object CorrelationAnalyzer {

    fun analyze(
        entries:             List<DiaryEntry>,
        symptomMarks:        List<DatedStation> = emptyList(),
        allDiarySymptoms:    List<DiarySymptom>,
        symptoms:            List<SymptomRecord>,
        allergens:           List<AllergenEntry>,
        oieByStation:     Map<OieStation, List<OieMeasurement>>,
        medicationPeriods:   List<MedicationPeriodDisplay> = emptyList(),
        startIso:            String = "",
        endIso:              String = ""
    ): CorrelationResult {
        val symptomMap = symptoms.associateBy { it.id }

        val markedRecords = symptomMarks.distinct()
        val markedDayDates = markedRecords.map { it.date }.toSet()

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

        val diarySymptomsByEntry = allDiarySymptoms.groupBy { it.diaryEntryId }
        val diarySymptomSeverities = diarySymptomsByEntry
            .mapValues { (_, sList) -> sList.maxOfOrNull { it.feeling() } ?: 0 }
        val allergenSeverities = allergens.groupBy { it.diaryEntryId }
            .mapValues { (_, aList) -> aList.maxOfOrNull { it.severity } ?: 0 }

        val allergyEntries: List<AllergyDayEntry> = entries.mapNotNull { entry ->
            val sSev = diarySymptomSeverities[entry.id]
            val aSev = allergenSeverities[entry.id]
            if (sSev == null && aSev == null) return@mapNotNull null
            AllergyDayEntry(entry, DatedStation(entry.date, OieStation.fromIdOrDefault(entry.stationId)), maxOf(sSev ?: 0, aSev ?: 0))
        }

        val allergyDays: Map<DatedStation, Int> = allergyEntries
            .groupBy({ it.record }, { it.strength })
            .mapValues { (_, severities) -> severities.max() }

        val allergyRecords = allergyDays.keys
        val allergyDates = allergyRecords.map { it.date }.toSet()

        val symptomsByRecord: Map<DatedStation, List<DiarySymptom>> = allergyEntries
            .groupBy({ it.record }, { it.entry })
            .mapValues { (_, sameRecordEntries) ->
                sameRecordEntries
                    .flatMap { diarySymptomsByEntry[it.id].orEmpty() }
                    .groupBy { it.symptomId }
                    .values
                    .map { sameSymptom -> sameSymptom.maxBy { it.feeling() } }
            }

        fun dailyMaxima(
            records: Collection<DatedStation>,
            valueOf: (DatedStation) -> Float?
        ): Map<String, Float> = records
            .mapNotNull { record -> valueOf(record)?.takeIf { it.isFinite() }?.let { record.date to it } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, values) -> values.max() }
            .toSortedMap()

        val locatedReadings: List<Pair<DatedStation, OieMeasurement>> =
            oieByStation.flatMap { (station, readings) ->
                readings.map { DatedStation(it.date, station) to it }
            }

        val oieByStationDate: Map<DatedStation, Map<Int, Float>> = locatedReadings
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, readings) ->
                readings.groupBy { it.indicator }
                    .mapValues { (_, r) -> r.maxOfOrNull { it.concentration ?: 0f } ?: 0f }
            }

        val positiveOieByStationDate: Map<DatedStation, Map<OieIndicator, Float>> = locatedReadings
            .mapNotNull { (key, measurement) ->
                val indicator = OieIndicator.fromId(measurement.indicator) ?: return@mapNotNull null
                val value = measurement.concentration
                    ?.takeIf { it >= OVERLAP_THRESHOLD }
                    ?: return@mapNotNull null
                Triple(key, indicator, value)
            }
            .groupBy { it.first }
            .mapValues { (_, dailyReadings) ->
                dailyReadings.groupBy { it.second }
                    .mapValues { (_, indicatorReadings) -> indicatorReadings.maxOf { it.third } }
            }

        val oieByDate: Map<String, Map<Int, Float>> = oieByStationDate.entries
            .groupBy { it.key.date }
            .mapValues { (_, perCity) ->
                perCity.flatMap { it.value.entries }
                    .groupBy({ it.key }, { it.value })
                    .mapValues { (_, values) -> values.max() }
            }

        val positiveOieByDate: Map<String, Map<OieIndicator, Float>> = positiveOieByStationDate.entries
            .groupBy { it.key.date }
            .mapValues { (_, perCity) ->
                perCity.flatMap { it.value.entries }
                    .groupBy({ it.key }, { it.value })
                    .mapValues { (_, values) -> values.max() }
            }

        fun oieValuesFor(records: Collection<DatedStation>): List<OieValueSummary> =
            OieIndicator.entries.mapNotNull { indicator ->
                val scoredDays = dailyMaxima(records) { record ->
                    positiveOieByStationDate[record]?.get(indicator)
                }
                if (scoredDays.isEmpty()) return@mapNotNull null

                val totalCount = scoredDays.size
                val medicatedCount = scoredDays.keys.count { it in medicatedDates }
                val nonMedicatedCount = totalCount - medicatedCount

                val exposedDates = allDates.filter { date ->
                    positiveOieByDate[date]?.containsKey(indicator) == true
                }
                val exposedCount = exposedDates.size
                val medicatedExposedCount = exposedDates.count { it in medicatedDates }
                val nonMedicatedExposedCount = exposedCount - medicatedExposedCount

                OieValueSummary(
                    indicator = indicator,
                    averageValue = scoredDays.values.average().toFloat(),
                    totalCount = totalCount,
                    medicatedCount = medicatedCount,
                    nonMedicatedCount = nonMedicatedCount,
                    exposedCount = exposedCount,
                    medicatedExposedCount = medicatedExposedCount,
                    nonMedicatedExposedCount = nonMedicatedExposedCount
                )
            }.sortedWith(OieValueOrdering)

        val entryDatesById = entries.associate { it.id to it.date }
        val entryRecordsById = entries.associate {
            it.id to DatedStation(it.date, OieStation.fromIdOrDefault(it.stationId))
        }
        val symptomDates = allDiarySymptoms.mapNotNull { diarySymptom ->
            val record = entryRecordsById[diarySymptom.diaryEntryId] ?: return@mapNotNull null
            val symptom = symptomMap[diarySymptom.symptomId] ?: SymptomRecord(
                id = diarySymptom.symptomId,
                nameEt = UNKNOWN_RECORDED_SYMPTOM_ET,
                icon = "🤧"
            )
            symptom to record
        }.groupBy({ it.first }, { it.second })

        val markedDayOieValues = oieValuesFor(markedRecords)
        val allergySymptomOieValues = symptomDates.entries
            .sortedWith(compareBy<Map.Entry<SymptomRecord, List<DatedStation>>> { it.key.nameEt }.thenBy { it.key.id })
            .map { (symptom, records) ->
                val symptomDays = records.map { it.date }.toSet()
                val totalCount = symptomDays.size
                val medicatedCount = symptomDays.count { it in medicatedDates }
                val nonMedicatedCount = totalCount - medicatedCount

                SymptomOieSummary(
                    symptom = symptom,
                    oieValues = oieValuesFor(records),
                    totalCount = totalCount,
                    medicatedCount = medicatedCount,
                    nonMedicatedCount = nonMedicatedCount
                )
            }

        val allIndicatorIds = oieByStation.values.flatten().map { it.indicator }.toSet()

        val markedDayCorrelations = allIndicatorIds.map { id ->
            val dataPoints = dayValuesOf(oieByDate, id)

            val symptomDayValues = dailyMaxima(markedRecords) { oieByStationDate[it]?.get(id) }.values
            val nonSymptomDayValues = dataPoints.filter { it.date !in markedDayDates }.map { it.value }

            scoreIndicator(symptomDayValues, nonSymptomDayValues).toCorrelation(id, dataPoints)
        }.sortedWith(VIEW_ORDER)

        val allergyImpacts = allIndicatorIds.map { id ->
            val dataPoints = dayValuesOf(oieByDate, id)

            val symptomDayValues = dailyMaxima(allergyRecords) { oieByStationDate[it]?.get(id) }.values
            val nonSymptomDayValues = dataPoints.filter { it.date !in allergyDates }.map { it.value }

            val symptomFrequenciesOnOieDays = allergyRecords
                .filter { record -> (oieByStationDate[record]?.get(id) ?: 0f) >= OVERLAP_THRESHOLD }
                .groupBy { it.date }
                .values
                .flatMap { dayRecords ->
                    dayRecords.flatMap { symptomsByRecord[it].orEmpty() }.map { it.symptomId }.distinct()
                }
                .groupingBy { it }
                .eachCount()
                .mapNotNull { (symptomId, count) ->
                    symptomMap[symptomId]?.let { SymptomDayCount(it, count) }
                }
                .sortedWith(
                    compareByDescending<SymptomDayCount> { it.count }
                        .thenBy { it.symptom.nameEt }
                        .thenBy { it.symptom.id }
                )

            scoreIndicator(symptomDayValues, nonSymptomDayValues)
                .toCorrelation(id, dataPoints, symptomFrequenciesOnOieDays)
        }.sortedWith(VIEW_ORDER)

        val allImpacts = (allergyImpacts + markedDayCorrelations)
            .filter { it.strength != CorrelationStrength.NONE }

        val indicatorStats = allImpacts.groupBy { it.indicatorId }
            .mapValues { (_, correlations) ->
                val maxOverlap = correlations.maxOf { it.overlapCount }
                val maxStrength = correlations.maxOf { it.strength.ordinal }
                val best = correlations.minWith(BEST_SCORE_FIRST)
                val indicator = correlations.first().indicator
                TriggerStats(maxOverlap, maxStrength, best) to indicator
            }

        val bestStats = indicatorStats.values.map { it.first }
            .sortedWith(
                compareByDescending<TriggerStats> { it.overlapCount }
                    .thenByDescending { it.strengthOrdinal }
                    .thenComparing({ it.best }, BEST_SCORE_FIRST)
            ).firstOrNull()

        val allergyDayOieValues by lazy { oieValuesFor(allergyRecords) }
        val impactOrder = compareBy<IndicatorCorrelation> { it.overlapCount }
            .thenBy { it.strength.ordinal }
            .then(BEST_SCORE_FIRST.reversed())
        val dominantTriggers = if (bestStats == null) emptyList() else {
            indicatorStats.filter {
                it.value.first.overlapCount == bestStats.overlapCount &&
                it.value.first.strengthOrdinal == bestStats.strengthOrdinal
            }
                .mapNotNull { (indicatorId, stats) ->
                    val indicator = stats.second ?: return@mapNotNull null
                    val marked = markedDayCorrelations.firstOrNull {
                        it.indicatorId == indicatorId && it.strength != CorrelationStrength.NONE
                    }
                    val allergy = allergyImpacts.firstOrNull {
                        it.indicatorId == indicatorId && it.strength != CorrelationStrength.NONE
                    }
                    val fromMarked = allergy == null || (marked != null && impactOrder.compare(marked, allergy) >= 0)
                    val strongest = if (fromMarked) marked else allergy
                    val cardValues = if (fromMarked) markedDayOieValues else allergyDayOieValues
                    OieValueSummary(
                        indicator = indicator,
                        averageValue = cardValues.firstOrNull { it.indicator == indicator }?.averageValue
                            ?: strongest?.markedDayAvg
                            ?: 0f,
                        totalCount = bestStats.overlapCount
                    )
                }
                .sortedWith(OieValueOrdering)
                .map { it.indicator }
        }
        val dominantCount = bestStats?.overlapCount ?: 0
        val dominantStrength = if (bestStats != null) CorrelationStrength.values()[bestStats.strengthOrdinal] else CorrelationStrength.NONE

        val symptomEntriesMap = allDiarySymptoms.groupBy { it.symptomId }
        val symptomFrequency = symptomEntriesMap.entries
            .mapNotNull { (id, dsList) ->
                val symptom = symptomMap[id] ?: return@mapNotNull null
                val entryDates = dsList.mapNotNull { entryDatesById[it.diaryEntryId] }.distinct()
                val total = entryDates.size
                val medicated = entryDates.count { it in medicatedDates }
                SymptomFrequency(symptom, total, medicated, total - medicated)
            }
            .sortedWith(
                compareByDescending<SymptomFrequency> { it.totalCount }
                    .thenBy { it.symptom.nameEt }
                    .thenBy { it.symptom.id }
            )

        val allergenCountMap = mutableMapOf<Pair<String, AllergenCategory>, Int>()
        allergens.forEach { a ->
            val key = a.name to a.category
            allergenCountMap[key] = (allergenCountMap[key] ?: 0) + 1
        }
        val allergenFrequency = allergenCountMap.entries
            .map { (k, count) -> AllergenCount(k.first, k.second, count) }
            .sortedWith(
                compareByDescending<AllergenCount> { it.count }
                    .thenBy { it.name }
                    .thenBy { it.category }
            )

        val timePattern = entries.groupingBy { it.timeSlot }.eachCount()

        val markedDayCount = markedDayDates.size
        val markedDayMedicatedCount = markedDayDates.count { it in medicatedDates }
        val markedDayNonMedicatedCount = markedDayCount - markedDayMedicatedCount

        val totalMedicationDays: Int = medicatedDates.size

        val totalDays = if (startIso.isNotEmpty() && endIso.isNotEmpty()) {
            DateUtils.generateDateSequence(startIso, endIso).count()
        } else 0

        return CorrelationResult(
            markedDayCorrelations = markedDayCorrelations,
            allergyImpacts        = allergyImpacts,
            dominantTriggers      = dominantTriggers,
            dominantStrength      = dominantStrength,
            dominantCount         = dominantCount,
            symptomFrequency      = symptomFrequency,
            allergenFrequency     = allergenFrequency,
            timeOfDayPattern      = timePattern,
            totalEntries          = entries.size,
            totalSymptomDays      = (markedDayDates + allergyDates).size,
            totalDays             = totalDays,
            medicationPeriods     = medicationPeriods,
            totalMedicationDays   = totalMedicationDays,
            markedDayCount        = markedDayCount,
            markedDayMedicatedCount = markedDayMedicatedCount,
            markedDayNonMedicatedCount = markedDayNonMedicatedCount,
            isOieDataAvailable = oieByStation.values.any { it.isNotEmpty() },
            markedDayOieValues = markedDayOieValues,
            allergySymptomOieValues = allergySymptomOieValues
        )
    }

    private fun scoreIndicator(dayValues: Collection<Float>, nonDayValues: Collection<Float>): IndicatorScore {
        val overlapCount = dayValues.count { it >= OVERLAP_THRESHOLD }
        val overlapRatio = if (dayValues.isEmpty()) 0f else overlapCount.toFloat() / dayValues.size
        val dayAvg = if (dayValues.isEmpty()) 0f else dayValues.average().toFloat()
        val nonDayAvg = if (nonDayValues.isEmpty()) 0f else nonDayValues.average().toFloat()
        val strength = boostStrength(baseStrength(dayValues.isEmpty(), overlapRatio), overlapRatio, dayAvg)
        val sRatio = when {
            nonDayAvg >= NO_BASELINE_AVG -> dayAvg / nonDayAvg
            dayAvg > NO_BASELINE_DAY_AVG -> NO_BASELINE_RATIO_WITH_OIE
            else -> NO_BASELINE_RATIO_WITHOUT_OIE
        }
        return IndicatorScore(strength, overlapCount, overlapRatio, dayAvg, nonDayAvg, sRatio)
    }

    private fun IndicatorScore.toCorrelation(
        id: Int,
        dataPoints: List<DayValue>,
        symptomFrequencies: List<SymptomDayCount> = emptyList()
    ) = IndicatorCorrelation(
        indicatorId = id,
        indicator = OieIndicator.fromId(id),
        strength = strength,
        overlapCount = overlapCount,
        overlapRatio = overlapRatio,
        markedDayAvg = dayAvg,
        nonMarkedDayAvg = nonDayAvg,
        ratio = sRatio,
        dataPoints = dataPoints,
        symptomFrequencies = symptomFrequencies
    )

    private fun dayValuesOf(oieByDate: Map<String, Map<Int, Float>>, id: Int): List<DayValue> =
        oieByDate.entries
            .mapNotNull { (date, iMap) -> iMap[id]?.let { DayValue(date, it) } }
            .sortedBy { it.date }

    private fun baseStrength(noScoredDays: Boolean, overlapRatio: Float): CorrelationStrength = when {
        noScoredDays -> CorrelationStrength.NONE
        overlapRatio > HIGH_OVERLAP_SHARE -> CorrelationStrength.HIGH
        overlapRatio > MODERATE_OVERLAP_SHARE -> CorrelationStrength.MODERATE
        overlapRatio > LOW_OVERLAP_SHARE -> CorrelationStrength.LOW
        else -> CorrelationStrength.NONE
    }

    private fun boostStrength(baseStrength: CorrelationStrength, overlapRatio: Float, sAvg: Float): CorrelationStrength {
        val lifted = overlapRatio > BOOST_MIN_OVERLAP_SHARE && sAvg < BOOST_MAX_DAY_AVG
        if (lifted && baseStrength != CorrelationStrength.NONE) {
            return when (baseStrength) {
                CorrelationStrength.LOW -> CorrelationStrength.MODERATE
                CorrelationStrength.MODERATE -> CorrelationStrength.HIGH
                else -> baseStrength
            }
        }
        return baseStrength
    }

    private fun DiarySymptom.feeling(): Int = severity?.takeIf { it in 1..5 } ?: 0

    internal const val OVERLAP_THRESHOLD = 1.0f

    internal const val HIGH_OVERLAP_SHARE = 0.60f

    internal const val MODERATE_OVERLAP_SHARE = 0.30f

    internal const val LOW_OVERLAP_SHARE = 0.10f

    internal const val BOOST_MIN_OVERLAP_SHARE = 0.4f

    internal const val BOOST_MAX_DAY_AVG = 5.0f

    internal const val NO_BASELINE_AVG = 0.5f

    internal const val NO_BASELINE_DAY_AVG = 1f

    internal const val NO_BASELINE_RATIO_WITH_OIE = 4f

    internal const val NO_BASELINE_RATIO_WITHOUT_OIE = 1f

    private val BEST_SCORE_FIRST: Comparator<IndicatorCorrelation> =
        compareByDescending<IndicatorCorrelation> { it.overlapRatio }
            .thenByDescending { it.overlapCount }
            .thenByDescending { it.ratio }
            .thenBy { it.indicatorId }

    private val VIEW_ORDER: Comparator<IndicatorCorrelation> =
        compareByDescending<IndicatorCorrelation> { it.overlapCount }
            .thenByDescending { it.markedDayAvg }
            .then(BEST_SCORE_FIRST)

    private const val UNKNOWN_RECORDED_SYMPTOM_ET = "Märgitud sümptom"
}
