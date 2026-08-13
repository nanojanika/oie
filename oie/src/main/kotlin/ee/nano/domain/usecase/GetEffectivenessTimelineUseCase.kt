package ee.nano.domain.usecase

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.*
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.util.DateUtils

class GetEffectivenessTimelineUseCase(
    private val oieRepository:   IOieRepository,
    private val evidenceRepository: IEffectivenessEvidenceRepository
) {

    suspend operator fun invoke(
        startDate: String,
        endDate:   String,
        target:    PersonTarget,
        station:   OieStation = OieStation.DEFAULT
    ): Result<EffectivenessAnalysis> {
        return try {
            val start = startDate.take(10)
            val end = endDate.take(10)

            if (DateUtils.daysBetween(start, end) > 90) {
                return Result.Error("Date range too large (max 90 days)")
            }

            val apiRange = "${DateUtils.isoToApiFormat(start)},${DateUtils.isoToApiFormat(end)}"

            val oieData = oieRepository.getOieData(apiRange, station)
            val evidenceResult = evidenceRepository.getEvidenceInRange(start, end, target)
            
            if (evidenceResult is Result.Error) return Result.Error(evidenceResult.message, evidenceResult.cause)
            if (evidenceResult is Result.Loading) return Result.Loading
            
            val evidence = (evidenceResult as Result.Success).data
            
            if (!evidence.isComplete) return Result.Loading

            val oieByDate = oieData.groupBy { 
                val raw = it.measured.take(10)
                if (raw.contains(".")) DateUtils.apiToIso(raw) else raw
            }
            val diaryByDate = evidence.diaryEntries.groupBy { it.date }
            val marksByDate = evidence.symptomMarks.associateBy { it.date }
            val logsByDate = evidence.medicationLogs.groupBy { it.date }
            
            val allSymptoms = evidence.symptomRecords.associateBy { it.id }
            val allMedications = evidence.medicationRecords.associateBy { it.id }
            val diarySymptomsByEntry = evidence.diarySymptoms.groupBy { it.diaryEntryId }
            val medicationEntriesById = evidence.medicationEntries.associateBy { it.id }

            val timeline = DateUtils.generateDateSequence(start, end).map { date ->
                val dayMeasurements = oieByDate[date] ?: emptyList()
                val dominant = dayMeasurements.maxWithOrNull(oieComparator)
                val validMeasurements = dayMeasurements
                    .asSequence()
                    .filterNot { it.isForecast }
                    .mapNotNull { measurement ->
                        val indicator = OieIndicator.fromId(measurement.indicator) ?: return@mapNotNull null
                        val value = measurement.value.replace(',', '.').toFloatOrNull()
                            ?.takeIf { it.isFinite() && it > 0f }
                            ?: return@mapNotNull null
                        indicator to value
                    }
                    .groupBy({ it.first }, { it.second })
                    .mapValues { (_, values) -> values.max() }
                
                val severity = dominant?.let { OieSeverity.fromValue(it.value.replace(',', '.')) } ?: OieSeverity.NONE
                val indicator = dominant?.let { OieIndicator.fromId(it.indicator) }

                val dayDiaryEntries = diaryByDate[date] ?: emptyList()
                val hasDiarySymptoms = dayDiaryEntries.any { it.overallSeverity > 0 }
                val hasMark = marksByDate.containsKey(date)
                val hasAssociations = dayDiaryEntries.any { entry -> 
                    diarySymptomsByEntry[entry.id]?.isNotEmpty() == true 
                }
                
                val daySymptoms = dayDiaryEntries.flatMap { entry ->
                    diarySymptomsByEntry[entry.id]?.mapNotNull { allSymptoms[it.symptomId]?.nameEt } ?: emptyList()
                }.distinct().sorted()
                
                val dayLogs = logsByDate[date] ?: emptyList()
                val dayMedications = dayLogs.mapNotNull { log ->
                    val entry = medicationEntriesById[log.medicationEntryId]
                    allMedications[entry?.medicationId]?.name
                }.distinct().sorted()
                
                DailyEffectiveness(
                    date = date,
                    dominantOie = indicator,
                    oieSeverity = severity,
                    hasSymptoms = hasDiarySymptoms || hasMark || hasAssociations,
                    symptoms = daySymptoms,
                    takenMedication = dayLogs.isNotEmpty(),
                    medications = dayMedications,
                    oieMeasurements = validMeasurements
                )
            }.toList()

            val oieComparisons = OieIndicator.entries.mapNotNull { indicator ->
                val medExposedDates = mutableSetOf<String>()
                val medOverlapDates = mutableSetOf<String>()
                val nonMedExposedDates = mutableSetOf<String>()
                val nonMedOverlapDates = mutableSetOf<String>()
                
                timeline.forEach { daily ->
                    if (indicator in daily.oieMeasurements) {
                        if (daily.takenMedication) {
                            medExposedDates += daily.date
                            if (daily.hasSymptoms) medOverlapDates += daily.date
                        } else {
                            nonMedExposedDates += daily.date
                            if (daily.hasSymptoms) nonMedOverlapDates += daily.date
                        }
                    }
                }

                val medExposed = medExposedDates.size
                val medSymptom = medOverlapDates.size
                val nonMedExposed = nonMedExposedDates.size
                val nonMedSymptom = nonMedOverlapDates.size
                
                val medRate = if (medExposed > 0) medSymptom.toFloat() / medExposed else 0f
                val nonMedRate = if (nonMedExposed > 0) nonMedSymptom.toFloat() / nonMedExposed else 0f
                
                val medStats = MedicationCohortStats(
                    MedicationCohort.MEDICATION,
                    medSymptom,
                    medExposed,
                    medRate,
                    medExposedDates,
                    medOverlapDates
                )
                val nonMedStats = MedicationCohortStats(
                    MedicationCohort.NON_MEDICATION,
                    nonMedSymptom,
                    nonMedExposed,
                    nonMedRate,
                    nonMedExposedDates,
                    nonMedOverlapDates
                )
                
                val evidenceComp = if (medExposed >= MIN_EXPOSURE_DAYS && nonMedExposed >= MIN_EXPOSURE_DAYS) {
                    val diff = medRate - nonMedRate
                    ComparisonEvidence.Comparable(medStats, nonMedStats, diff)
                } else {
                    ComparisonEvidence.Insufficient(medStats, nonMedStats)
                }
                
                OieComparison(indicator, evidenceComp)
            }

            Result.Success(EffectivenessAnalysis(timeline, oieComparisons))
        } catch (e: Exception) {
            Result.Error("Failed to fetch effectiveness analysis: ${e.message}", e)
        }
    }

    private val oieComparator = Comparator<ee.nano.domain.model.OieMeasurement> { p1, p2 ->
        val v1 = p1.value.replace(',', '.').toFloatOrNull() ?: 0f
        val v2 = p2.value.replace(',', '.').toFloatOrNull() ?: 0f
        if (v1 != v2) return@Comparator v1.compareTo(v2)
        val i1 = OieIndicator.fromId(p1.indicator)
        val i2 = OieIndicator.fromId(p2.indicator)
        val pr1 = indicatorToPriority(i1)
        val pr2 = indicatorToPriority(i2)
        if (pr1 != pr2) return@Comparator pr1.compareTo(pr2)
        p1.indicator.compareTo(p2.indicator)
    }

    private fun indicatorToPriority(indicator: OieIndicator?): Int = when (indicator) {
        OieIndicator.BIRCH, OieIndicator.ALDER, OieIndicator.HAZEL, OieIndicator.JUNIPER -> 3
        OieIndicator.GRASS -> 2
        OieIndicator.MUGWORT, OieIndicator.GOOSEFOOT -> 1
        else -> 0
    }

    companion object {
        private const val MIN_EXPOSURE_DAYS = 3
    }
}
