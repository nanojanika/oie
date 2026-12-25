package ee.nano.domain.analysis

import ee.nano.util.DateUtils
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.DoseGroup
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.SymptomDayCount
import ee.nano.domain.model.SymptomRecord

data class DatedStation(val date: String, val station: PollenStation)

private class TriggerStats(val overlapCount: Int, val strengthOrdinal: Int, val best: IndicatorCorrelation)

private class DoseSplit(val medicated: Int, val nonMedicated: Int, val otherMedicine: Int)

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
        pollenByStation:     Map<PollenStation, List<PollenMeasurement>>,
        medicationPeriods:   List<MedicationPeriodDisplay> = emptyList(),
        startIso:            String = "",
        endIso:              String = "",
        filter:              OverlapFilter = OverlapFilter()
    ): CorrelationResult {
        val symptomMap = symptoms.associateBy { it.id }
        val shownDiarySymptoms = allDiarySymptoms.filter { filter.showsSymptom(it.symptomId) }

        val markedRecords = if (filter.showsDayMarks) symptomMarks.distinct() else emptyList()
        val markedDayDates = markedRecords.map { it.date }.toSet()

        val doseGroups = medicationDayCourses(medicationPeriods, startIso, endIso)
            .mapValues { (_, due) -> filter.dosesOf(due.map { it.courseId }).group }
        fun splitByDoses(dates: Collection<String>): DoseSplit {
            val medicated = dates.count { doseGroups[it] == DoseGroup.CHOSEN }
            val other = dates.count { doseGroups[it] == DoseGroup.OTHER_ONLY }
            return DoseSplit(medicated, dates.size - medicated - other, other)
        }

        val allDates = if (startIso.isEmpty() || endIso.isEmpty()) {
            emptySet<String>()
        } else {
            DateUtils.generateDateSequence(startIso, endIso).toSet()
        }

        val diarySymptomsByEntry = shownDiarySymptoms.groupBy { it.diaryEntryId }
        val allergyEntriesByRecord: Map<DatedStation, List<DiaryEntry>> = symptomDayEntries(entries, shownDiarySymptoms) { entry ->
            DatedStation(DateUtils.dayKey(entry.date), PollenStation.fromIdOrDefault(entry.stationId))
        }

        val allergyRecords = allergyEntriesByRecord.keys
        val allergyDates = allergyRecords.map { it.date }.toSet()

        val symptomsByRecord: Map<DatedStation, List<DiarySymptom>> = allergyEntriesByRecord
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
            .entries.sortedBy { it.key }.associate { it.key to it.value }

        val locatedReadings: List<Pair<DatedStation, PollenMeasurement>> =
            pollenByStation.flatMap { (station, readings) ->
                readings.filterNot { it.isForecast }.map { DatedStation(it.date, station) to it }
            }
        val shownReadings = locatedReadings.filter { (_, reading) -> filter.showsIndicator(reading.indicator) }

        val pollenByStationDate: Map<DatedStation, Map<Int, Float>> = shownReadings
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, readings) ->
                readings.groupBy { it.indicator }
                    .mapValues { (_, r) -> r.maxOfOrNull { it.concentration ?: 0f } ?: 0f }
            }

        val positivePollenByStationDate: Map<DatedStation, Map<PollenIndicator, Float>> = shownReadings
            .mapNotNull { (key, measurement) ->
                val indicator = PollenIndicator.fromId(measurement.indicator) ?: return@mapNotNull null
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

        val pollenByDate: Map<String, Map<Int, Float>> = pollenByStationDate.entries
            .groupBy { it.key.date }
            .mapValues { (_, perCity) ->
                perCity.flatMap { it.value.entries }
                    .groupBy({ it.key }, { it.value })
                    .mapValues { (_, values) -> values.max() }
            }

        val positivePollenByDate: Map<String, Map<PollenIndicator, Float>> = positivePollenByStationDate.entries
            .groupBy { it.key.date }
            .mapValues { (_, perCity) ->
                perCity.flatMap { it.value.entries }
                    .groupBy({ it.key }, { it.value })
                    .mapValues { (_, values) -> values.max() }
            }

        fun pollenValuesFor(records: Collection<DatedStation>): List<PollenValueSummary> =
            PollenIndicator.entries.mapNotNull { indicator ->
                val scoredDays = dailyMaxima(records) { record ->
                    positivePollenByStationDate[record]?.get(indicator)
                }
                if (scoredDays.isEmpty()) return@mapNotNull null

                val totalCount = scoredDays.size
                val scored = splitByDoses(scoredDays.keys)

                val exposedDates = allDates.filter { date ->
                    positivePollenByDate[date]?.containsKey(indicator) == true
                }
                val exposed = splitByDoses(exposedDates)

                PollenValueSummary(
                    indicator = indicator,
                    averageValue = scoredDays.values.average().toFloat(),
                    totalCount = totalCount,
                    medicatedCount = scored.medicated,
                    nonMedicatedCount = scored.nonMedicated,
                    exposedCount = exposedDates.size,
                    medicatedExposedCount = exposed.medicated,
                    nonMedicatedExposedCount = exposed.nonMedicated,
                    otherMedicineCount = scored.otherMedicine
                )
            }.sortedWith(PollenValueOrdering)

        val entryDatesById = entries.associate { it.id to DateUtils.dayKey(it.date) }
        val entryRecordsById = entries.associate {
            it.id to DatedStation(DateUtils.dayKey(it.date), PollenStation.fromIdOrDefault(it.stationId))
        }
        val symptomDates = shownDiarySymptoms.mapNotNull { diarySymptom ->
            val record = entryRecordsById[diarySymptom.diaryEntryId] ?: return@mapNotNull null
            val symptom = symptomMap[diarySymptom.symptomId] ?: SymptomRecord(
                id = diarySymptom.symptomId,
                nameEt = UNKNOWN_RECORDED_SYMPTOM_ET,
                icon = "🤧"
            )
            symptom to record
        }.groupBy({ it.first }, { it.second })

        val markedDayPollenValues = pollenValuesFor(markedRecords)
        val allergySymptomPollenValues = symptomDates.entries
            .sortedWith(compareBy<Map.Entry<SymptomRecord, List<DatedStation>>> { it.key.nameEt }.thenBy { it.key.id })
            .map { (symptom, records) ->
                val symptomDays = records.map { it.date }.toSet()
                val split = splitByDoses(symptomDays)

                SymptomPollenSummary(
                    symptom = symptom,
                    pollenValues = pollenValuesFor(records),
                    totalCount = symptomDays.size,
                    medicatedCount = split.medicated,
                    nonMedicatedCount = split.nonMedicated,
                    otherMedicineCount = split.otherMedicine
                )
            }

        val allIndicatorIds = shownReadings.map { it.second.indicator }.toSet()

        val markedDayCorrelations = allIndicatorIds.map { id ->
            val dataPoints = dayValuesOf(pollenByDate, id)

            val symptomDayValues = dailyMaxima(markedRecords) { pollenByStationDate[it]?.get(id) }.values
            val nonSymptomDayValues = dataPoints.filter { it.date !in markedDayDates }.map { it.value }

            scoreIndicator(symptomDayValues, nonSymptomDayValues).toCorrelation(id, dataPoints)
        }.sortedWith(VIEW_ORDER)

        val allergyImpacts = allIndicatorIds.map { id ->
            val dataPoints = dayValuesOf(pollenByDate, id)

            val symptomDayValues = dailyMaxima(allergyRecords) { pollenByStationDate[it]?.get(id) }.values
            val nonSymptomDayValues = dataPoints.filter { it.date !in allergyDates }.map { it.value }

            val symptomFrequenciesOnPollenDays = allergyRecords
                .filter { record -> (pollenByStationDate[record]?.get(id) ?: 0f) >= OVERLAP_THRESHOLD }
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
                .toCorrelation(id, dataPoints, symptomFrequenciesOnPollenDays)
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
                    .thenBy(BEST_SCORE_FIRST) { it.best }
            ).firstOrNull()

        val allergyDayPollenValues by lazy { pollenValuesFor(allergyRecords) }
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
                    val cardValues = if (fromMarked) markedDayPollenValues else allergyDayPollenValues
                    PollenValueSummary(
                        indicator = indicator,
                        averageValue = cardValues.firstOrNull { it.indicator == indicator }?.averageValue
                            ?: strongest?.markedDayAvg
                            ?: 0f,
                        totalCount = bestStats.overlapCount
                    )
                }
                .sortedWith(PollenValueOrdering)
                .map { it.indicator }
        }
        val dominantCount = bestStats?.overlapCount ?: 0
        val dominantStrength = if (bestStats != null) CorrelationStrength.values()[bestStats.strengthOrdinal] else CorrelationStrength.NONE

        val symptomEntriesMap = shownDiarySymptoms.groupBy { it.symptomId }
        val symptomFrequency = symptomEntriesMap.entries
            .mapNotNull { (id, dsList) ->
                val symptom = symptomMap[id] ?: return@mapNotNull null
                val entryDates = dsList.mapNotNull { entryDatesById[it.diaryEntryId] }.distinct()
                val split = splitByDoses(entryDates)
                SymptomFrequency(symptom, entryDates.size, split.medicated, split.nonMedicated, split.otherMedicine)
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
        val markedDays = splitByDoses(markedDayDates)

        val totalMedicationDays: Int = doseGroups.values.count { it == DoseGroup.CHOSEN }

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
            markedDayMedicatedCount = markedDays.medicated,
            markedDayNonMedicatedCount = markedDays.nonMedicated,
            markedDayOtherMedicineCount = markedDays.otherMedicine,
            isPollenDataAvailable = locatedReadings.isNotEmpty(),
            markedDayPollenValues = markedDayPollenValues,
            allergySymptomPollenValues = allergySymptomPollenValues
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
            dayAvg > NO_BASELINE_DAY_AVG -> NO_BASELINE_RATIO_WITH_POLLEN
            else -> NO_BASELINE_RATIO_WITHOUT_POLLEN
        }
        return IndicatorScore(strength, overlapCount, overlapRatio, dayAvg, nonDayAvg, sRatio)
    }

    private fun IndicatorScore.toCorrelation(
        id: Int,
        dataPoints: List<DayValue>,
        symptomFrequencies: List<SymptomDayCount> = emptyList()
    ) = IndicatorCorrelation(
        indicatorId = id,
        indicator = PollenIndicator.fromId(id),
        strength = strength,
        overlapCount = overlapCount,
        overlapRatio = overlapRatio,
        markedDayAvg = dayAvg,
        nonMarkedDayAvg = nonDayAvg,
        ratio = sRatio,
        dataPoints = dataPoints,
        symptomFrequencies = symptomFrequencies
    )

    private fun dayValuesOf(pollenByDate: Map<String, Map<Int, Float>>, id: Int): List<DayValue> =
        pollenByDate.entries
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

    internal const val NO_BASELINE_RATIO_WITH_POLLEN = 4f

    internal const val NO_BASELINE_RATIO_WITHOUT_POLLEN = 1f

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
