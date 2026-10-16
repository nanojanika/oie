package ee.nano.domain.usecase

import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.EffectivenessEvidence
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
            diaryDetails = mergeLocalAndMirror(
                diaryDetails, mirror.diaryDetails, id = { it.entry.id to it.entry.createdAt }, updatedAt = { it.entry.updatedAt.knownStamp() }
            ),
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
        val counted = countedSymptomsByDate(shown.diaryDetails, catalogue, monitoredSymptomIds)
        val (medicationPeriods, medicationTaken) = medicationExport(shown.medication, shown.takenLogs, period, today)
        return PersonExportBlock(
            displayName = displayName,
            symptomDates = counted.keys.toSet(),
            symptomSeverityByDate = symptomFeelingByDate(listOf(counted), monitoredIds = emptySet()),
            markedDayDates = shown.symptomMarks.map { it.date }.toSet(),
            symptomsByDate = symptomLabelsByDate(counted, catalogue, lang),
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

    fun toEffectivenessEvidence(period: ClosedRange<String>, catalogue: SyncedSymptomCatalogue): EffectivenessEvidence {
        val shown = inPeriod(period)
        val placed = catalogue.place(shown.diaryDetails)
        val courseOf = courseOfLog(shown.medication.entries)
        val recordIds = shown.medication.records.mapTo(HashSet()) { it.id }
        return EffectivenessEvidence(
            diaryEntries = shown.diaryDetails.map { it.entry },
            symptomMarks = shown.symptomMarks,
            medicationLogs = shown.takenLogs.mapNotNull { log ->
                courseOf(log.medicationEntryId)?.takeIf { it.medicationId in recordIds }?.let { log.copy(medicationEntryId = it.id) }
            },
            diarySymptoms = placed.symptoms,
            medicationEntries = shown.medication.entries.filter { it.overlaps(period) },
            symptomRecords = placed.records,
            medicationRecords = shown.medication.records,
            isComplete = true
        )
    }

    private fun inPeriod(period: ClosedRange<String>): PersonRecords = copy(
        symptomMarks = symptomMarks.filter { it.date in period },
        diaryDetails = diaryDetails.filter { it.entry.date in period },
        quickMarks = quickMarks.filter { it.date in period },
        takenLogs = takenLogs.filter { it.date in period }
    )
}

private fun courseOfLog(courses: List<MedicationEntry>): (Long) -> MedicationEntry? {
    val coursesById = HashMap<Long, MedicationEntry>()
    courses.forEach { coursesById.putIfAbsent(it.remoteId ?: it.id, it) }
    courses.forEach { coursesById.putIfAbsent(it.id, it) }
    return coursesById::get
}

private fun MedicationEntry.overlaps(period: ClosedRange<String>): Boolean =
    startDate <= period.endInclusive && (endDate == null || endDate >= period.start)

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
    val courseOf = courseOfLog(layer.entries)
    val periods = layer.entries
        .filter { it.overlaps(period) }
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
        val entry = courseOf(log.medicationEntryId) ?: return@mapNotNull null
        val record = records[entry.medicationId] ?: return@mapNotNull null
        MedicationTakenFact(date = log.date, medicationName = record.name, takenByUid = log.takenByUid, isCustom = record.isCustom)
    }
    return periods to taken
}

private fun countedSymptomsByDate(
    details: List<DiaryEntryWithDetails>,
    catalogue: SyncedSymptomCatalogue,
    monitoredIds: Set<Long>
): Map<String, List<DiarySymptom>> {
    val placed = catalogue.symptomsByDate(details)
    val namedIds = catalogue.all.mapTo(HashSet()) { it.id }
    return placed
        .mapValues { (_, symptoms) -> symptoms.filter { it.symptomId in namedIds && (monitoredIds.isEmpty() || it.symptomId in monitoredIds) } }
        .filterValues { it.isNotEmpty() }
}

private fun symptomLabelsByDate(
    counted: Map<String, List<DiarySymptom>>,
    catalogue: SyncedSymptomCatalogue,
    lang: AppLanguage
): Map<String, List<String>> {
    val recordsById = catalogue.all.associateBy { it.id }
    return counted.mapValues { (_, symptoms) ->
        symptoms
            .mapNotNull { s -> recordsById[s.symptomId]?.let { "${it.icon} ${AppStrings.translateSymptomName(it.nameEt, lang)}" } }
            .distinct()
    }
}
