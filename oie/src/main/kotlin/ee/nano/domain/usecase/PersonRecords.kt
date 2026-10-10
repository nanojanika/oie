package ee.nano.domain.usecase

import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationTakenFact
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SyncedSymptomCatalogue
import ee.nano.domain.model.knownStamp
import ee.nano.domain.model.mergeLocalAndMirror
import ee.nano.domain.model.mergeLocalAndMirrorMedication
import ee.nano.domain.model.quickMarkLabelsByDate
import ee.nano.domain.model.statusOn
import ee.nano.domain.model.symptomFeelingByDate
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

internal data class PersonRecords(
    val symptomMarks: List<SymptomMark> = emptyList(),
    val diaryDetails: List<DiaryEntryWithDetails> = emptyList(),
    val quickMarks: List<QuickMark> = emptyList(),
    val medication: MedicationLayer = MedicationLayer(),
    val takenLogs: List<MedicationTakenLog> = emptyList(),
) {
    fun mergedWith(mirror: PersonRecords): PersonRecords {
        val (medication, takenLogs) = mergeLocalAndMirrorMedication(medication, takenLogs, mirror.medication, mirror.takenLogs)
        return PersonRecords(
            symptomMarks = mergeLocalAndMirror(symptomMarks, mirror.symptomMarks, id = { it.id }, updatedAt = { it.updatedAt.knownStamp() }),
            diaryDetails = mergeLocalAndMirror(diaryDetails, mirror.diaryDetails, id = { it.entry.id }, updatedAt = { it.entry.updatedAt.knownStamp() }),
            quickMarks = mergeLocalAndMirror(quickMarks, mirror.quickMarks, id = { it.id }, updatedAt = { it.updatedAt.knownStamp() }),
            medication = medication,
            takenLogs = takenLogs
        )
    }

    fun toExportBlock(
        displayName: String,
        period: ClosedRange<String>,
        today: String,
        catalogue: SyncedSymptomCatalogue,
        monitoredSymptomIds: Set<Long>,
        lang: AppLanguage
    ): PersonExportBlock {
        val shown = inPeriod(period)
        val markedDates = shown.symptomMarks.map { it.date }.toSet()
        val diarySymptomSources = listOf(catalogue.symptomsByDate(shown.diaryDetails))
        val (medicationPeriods, medicationTaken) = medicationExport(shown.medication, shown.takenLogs, period, today)
        return PersonExportBlock(
            displayName = displayName,
            symptomMarkedDates = markedDates,
            symptomSeverityByDate = symptomFeelingByDate(diarySymptomSources, monitoredSymptomIds),
            markedDayDates = markedDates,
            symptomsByDate = symptomLabelsByDate(diarySymptomSources, monitoredSymptomIds, catalogue, lang),
            allergensByDate = allergensByDate(shown.diaryDetails),
            quickMarksByDate = quickMarkLabelsByDate(shown.quickMarks, lang),
            medicationPeriods = medicationPeriods,
            medicationTakenLogs = medicationTaken,
            stationIdsByDate = groupStationIdsByDate(
                shown.diaryDetails.map { it.entry.date to it.entry.stationId } +
                    shown.symptomMarks.map { it.date to it.stationId } +
                    shown.quickMarks.map { it.date to it.stationId }
            )
        )
    }

    private fun inPeriod(period: ClosedRange<String>): PersonRecords = copy(
        symptomMarks = symptomMarks.filter { it.date in period },
        diaryDetails = diaryDetails.filter { it.entry.date in period },
        quickMarks = quickMarks.filter { it.date in period },
        takenLogs = takenLogs.filter { it.date in period }
    )
}

private fun allergensByDate(details: List<DiaryEntryWithDetails>): Map<String, List<AllergenEvent>> =
    details.groupBy { it.entry.date }
        .mapValues { (_, ds) -> ds.flatMap { d -> d.allergens.map { AllergenEvent(it.name, it.severity) } } }
        .filterValues { it.isNotEmpty() }

private fun groupStationIdsByDate(pairs: List<Pair<String, Int>>): Map<String, Set<Int>> =
    pairs.groupBy({ it.first }, { it.second }).mapValues { (_, ids) -> ids.toSet() }

private fun medicationExport(
    layer: MedicationLayer,
    logs: List<MedicationTakenLog>,
    period: ClosedRange<String>,
    today: String
): Pair<List<MedicationPeriodDisplay>, List<MedicationTakenFact>> {
    val records = layer.records.associateBy { it.id }
    val coursesById = HashMap<Long, MedicationEntry>()
    layer.entries.forEach { coursesById.putIfAbsent(it.remoteId ?: it.id, it) }
    layer.entries.forEach { coursesById.putIfAbsent(it.id, it) }
    val periods = layer.entries
        .filter { it.startDate <= period.endInclusive && (it.endDate == null || it.endDate >= period.start) }
        .mapNotNull { entry ->
            val record = records[entry.medicationId] ?: return@mapNotNull null
            MedicationPeriodDisplay(
                medicationName = record.name,
                isCustom = record.isCustom,
                category = record.category,
                startDate = entry.startDate,
                endDate = entry.endDate,
                status = entry.statusOn(today),
                reminderType = entry.reminderType,
                reminderIntervalDays = entry.reminderIntervalDays,
                reminderWeekdays = entry.reminderWeekdays
            )
        }
    val taken = logs.mapNotNull { log ->
        val entry = coursesById[log.medicationEntryId] ?: return@mapNotNull null
        val record = records[entry.medicationId] ?: return@mapNotNull null
        MedicationTakenFact(date = log.date, medicationName = record.name, takenByUid = log.takenByUid, isCustom = record.isCustom)
    }
    return periods to taken
}

private fun symptomLabelsByDate(
    sources: List<Map<String, List<DiarySymptom>>>,
    monitoredIds: Set<Long>,
    catalogue: SyncedSymptomCatalogue,
    lang: AppLanguage
): Map<String, List<String>> {
    val recordsById = catalogue.all.associateBy { it.id }
    return sources
        .flatMap { it.entries }
        .groupBy({ it.key }, { it.value })
        .mapValues { (_, lists) ->
            lists.flatten()
                .filter { monitoredIds.isEmpty() || it.symptomId in monitoredIds }
                .mapNotNull { s -> recordsById[s.symptomId]?.let { "${it.icon} ${AppStrings.translateSymptomName(it.nameEt, lang)}" } }
                .distinct()
        }
        .filterValues { it.isNotEmpty() }
}
