package ee.nano.domain.usecase

import ee.nano.data.local.DiaryDao
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomMark

class FetchAnalysisDataUseCase(private val dao: DiaryDao) {

    data class Input(
        val startDate: String,
        val endDate: String,
        val showOwnLocal: Boolean,
        val externalSymptomMarks: List<SymptomMark>,
        val externalDiaryEntries: List<DiaryEntry>,
        val ownRemoteSymptomMarks: List<SymptomMark>,
        val ownRemoteMedEntries: List<MedicationEntry>,
        val ownRemoteMedRecords: List<MedicationRecord>,
        val externalMedEntries: List<MedicationEntry>,
        val externalMedRecords: List<MedicationRecord>
    )

    data class Output(
        val allSymptomDates: Set<String>,
        val severityByDate: Map<String, Int>,
        val medicationPeriods: List<MedicationPeriodDisplay>
    )

    private val mergeMedicationData = MergeMedicationDataUseCase()

    suspend operator fun invoke(input: Input): Output {
        val markedDates = localSetOrEmpty(input.showOwnLocal) {
            dao.getMarkedDatesInRange(input.startDate, input.endDate).toSet()
        } + input.externalSymptomMarks.datesWithin(input) +
            input.ownRemoteSymptomMarks.datesWithin(input)

        val diaryEntries = localListOrEmpty(input.showOwnLocal) {
            dao.getEntriesInRange(input.startDate, input.endDate)
        } + input.externalDiaryEntries.filter { it.date.isWithin(input) }

        val severityByDate = diaryEntries
            .groupBy { it.date }
            .mapValues { (_, entries) -> entries.maxOf { it.overallSeverity } }

        val localMedEntries = localListOrEmpty(input.showOwnLocal) {
            dao.getMedicationEntriesInRange(input.startDate, input.endDate)
        }
        val localMedRecords = localOrEmpty(input.showOwnLocal, emptyMap()) {
            dao.getAllMedicationsOnce().associateBy { it.id }
        }

        val mergedOutput = mergeMedicationData(
            MergeMedicationDataUseCase.Input(
                startDate = input.startDate,
                endDate = input.endDate,
                localEntries = localMedEntries,
                localRecords = localMedRecords,
                ownRemoteEntries = input.ownRemoteMedEntries,
                ownRemoteRecords = input.ownRemoteMedRecords,
                externalEntries = input.externalMedEntries,
                externalRecords = input.externalMedRecords
            )
        )

        return Output(markedDates + severityByDate.keys, severityByDate, mergedOutput.periods)
    }

    private suspend fun <T> localOrEmpty(
        enabled: Boolean,
        fallback: T,
        load: suspend () -> T
    ): T = if (!enabled) fallback else runCatching { load() }.getOrElse { fallback }

    private suspend fun <T> localListOrEmpty(
        enabled: Boolean,
        load: suspend () -> Collection<T>
    ): List<T> = localOrEmpty(enabled, emptyList<T>(), load).toList()

    private suspend fun <T> localSetOrEmpty(
        enabled: Boolean,
        load: suspend () -> Set<T>
    ): Set<T> = localOrEmpty(enabled, emptySet(), load)

    private fun List<SymptomMark>.datesWithin(input: Input): Set<String> =
        filter { it.date.isWithin(input) }.map { it.date }.toSet()

    private fun String.isWithin(input: Input): Boolean = this in input.startDate..input.endDate
}
