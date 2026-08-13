package ee.nano.domain.usecase

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.*
import ee.nano.domain.repository.IDiaryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.util.DateUtils
import kotlin.math.roundToInt

class GetEffectivenessTimelineUseCase(
    private val oieRepository:     IOieRepository,
    private val diaryRepository:      IDiaryRepository,
    private val medicationRepository: IMedicationRepository
) {

    suspend operator fun invoke(
        startDate: String,
        endDate:   String,
        targetUid: String? = null,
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
            val diaryEntries = diaryRepository.getEntriesInRange(start, end, targetUid)
            val symptomMarks = diaryRepository.getSymptomMarksInRange(start, end, targetUid)
            val medicationLogs = medicationRepository.getMedicationTakenLogsInRange(start, end, targetUid)
            
            val allSymptoms = diaryRepository.getAllSymptomsOnce().associateBy { it.id }
            val diarySymptoms = diaryRepository.getDiarySymptomsInRange(start, end, targetUid)
            val allMedications = medicationRepository.getAllMedicationsUnfilteredOnce().associateBy { it.id }
            val medicationEntries = medicationRepository.getMedicationEntriesInRange(start, end, targetUid).associateBy { it.id }

            val oieByDate = oieData.groupBy { 
                val raw = it.measured.take(10)
                if (raw.contains(".")) DateUtils.apiToIso(raw) else raw
            }
            val diaryByDate = diaryEntries.groupBy { it.date }
            val marksByDate = symptomMarks.associateBy { it.date }
            val logsByDate = medicationLogs.groupBy { it.date }
            
            val symptomsByEntryId = diarySymptoms.groupBy { it.diaryEntryId }

            val timeline = DateUtils.generateDateSequence(start, end).map { date ->
                val dayMeasurements = oieByDate[date] ?: emptyList()
                val dominant = dayMeasurements.maxWithOrNull(oieComparator)
                
                val severity = dominant?.let { OieSeverity.fromValue(it.value.replace(',', '.')) } ?: OieSeverity.NONE
                val indicator = dominant?.let { OieIndicator.fromId(it.indicator) }

                val dayDiaryEntries = diaryByDate[date] ?: emptyList()
                val hasDiarySymptoms = dayDiaryEntries.any { it.overallSeverity > 0 }
                val hasMark = marksByDate.containsKey(date)
                val hasAssociations = dayDiaryEntries.any { entry -> 
                    symptomsByEntryId[entry.id]?.isNotEmpty() == true 
                }
                
                val daySymptoms = dayDiaryEntries.flatMap { entry ->
                    symptomsByEntryId[entry.id]?.mapNotNull { allSymptoms[it.symptomId]?.nameEt } ?: emptyList()
                }.distinct()
                
                val dayLogs = logsByDate[date] ?: emptyList()
                val dayMedications = dayLogs.mapNotNull { log ->
                    val entry = medicationEntries[log.medicationEntryId]
                    allMedications[entry?.medicationId]?.name
                }.distinct()
                
                DailyEffectiveness(
                    date = date,
                    dominantOie = indicator,
                    oieSeverity = severity,
                    hasSymptoms = hasDiarySymptoms || hasMark || hasAssociations,
                    symptoms = daySymptoms,
                    takenMedication = dayLogs.isNotEmpty(),
                    medications = dayMedications
                )
            }.toList()

            val oieComparisons = OieIndicator.entries.mapNotNull { indicator ->
                var medExposed = 0
                var medSymptom = 0
                var nonMedExposed = 0
                var nonMedSymptom = 0
                
                timeline.forEach { daily ->
                    val measurements = oieByDate[daily.date] ?: emptyList()
                    val measurement = measurements.find { 
                        OieIndicator.fromId(it.indicator) == indicator && !it.isForecast
                    }
                    
                    val value = measurement?.value?.replace(',', '.')?.toFloatOrNull() ?: 0f
                    
                    if (value > 0f) {
                        if (daily.takenMedication) {
                            medExposed++
                            if (daily.hasSymptoms) medSymptom++
                        } else {
                            nonMedExposed++
                            if (daily.hasSymptoms) nonMedSymptom++
                        }
                    }
                }
                
                val medRate = if (medExposed > 0) medSymptom.toFloat() / medExposed else 0f
                val nonMedRate = if (nonMedExposed > 0) nonMedSymptom.toFloat() / nonMedExposed else 0f
                
                val medStats = MedicationCohortStats(MedicationCohort.MEDICATION, medSymptom, medExposed, medRate)
                val nonMedStats = MedicationCohortStats(MedicationCohort.NON_MEDICATION, nonMedSymptom, nonMedExposed, nonMedRate)
                
                val evidence = if (medExposed >= MIN_EXPOSURE_DAYS && nonMedExposed >= MIN_EXPOSURE_DAYS) {
                    val diff = ((nonMedRate - medRate) * 100).roundToInt()
                    ComparisonEvidence.Comparable(medStats, nonMedStats, diff)
                } else {
                    ComparisonEvidence.Insufficient(medStats, nonMedStats)
                }
                
                OieComparison(indicator, evidence)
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
}
