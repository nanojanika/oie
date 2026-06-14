package ee.nano.domain.usecase

import ee.nano.data.local.DiaryDao
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomMark

class FetchAnalysisDataUseCase(private val dao: DiaryDao) {

    data class Input(
        val startDate:              String,
        val endDate:                String,
        val showOwnLocal:           Boolean,
        val externalSymptomMarks:   List<SymptomMark>,
        val externalDiaryEntries:   List<DiaryEntry>,
        val ownRemoteSymptomMarks:  List<SymptomMark>,
        val ownRemoteMedEntries:    List<MedicationEntry>,
        val ownRemoteMedRecords:    List<MedicationRecord>,
        val externalMedEntries:     List<MedicationEntry>,
        val externalMedRecords:     List<MedicationRecord>
    )

    data class Output(
        val allSymptomDates:    Set<String>,
        val severityByDate:     Map<String, Int>,
        val medicationPeriods:  List<MedicationPeriodDisplay>
    )

    private val mergeMedicationData = MergeMedicationDataUseCase()

    suspend operator fun invoke(input: Input): Output {
        val ownMarkedDates: Set<String> = if (input.showOwnLocal) try {
            dao.getMarkedDatesInRange(input.startDate, input.endDate).toSet()
        } catch (_: Exception) { emptySet() } else emptySet()

        val childMarkDates = input.externalSymptomMarks
            .filter { it.date in input.startDate..input.endDate }
            .map { it.date }.toSet()
        val ownRemoteMarkDates = input.ownRemoteSymptomMarks
            .filter { it.date in input.startDate..input.endDate }
            .map { it.date }.toSet()
        val markedDates = ownMarkedDates + childMarkDates + ownRemoteMarkDates

        val ownDiaryEntries: List<DiaryEntry> = if (input.showOwnLocal) try {
            dao.getEntriesInRange(input.startDate, input.endDate)
        } catch (_: Exception) { emptyList() } else emptyList()

        val childDiaryEntries = input.externalDiaryEntries
            .filter { it.date in input.startDate..input.endDate }
        val diaryEntries = ownDiaryEntries + childDiaryEntries
        val severityByDate: Map<String, Int> = diaryEntries
            .groupBy { it.date }
            .mapValues { (_, entries) -> entries.maxOf { it.overallSeverity } }

        val allSymptomDates = markedDates + severityByDate.keys

        val localMedEntries = if (input.showOwnLocal) try {
            dao.getMedicationEntriesInRange(input.startDate, input.endDate)
        } catch (_: Exception) { emptyList() } else emptyList()
        val localMedRecords = if (input.showOwnLocal) try {
            dao.getAllMedicationsOnce().associateBy { it.id }
        } catch (_: Exception) { emptyMap() } else emptyMap()

        val mergedOutput = mergeMedicationData(
            MergeMedicationDataUseCase.Input(
                startDate        = input.startDate,
                endDate          = input.endDate,
                localEntries     = localMedEntries,
                localRecords     = localMedRecords,
                ownRemoteEntries = input.ownRemoteMedEntries,
                ownRemoteRecords = input.ownRemoteMedRecords,
                externalEntries  = input.externalMedEntries,
                externalRecords  = input.externalMedRecords
            )
        )

        return Output(allSymptomDates, severityByDate, mergedOutput.periods)
    }
}
