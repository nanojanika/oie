package ee.nano.domain.usecase

import ee.nano.domain.analysis.CorrelationAnalyzer
import ee.nano.domain.analysis.dayKeyedCourses
import ee.nano.domain.analysis.medicationDayCourses
import ee.nano.domain.analysis.symptomDayEntries
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.*
import ee.nano.domain.model.isAnalysisRangeTooLong
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.model.savedCopyUpTo
import ee.nano.domain.repository.IPollenRepository
import ee.nano.util.DateUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow

private const val ISO_DATE_LENGTH = 10

class GetEffectivenessTimelineUseCase(
    private val pollenRepository:   IPollenRepository,
    private val evidenceRepository: IEffectivenessEvidenceRepository
) {

    fun observeEvidenceChanges(target: PersonTarget): Flow<Unit> =
        evidenceRepository.observeEvidenceChanges(target)

    suspend operator fun invoke(
        startDate: String,
        endDate:   String,
        target:    PersonTarget,
        station:   PollenStation = PollenStation.DEFAULT
    ): Result<EffectivenessAnalysis> {
        return try {
            val start = startDate.take(ISO_DATE_LENGTH)
            val end = endDate.take(ISO_DATE_LENGTH)

            if (start > end) {
                return Result.Error("Invalid date range")
            }

            if (isAnalysisRangeTooLong(start, end)) {
                return Result.Error("Date range too large (max 1 year)")
            }

            val apiRange = "${DateUtils.isoToApiFormat(start)},${DateUtils.isoToApiFormat(end)}"

            val evidenceResult = evidenceRepository.getEvidenceInRange(start, end, target)
            
            if (evidenceResult is Result.Error) return Result.Error(evidenceResult.message, evidenceResult.cause)
            if (evidenceResult is Result.Loading) return Result.Loading
            
            val evidence = (evidenceResult as Result.Success).data
            
            if (!evidence.isComplete) return Result.Loading

            val recordStationsByDate = HashMap<String, MutableSet<PollenStation>>()
            evidence.diaryEntries.forEach {
                recordStationsByDate.getOrPut(DateUtils.dayKey(it.date)) { linkedSetOf() } += PollenStation.fromIdOrDefault(it.stationId)
            }
            evidence.symptomMarks.forEach {
                recordStationsByDate.getOrPut(DateUtils.dayKey(it.date)) { linkedSetOf() } += PollenStation.fromIdOrDefault(it.stationId)
            }
            val stationsToFetch = recordStationsByDate.values.flatten().toSet() + station
            val fetched = coroutineScope {
                stationsToFetch.map { st ->
                    async {
                        try {
                            Triple(st, pollenRepository.getPollenData(apiRange, st), null)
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
            val pollenByStationAndDate = fetched.mapNotNull { (st, data, _) -> data?.let { st to indexByDate(it) } }.toMap()

            val pollenByDate = HashMap<String, MutableMap<PollenIndicator, Float>>()
            DateUtils.generateDateSequence(start, end).forEach { date ->
                val dayStations = recordStationsByDate[date] ?: setOf(station)
                dayStations.forEach { st ->
                    pollenByStationAndDate[st]?.get(date)?.forEach { (indicator, value) ->
                        val values = pollenByDate.getOrPut(date) { mutableMapOf() }
                        val previous = values[indicator]
                        if (previous == null || value > previous) values[indicator] = value
                    }
                }
            }
            val diaryByDate = symptomDayEntries(evidence.diaryEntries, evidence.diarySymptoms) { DateUtils.dayKey(it.date) }
            val markedDates = evidence.symptomMarks.mapTo(HashSet()) { DateUtils.dayKey(it.date) }
            val allSymptoms = evidence.symptomRecords.associateBy { it.id }
            val allMedications = evidence.medicationRecords.associateBy { it.id }
            val courses = dayKeyedCourses(evidence.medicationEntries.filter { it.medicationId in allMedications })
            val medicationDays = medicationDayCourses(courses, start, end)
            val diarySymptomsByEntry = evidence.diarySymptoms.groupBy { it.diaryEntryId }

            val indicators = PollenIndicator.entries
            val medExposedDates = Array(indicators.size) { linkedSetOf<String>() }
            val medOverlapDates = Array(indicators.size) { linkedSetOf<String>() }
            val nonMedExposedDates = Array(indicators.size) { linkedSetOf<String>() }
            val nonMedOverlapDates = Array(indicators.size) { linkedSetOf<String>() }

            val timeline = DateUtils.generateDateSequence(start, end).map { date ->
                val validMeasurements = pollenByDate[date] ?: emptyMap()
                val isPollenUnknown = (recordStationsByDate[date] ?: setOf(station)).all { it in unavailableStations }
                val dominant = validMeasurements.entries.maxWithOrNull { first, second ->
                    if (first.value != second.value) {
                        first.value.compareTo(second.value)
                    } else {
                        val priority = indicatorToPriority(first.key).compareTo(indicatorToPriority(second.key))
                        if (priority != 0) priority else first.key.id.compareTo(second.key.id)
                    }
                }
                
                val severity = dominant?.let { PollenSeverity.fromMeasured(it.value, it.key) } ?: PollenSeverity.NONE
                val indicator = dominant?.key

                val dayDiaryEntries = diaryByDate[date] ?: emptyList()
                val hasMark = date in markedDates
                
                val daySymptoms = dayDiaryEntries.flatMap { entry ->
                    diarySymptomsByEntry[entry.id]?.mapNotNull { allSymptoms[it.symptomId] } ?: emptyList()
                }.distinctBy { it.id }.sortedBy { it.nameEt }
                
                val scheduledCourses = medicationDays[date].orEmpty()
                val dayMedications = scheduledCourses.mapNotNull { entry ->
                    allMedications[entry.medicationId]
                }.distinctBy { it.id }.sortedBy { it.name }

                val runningCourses = courses.filter { it.covers(date) }
                val isCourseActive = runningCourses.isNotEmpty()
                val runningMedications = runningCourses.mapNotNull { allMedications[it.course.medicationId] }
                    .filter { running -> dayMedications.none { it.id == running.id } }
                    .distinctBy { it.id }.sortedBy { it.name }

                val daily = DailyEffectiveness(
                    date = date,
                    dominantPollen = indicator,
                    pollenSeverity = severity,
                    hasSymptoms = date in diaryByDate,
                    hasMarkedDay = hasMark,
                    symptoms = daySymptoms,
                    isMedicationDay = scheduledCourses.isNotEmpty(),
                    isMedicationCourseActive = isCourseActive,
                    medications = dayMedications,
                    runningMedications = runningMedications,
                    pollenMeasurements = validMeasurements,
                    isPollenUnknown = isPollenUnknown
                )

                validMeasurements.forEach { (exposedIndicator, value) ->
                    if (value < CorrelationAnalyzer.OVERLAP_THRESHOLD) return@forEach
                    val index = exposedIndicator.ordinal
                    if (daily.isMedicationDay) {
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
                    val frequencies: List<SymptomDayCount>
                )
                
                fun getExtraStats(exposedDates: Set<String>, overlapDates: Set<String>): ExtraStats {
                    var markedDay = 0
                    var symptomsCount = 0
                    var pollenSum = 0f
                    val symptomMap = mutableMapOf<Long, SymptomDayCount>()
                    
                    exposedDates.forEach { date ->
                        val day = timelineByDate[date] ?: return@forEach
                        if (day.hasMarkedDay) markedDay++
                        if (day.symptoms.isNotEmpty()) symptomsCount++
                        day.symptoms.forEach { symptom ->
                            val current = symptomMap[symptom.id]
                            symptomMap[symptom.id] = SymptomDayCount(symptom, (current?.count ?: 0) + 1)
                        }
                    }
                    
                    overlapDates.forEach { date ->
                        val day = timelineByDate[date] ?: return@forEach
                        pollenSum += (day.pollenMeasurements[indicator] ?: 0f)
                    }
                    
                    val avg = if (overlapDates.isEmpty()) 0f else pollenSum / overlapDates.size
                    val frequencies = symptomMap.values.toList().sortedByDescending { it.count }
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
                    pollenAvg = medExtra.avg,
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
                    pollenAvg = nonMedExtra.avg,
                    symptomFrequencies = nonMedExtra.frequencies
                )
                
                PollenComparison(indicator, ComparisonEvidence.Comparable(medStats, nonMedStats))
            }.sortedWith(
                compareByDescending<PollenComparison> { it.evidence.hasExposure }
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
                selectedStation = station.takeIf { DateUtils.generateDateSequence(start, end).any { it !in recordStationsByDate } },
                savedCopyUpTo = fetched.flatMap { it.second.orEmpty() }.savedCopyUpTo()
            ))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Error("Failed to fetch effectiveness analysis: ${e.message}", e)
        }
    }

    private fun indexByDate(pollenData: List<PollenMeasurement>): Map<String, Map<PollenIndicator, Float>> {
        val byDate = HashMap<String, MutableMap<PollenIndicator, Float>>()
        pollenData.forEach { measurement ->
            if (measurement.isForecast) return@forEach
            val indicator = PollenIndicator.fromId(measurement.indicator) ?: return@forEach
            val value = measurement.concentration?.takeIf { it > 0f } ?: return@forEach
            val date = measurement.date
            val values = byDate.getOrPut(date) { mutableMapOf() }
            val previous = values[indicator]
            if (previous == null || value > previous) values[indicator] = value
        }
        return byDate
    }

    private fun indicatorToPriority(indicator: PollenIndicator?): Int = when (indicator) {
        PollenIndicator.BIRCH, PollenIndicator.ALDER, PollenIndicator.HAZEL, PollenIndicator.JUNIPER -> 3
        PollenIndicator.GRASS -> 2
        PollenIndicator.MUGWORT, PollenIndicator.GOOSEFOOT -> 1
        else -> 0
    }

}
