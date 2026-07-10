package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord

class MergeMedicationDataUseCase {

    data class Input(
        val startDate: String,
        val endDate: String,
        val localEntries: List<MedicationEntry>,
        val localRecords: Map<Long, MedicationRecord>,
        val ownRemoteEntries: List<MedicationEntry>,
        val ownRemoteRecords: List<MedicationRecord>,
        val externalEntries: List<MedicationEntry>,
        val externalRecords: List<MedicationRecord>
    )

    data class Output(
        val mergedEntries: List<MedicationEntry>,
        val mergedRecords: Map<Long, MedicationRecord>,
        val periods: List<MedicationPeriodDisplay>
    )

    operator fun invoke(input: Input): Output {
        val extraRemoteEntries = input.ownRemoteEntries
            .missingFrom(input.localEntries.ids())
            .overlapping(input)
        val extraRemoteRecords = input.ownRemoteRecords.recordsMissingFrom(input.localRecords)

        val extraExternalEntries = input.externalEntries
            .missingFrom(input.localEntries.ids() + extraRemoteEntries.ids())
            .overlapping(input)
        val extraExternalRecords = input.externalRecords
            .recordsMissingFrom(input.localRecords + extraRemoteRecords, matchNames = false)

        val mergedEntries = input.localEntries + extraRemoteEntries + extraExternalEntries
        val mergedRecords = input.localRecords + extraRemoteRecords + extraExternalRecords

        return Output(mergedEntries, mergedRecords, mergedEntries.toPeriods(mergedRecords))
    }

    private fun List<MedicationEntry>.ids(): Set<Long> = map { it.id }.toSet()

    private fun List<MedicationEntry>.missingFrom(knownIds: Set<Long>): List<MedicationEntry> =
        filter { it.id !in knownIds }

    private fun List<MedicationEntry>.overlapping(input: Input): List<MedicationEntry> =
        filter { it.startDate <= input.endDate && (it.endDate == null || it.endDate >= input.startDate) }

    private fun List<MedicationRecord>.recordsMissingFrom(
        knownRecords: Map<Long, MedicationRecord>,
        matchNames: Boolean = true
    ): Map<Long, MedicationRecord> {
        val knownIds = knownRecords.keys
        val knownNames = knownRecords.values.map { it.name }.toSet()
        return filter { it.id !in knownIds && (!matchNames || it.name !in knownNames) }
            .associateBy { it.id }
    }

    private fun List<MedicationEntry>.toPeriods(
        records: Map<Long, MedicationRecord>
    ): List<MedicationPeriodDisplay> = mapNotNull { entry ->
        val record = records[entry.medicationId] ?: return@mapNotNull null
        MedicationPeriodDisplay(
            medicationName = record.name,
            category = record.category,
            startDate = entry.startDate,
            endDate = entry.endDate,
            status = entry.status
        )
    }
}
