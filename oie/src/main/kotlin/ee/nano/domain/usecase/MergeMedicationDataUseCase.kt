package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord

class MergeMedicationDataUseCase {

    data class Input(
        val startDate:              String,
        val endDate:                String,
        val localEntries:           List<MedicationEntry>,
        val localRecords:           Map<Long, MedicationRecord>,
        val ownRemoteEntries:       List<MedicationEntry>,
        val ownRemoteRecords:       List<MedicationRecord>,
        val externalEntries:        List<MedicationEntry>,
        val externalRecords:        List<MedicationRecord>
    )

    data class Output(
        val mergedEntries: List<MedicationEntry>,
        val mergedRecords: Map<Long, MedicationRecord>,
        val periods:       List<MedicationPeriodDisplay>
    )

    operator fun invoke(input: Input): Output {
        val localEntryIds    = input.localEntries.map { it.id }.toSet()
        val localRecordIds   = input.localRecords.keys
        val localRecordNames = input.localRecords.values.map { it.name }.toSet()

        val extraRemoteEntries = input.ownRemoteEntries
            .filter { it.id !in localEntryIds &&
                it.startDate <= input.endDate &&
                (it.endDate == null || it.endDate >= input.startDate) }
        val extraRemoteRecords = input.ownRemoteRecords
            .filter { it.id !in localRecordIds && it.name !in localRecordNames }
            .associateBy { it.id }

        val allKnownEntryIds    = localEntryIds + extraRemoteEntries.map { it.id }
        val allKnownRecordIds   = localRecordIds + extraRemoteRecords.keys
        val allKnownRecordNames = localRecordNames + extraRemoteRecords.values.map { it.name }

        val extraExternalEntries = input.externalEntries
            .filter { it.id !in allKnownEntryIds &&
                it.startDate <= input.endDate &&
                (it.endDate == null || it.endDate >= input.startDate) }
        val extraExternalRecords = input.externalRecords
            .filter { it.id !in allKnownRecordIds }
            .associateBy { it.id }

        val mergedEntries = input.localEntries + extraRemoteEntries + extraExternalEntries
        val mergedRecords = input.localRecords + extraRemoteRecords + extraExternalRecords

        val periods = mergedEntries.mapNotNull { entry ->
            val record = mergedRecords[entry.medicationId] ?: return@mapNotNull null
            MedicationPeriodDisplay(
                medicationName = record.name,
                category       = record.category,
                startDate      = entry.startDate,
                endDate        = entry.endDate,
                status         = entry.status
            )
        }

        return Output(mergedEntries, mergedRecords, periods)
    }
}
