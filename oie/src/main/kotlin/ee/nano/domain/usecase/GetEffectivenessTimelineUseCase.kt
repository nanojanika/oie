package ee.nano.domain.usecase

import ee.nano.domain.analysis.CorrelationAnalyzer
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.*
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.util.DateUtils
import java.util.EnumMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow

class GetEffectivenessTimelineUseCase(
    private val oieRepository:   IOieRepository,
    private val evidenceRepository: IEffectivenessEvidenceRepository
) {

    fun observeEvidenceChanges(target: PersonTarget): Flow<Unit> =
        evidenceRepository.observeEvidenceChanges(target)

    suspend operator fun invoke(
        startDate: String,
        endDate:   String,
        target:    PersonTarget,
        station:   OieStation = OieStation.DEFAULT
    ): Result<EffectivenessAnalysis> {
        return try {
            val start = startDate.take(10)
            val end = endDate.take(10)

            if (start > end) {
                return Result.Error("Invalid date range")
            }

            if (DateUtils.daysBetween(start, end) > MAX_RANGE_DAYS) {
                return Result.Error("Date range too large (max 1 year)")
            }

            val apiRange = "${DateUtils.isoToApiFormat(start)},${DateUtils.isoToApiFormat(end)}"

            val evidenceResult = evidenceRepository.getEvidenceInRange(start, end, target)
            
            if (evidenceResult is Result.Error) return Result.Error(evidenceResult.message, evidenceResult.cause)
            if (evidenceResult is Result.Loading) return Result.Loading
            
            val evidence = (evidenceResult as Result.Success).data
            
            if (!evidence.isComplete) return Result.Loading

            val recordStationsByDate = HashMap<String, MutableSet<OieStation>>()
            evidence.diaryEntries.forEach {
                recordStationsByDate.getOrPut(it.date.take(10)) { linkedSetOf() } += OieStation.fromIdOrDefault(it.stationId)
            }
            evidence.symptomMarks.forEach {
                recordStationsByDate.getOrPut(it.date.take(10)) { linkedSetOf() } += OieStation.fromIdOrDefault(it.stationId)
            }
            val stationsToFetch = recordStationsByDate.values.flatten().toSet() + station
            val fetched = coroutineScope {
                stationsToFetch.map { st ->
                    async {
                        try {
                            Triple(st, oieRepository.getOieData(apiRange, st), null)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Triple(st, null, e)
                        }
                    }
                }.awaitAll()
            }
            val unavailableStations = fetched.filter { it.second == null }.map { it.first }.toSet()
            if (unavailableStations == stationsToFetch) {
                val cause = fetched.firstNotNullOfOrNull { it.third }
                return Result.Error("Failed to fetch effectiveness analysis: ${cause?.message}", cause)
            }
            val oieByStationAndDate = fetched.mapNotNull { (st, data, _) -> data?.let { st to indexByDate(it) } }.toMap()

            val oieByDate = HashMap<String, EnumMap<OieIndicator, Float>>()
            DateUtils.generateDateSequence(start, end).forEach { date ->
                val dayStations = recordStationsByDate[date] ?: setOf(station)
                dayStations.forEach { st ->
                    oieByStationAndDate[st]?.get(date)?.forEach { (indicator, value) ->
                        val values = oieByDate.getOrPut(date) { EnumMap(OieIndicator::class.java) }
                        val previous = values[indicator]
                        if (previous == null || value > previous) values[indicator] = value
                    }
                }
            }
            val diaryByDate = evidence.diaryEntries.groupBy { it.date }
            val marksByDate = evidence.symptomMarks.associateBy { it.date }
            val logsByDate = evidence.medicationLogs.groupBy { it.date }
            
            val allSymptoms = evidence.symptomRecords.associateBy { it.id }
            val allMedications = evidence.medicationRecords.associateBy { it.id }
            val diarySymptomsByEntry = evidence.diarySymptoms.groupBy { it.diaryEntryId }

            val indicators = OieIndicator.entries
            val medExposedDates = Array(indicators.size) { linkedSetOf<String>() }
            val medOverlapDates = Array(indicators.size) { linkedSetOf<String>() }
            val nonMedExposedDates = Array(indicators.size) { linkedSetOf<String>() }
            val nonMedOverlapDates = Array(indicators.size) { linkedSetOf<String>() }

            val timeline = DateUtils.generateDateSequence(start, end).map { date ->
                val validMeasurements = oieByDate[date] ?: emptyMap()
                val isOieUnknown = (recordStationsByDate[date] ?: setOf(station)).all { it in unavailableStations }
                val dominant = validMeasurements.entries.maxWithOrNull { first, second ->
                    if (first.value != second.value) {
                        first.value.compareTo(second.value)
                    } else {
                        val priority = indicatorToPriority(first.key).compareTo(indicatorToPriority(second.key))
                        if (priority != 0) priority else first.key.id.compareTo(second.key.id)
                    }
                }
                
                val severity = dominant?.let { OieSeverity.fromMeasured(it.value.toString(), it.key) } ?: OieSeverity.NONE
                val indicator = dominant?.key

                val dayDiaryEntries = diaryByDate[date] ?: emptyList()
                val hasDiarySymptoms = dayDiaryEntries.any { it.overallSeverity > 0 }
                val hasMark = marksByDate.containsKey(date)
                val hasAssociations = dayDiaryEntries.any { entry -> 
                    diarySymptomsByEntry[entry.id]?.isNotEmpty() == true 
                }
                
                val daySymptoms = dayDiaryEntries.flatMap { entry ->
                    diarySymptomsByEntry[entry.id]?.mapNotNull { allSymptoms[it.symptomId] } ?: emptyList()
                }.distinctBy { it.id }.sortedBy { it.nameEt }
                
                val dayLogs = logsByDate[date] ?: emptyList()
                val activeEntries = evidence.medicationEntries.filter { entry ->
                    date >= entry.startDate && (entry.endDate == null || date <= entry.endDate)
                }
                
                val dayMedications = activeEntries.mapNotNull { entry ->
                    allMedications[entry.medicationId]
                }.distinctBy { it.id }.sortedBy { it.name }
                
                val isCourseActive = activeEntries.isNotEmpty()

                val daily = DailyEffectiveness(
                    date = date,
                    dominantOie = indicator,
                    oieSeverity = severity,
                    hasSymptoms = hasDiarySymptoms || hasAssociations,
                    hasMarkedDay = hasMark,
                    symptoms = daySymptoms,
                    takenMedication = dayLogs.isNotEmpty(),
                    isMedicationCourseActive = isCourseActive,
                    medications = dayMedications,
                    oieMeasurements = validMeasurements,
                    isOieUnknown = isOieUnknown
                )

                validMeasurements.forEach { (exposedIndicator, value) ->
                    if (value < CorrelationAnalyzer.OVERLAP_THRESHOLD) return@forEach
                    val index = exposedIndicator.ordinal
                    if (daily.takenMedication) {
                        medExposedDates[index] += date
                        if (daily.hasSymptoms) medOverlapDates[index] += date
                    } else {
                        nonMedExposedDates[index] += date
                        if (daily.hasSymptoms) nonMedOverlapDates[index] += date
                    }
                }
                daily
            }.toList()

            val timelineByDate = timeline.associateBy { it.date }

            val sortedComparisons = indicators.map { indicator ->
                val index = indicator.ordinal
                val indicatorMedExposedDates = medExposedDates[index]
                val indicatorMedOverlapDates = medOverlapDates[index]
                val indicatorNonMedExposedDates = nonMedExposedDates[index]
                val indicatorNonMedOverlapDates = nonMedOverlapDates[index]
                val medExposed = indicatorMedExposedDates.size
                val medSymptom = indicatorMedOverlapDates.size
                val nonMedExposed = indicatorNonMedExposedDates.size
                val nonMedSymptom = indicatorNonMedOverlapDates.size
                
                val medRate = if (medExposed > 0) medSymptom.toFloat() / medExposed else 0f
                val nonMedRate = if (nonMedExposed > 0) nonMedSymptom.toFloat() / nonMedExposed else 0f
                
                data class ExtraStats(
                    val markedDay: Int,
                    val symptomsCount: Int,
                    val avg: Float,
                    val frequencies: List<Pair<SymptomRecord, Int>>
                )
                
                fun getExtraStats(exposedDates: Set<String>, overlapDates: Set<String>): ExtraStats {
                    var markedDay = 0
                    var symptomsCount = 0
                    var oieSum = 0f
                    val symptomMap = mutableMapOf<Long, Pair<SymptomRecord, Int>>()
                    
                    exposedDates.forEach { date ->
                        val day = timelineByDate[date] ?: return@forEach
                        if (day.hasMarkedDay) markedDay++
                        if (day.symptoms.isNotEmpty()) symptomsCount++
                        day.symptoms.forEach { symptom ->
                            val current = symptomMap[symptom.id]
                            symptomMap[symptom.id] = symptom to (current?.second ?: 0) + 1
                        }
                    }
                    
                    overlapDates.forEach { date ->
                        val day = timelineByDate[date] ?: return@forEach
                        oieSum += (day.oieMeasurements[indicator] ?: 0f)
                    }
                    
                    val avg = if (overlapDates.isEmpty()) 0f else oieSum / overlapDates.size
                    val frequencies = symptomMap.values.toList().sortedByDescending { it.second }
                    return ExtraStats(markedDay, symptomsCount, avg, frequencies)
                }
                
                val medExtra = getExtraStats(indicatorMedExposedDates, indicatorMedOverlapDates)
                val nonMedExtra = getExtraStats(indicatorNonMedExposedDates, indicatorNonMedOverlapDates)

                val medStats = MedicationCohortStats(
                    MedicationCohort.MEDICATION,
                    medSymptom,
                    medExposed,
                    medRate,
                    indicatorMedExposedDates,
                    indicatorMedOverlapDates,
                    markedDayCount = medExtra.markedDay,
                    symptomCount = medExtra.symptomsCount,
                    oieAvg = medExtra.avg,
                    symptomFrequencies = medExtra.frequencies
                )
                val nonMedStats = MedicationCohortStats(
                    MedicationCohort.NON_MEDICATION,
                    nonMedSymptom,
                    nonMedExposed,
                    nonMedRate,
                    indicatorNonMedExposedDates,
                    indicatorNonMedOverlapDates,
                    markedDayCount = nonMedExtra.markedDay,
                    symptomCount = nonMedExtra.symptomsCount,
                    oieAvg = nonMedExtra.avg,
                    symptomFrequencies = nonMedExtra.frequencies
                )
                
                val evidenceComp = if (medExposed >= MIN_EXPOSURE_DAYS || nonMedExposed >= MIN_EXPOSURE_DAYS) {
                    val diff = medRate - nonMedRate
                    ComparisonEvidence.Comparable(medStats, nonMedStats, diff)
                } else {
                    ComparisonEvidence.Insufficient(medStats, nonMedStats)
                }
                
                OieComparison(indicator, evidenceComp)
            }.sortedWith(
                compareByDescending<OieComparison> { it.evidence is ComparisonEvidence.Comparable }
                    .thenByDescending {
                        val evidence = it.evidence
                        val medExposed = evidence.medicationStats.denominator
                        val nonMedExposed = evidence.nonMedicationStats.denominator
                        medExposed > 0 || nonMedExposed > 0
                    }
                    .thenByDescending {
                        val stats = it.evidence.nonMedicationStats
                        stats.markedDayCount + stats.symptomCount
                    }
                    .thenByDescending { it.evidence.nonMedicationStats.rate }
                    .thenBy { it.indicator.ordinal }
            )

            Result.Success(EffectivenessAnalysis(
                timeline,
                sortedComparisons,
                unavailableStations,
                selectedStation = station.takeIf { DateUtils.generateDateSequence(start, end).any { it !in recordStationsByDate } }
            ))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Error("Failed to fetch effectiveness analysis: ${e.message}", e)
        }
    }

    private fun indexByDate(oieData: List<OieMeasurement>): Map<String, EnumMap<OieIndicator, Float>> {
        val byDate = HashMap<String, EnumMap<OieIndicator, Float>>()
        oieData.forEach { measurement ->
            if (measurement.isForecast) return@forEach
            val indicator = OieIndicator.fromId(measurement.indicator) ?: return@forEach
            val rawValue = measurement.value
            val value = (if (',' in rawValue) rawValue.replace(',', '.') else rawValue).toFloatOrNull()
                ?.takeIf { it.isFinite() && it > 0f }
                ?: return@forEach
            val rawDate = measurement.measured.take(10)
            val date = if ('.' in rawDate) DateUtils.apiToIso(rawDate) else rawDate
            val values = byDate.getOrPut(date) { EnumMap(OieIndicator::class.java) }
            val previous = values[indicator]
            if (previous == null || value > previous) values[indicator] = value
        }
        return byDate
    }

    private fun indicatorToPriority(indicator: OieIndicator?): Int = when (indicator) {
        OieIndicator.BIRCH, OieIndicator.ALDER, OieIndicator.HAZEL, OieIndicator.JUNIPER -> 3
        OieIndicator.GRASS -> 2
        OieIndicator.MUGWORT, OieIndicator.GOOSEFOOT -> 1
        else -> 0
    }

    companion object {
        private const val MIN_EXPOSURE_DAYS = 1

        private const val MAX_RANGE_DAYS = 366
    }
}
