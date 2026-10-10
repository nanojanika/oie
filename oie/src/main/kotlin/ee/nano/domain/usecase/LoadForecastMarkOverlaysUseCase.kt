package ee.nano.domain.usecase

import ee.nano.util.DateUtils
import ee.nano.domain.model.statusOn
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.LinkedParentsData
import ee.nano.domain.sync.OwnRemoteData

data class ForecastMarkOverlays(
    val trendMarkedDates: Set<String>,
    val markIconsByDate: Map<String, List<String>>,
    val symptomsByDate: Map<String, List<String>>,
    val medicationPeriods: List<MedicationPeriodDisplay>
) {
    companion object {
        val NONE = ForecastMarkOverlays(emptySet(), emptyMap(), emptyMap(), emptyList())
    }
}

class LoadForecastMarkOverlaysUseCase(
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    private val linkedParentsData: LinkedParentsData,
) {

    suspend operator fun invoke(
        start: String,
        end: String,
        symptomIds: Set<Long>,
        activePerson: PersonTarget,
        symptomsOf: (DiaryEntryWithDetails) -> List<DiarySymptom>,
        symptomRecords: () -> List<SymptomRecord>
    ): ForecastMarkOverlays {
        fun List<DiaryEntryWithDetails>.resolved() = map { it.copy(symptoms = symptomsOf(it)) }
        fun filter() = OverlayFilter(start, end, symptomIds, symptomRecords())
        return when (activePerson) {
            is PersonTarget.LinkedChild -> {
                val childDetails = linkedChildrenData.childrenDiaryDetails.value[activePerson.uid]?.resolved()
                linkedChildOverlays(activePerson.uid, childDetails, filter())
            }
            is PersonTarget.ManagedDependent -> {
                val dependentDetails = dependentsData.dependentDiaryDetails.value[activePerson.id]?.resolved()
                dependentOverlays(activePerson.id, dependentDetails, filter())
            }
            PersonTarget.Self ->
                if (linkedParentsData.hasLinkedParents.value) {
                    val ownRemoteDetails = ownRemoteData.remoteOwnDiaryDetails.value.resolved()
                    remoteSelfOverlays(ownRemoteDetails, filter())
                } else {
                    localSelfOverlays(filter())
                }
        }
    }

    private class OverlayFilter(val start: String, val end: String, val symptomIds: Set<Long>, val symptomRecords: List<SymptomRecord>) {
        val range = start..end
        val showsAll get() = symptomIds.isEmpty()
        val showsPlainMarks get() = symptomIds.isEmpty() || MARKED_DAY_SYMPTOM_ID in symptomIds
        val specificIds get() = symptomIds.filter { it > 0 }

        fun syncedTrendDates(
            marks: List<SymptomMark>?,
            entries: List<DiaryEntry>?,
            details: List<DiaryEntryWithDetails>?
        ): Set<String> {
            if (showsAll) {
                val smDates = marks?.filter { it.date in range }?.map { it.date }?.toSet() ?: emptySet()
                val deDates = entries?.filter { it.date in range }?.map { it.date }?.toSet() ?: emptySet()
                return smDates + deDates
            }
            val smDates = if (MARKED_DAY_SYMPTOM_ID in symptomIds) {
                marks?.filter { it.date in range }?.map { it.date }?.toSet() ?: emptySet()
            } else emptySet()

            val specificIdList = specificIds
            val deDates = if (specificIdList.isNotEmpty()) {
                details
                    ?.filter { detail ->
                        detail.entry.date in range && detail.symptoms.any { s -> s.symptomId in specificIdList }
                    }
                    ?.map { it.entry.date }?.toSet() ?: emptySet()
            } else emptySet()
            return smDates + deDates
        }

        fun quickMarkIcons(quickMarks: List<QuickMark>?): Map<String, List<String>> =
            if (showsPlainMarks) {
                quickMarks
                    ?.filter { it.date in range }
                    ?.groupBy({ it.date }, { it.icon }) ?: emptyMap()
            } else emptyMap()

        fun shownDetails(details: List<DiaryEntryWithDetails>) = details.filter { detail ->
            detail.entry.date in range && (showsAll || detail.symptoms.any { it.symptomId in symptomIds })
        }

        val recordsById = symptomRecords.distinctBy { it.id }.associateBy { it.id }

        fun shownSymptoms(detail: DiaryEntryWithDetails) =
            detail.symptoms.filter { showsAll || it.symptomId in symptomIds }

        fun detailIcons(details: List<DiaryEntryWithDetails>): Map<String, List<String>> =
            shownDetails(details)
                .flatMap { detail ->
                    val icons = shownSymptoms(detail)
                        .mapNotNull { s -> recordsById[s.symptomId]?.icon }
                    icons.map { detail.entry.date to it }
                }
                .groupBy({ it.first }, { it.second })

        fun detailSymptomLabels(details: List<DiaryEntryWithDetails>): Map<String, List<String>> =
            shownDetails(details)
                .flatMap { detail ->
                    val symStrings = shownSymptoms(detail)
                        .mapNotNull { s ->
                            recordsById[s.symptomId]?.let { record ->
                                "${record.icon} ${record.nameEt}"
                            }
                        }
                    symStrings.map { detail.entry.date to it }
                }
                .groupBy({ it.first }, { it.second })
                .mapValues { it.value.distinct() }

        fun syncedOverlays(
            marks: List<SymptomMark>?,
            entries: List<DiaryEntry>?,
            details: List<DiaryEntryWithDetails>?,
            quickMarks: List<QuickMark>?,
            medicationEntries: List<MedicationEntry>?,
            medicationRecords: List<MedicationRecord>?
        ) = ForecastMarkOverlays(
            trendMarkedDates = syncedTrendDates(marks, entries, details),
            markIconsByDate = mergeIconMaps(details?.let { detailIcons(it) } ?: emptyMap(), quickMarkIcons(quickMarks)),
            symptomsByDate = details?.let { detailSymptomLabels(it) } ?: emptyMap(),
            medicationPeriods = syncedMedicationPeriods(medicationEntries, medicationRecords)
        )

        fun syncedMedicationPeriods(
            entries: List<MedicationEntry>?,
            records: List<MedicationRecord>?
        ): List<MedicationPeriodDisplay> {
            val extEntries = entries?.filter { entry ->
                entry.startDate <= end && (entry.endDate == null || entry.endDate >= start)
            } ?: emptyList()
            val extRecords = records?.associateBy { it.id } ?: emptyMap()
            return medicationPeriods(extEntries, extRecords)
        }
    }

    private fun linkedChildOverlays(uid: String, childDetails: List<DiaryEntryWithDetails>?, filter: OverlayFilter) =
        filter.syncedOverlays(
            marks = linkedChildrenData.childrenSymptomMarks.value[uid],
            entries = linkedChildrenData.childrenDiaryEntries.value[uid],
            details = childDetails,
            quickMarks = linkedChildrenData.childrenQuickMarks.value[uid],
            medicationEntries = linkedChildrenData.childrenMedicationEntries.value[uid],
            medicationRecords = linkedChildrenData.childrenMedicationRecords.value[uid]
        )

    private fun dependentOverlays(depId: String, dependentDetails: List<DiaryEntryWithDetails>?, filter: OverlayFilter) =
        filter.syncedOverlays(
            marks = dependentsData.dependentSymptomMarks.value[depId],
            entries = dependentDetails?.map { it.entry },
            details = dependentDetails,
            quickMarks = dependentsData.dependentQuickMarks.value[depId],
            medicationEntries = dependentsData.dependentMedicationEntries.value[depId],
            medicationRecords = dependentsData.dependentMedicationRecords.value[depId]
        )

    private fun remoteSelfOverlays(ownRemoteDetails: List<DiaryEntryWithDetails>, filter: OverlayFilter) =
        filter.syncedOverlays(
            marks = ownRemoteData.remoteOwnSymptomMarks.value,
            entries = ownRemoteData.remoteOwnDiaryEntries.value,
            details = ownRemoteDetails,
            quickMarks = ownRemoteData.remoteOwnQuickMarks.value,
            medicationEntries = ownRemoteData.remoteOwnMedicationEntries.value,
            medicationRecords = ownRemoteData.remoteOwnMedicationRecords.value
        )

    private suspend fun localSelfOverlays(filter: OverlayFilter): ForecastMarkOverlays {
        val start = filter.start
        val end = filter.end
        val symptomIds = filter.symptomIds
        val trendDates = when {
            filter.showsAll -> dayMarks.getMarkedDatesInRange(start, end, null).toSet()
            else -> {
                val smDates = if (MARKED_DAY_SYMPTOM_ID in symptomIds) {
                    dayMarks.getMarkedDatesInRange(start, end, null).toSet()
                } else emptySet()

                val specificIds = filter.specificIds
                val deDates = if (specificIds.isNotEmpty()) {
                    diaryEntries.getDatesWithSymptomsInRange(specificIds, start, end, null).toSet()
                } else emptySet()

                smDates + deDates
            }
        }

        val entriesById = diaryEntries.getEntriesInRange(start, end, null).associateBy { it.id }
        val symptomsById = symptomCatalog.getAllSymptomsOnce().associateBy { it.id }

        val symptomIconsByDate = if (symptomIds.isEmpty() || symptomIds.any { it > 0 }) {
            diaryEntries.getDiarySymptomsInRange(start, end, null)
                .filter { symptomIds.isEmpty() || it.symptomId in symptomIds }
                .mapNotNull { symptom ->
                    val date = entriesById[symptom.diaryEntryId]?.date ?: return@mapNotNull null
                    val icon = symptomsById[symptom.symptomId]?.icon ?: return@mapNotNull null
                    date to icon
                }
                .groupBy({ it.first }, { it.second })
                .mapValues { (_, icons) -> icons.distinct() }
        } else emptyMap()

        val quickMarkIconsByDate = if (filter.showsPlainMarks) {
            dayMarks.getQuickMarksInRange(start, end, null)
                .groupBy { it.date }
                .mapValues { (_, marks) -> marks.map { it.icon }.distinct() }
        } else emptyMap()

        return ForecastMarkOverlays(
            trendMarkedDates = trendDates,
            markIconsByDate = mergeIconMaps(symptomIconsByDate, quickMarkIconsByDate),
            symptomsByDate = localSymptomLabels(entriesById, symptomsById, filter),
            medicationPeriods = localMedicationPeriods(start, end)
        )
    }

    private suspend fun localSymptomLabels(
        entriesById: Map<Long, DiaryEntry>,
        symptomsById: Map<Long, SymptomRecord>,
        filter: OverlayFilter
    ): Map<String, List<String>> {
        val diarySymptoms = diaryEntries.getDiarySymptomsInRange(filter.start, filter.end, null)
        val specificIds = filter.specificIds
        val filteredDiarySymptoms = when {
            filter.showsAll -> diarySymptoms
            specificIds.isNotEmpty() -> diarySymptoms.filter { it.symptomId in specificIds }
            else -> emptyList()
        }
        return filteredDiarySymptoms
            .mapNotNull { ds ->
                val date = entriesById[ds.diaryEntryId]?.date ?: return@mapNotNull null
                val record = symptomsById[ds.symptomId] ?: return@mapNotNull null
                date to "${record.icon} ${record.nameEt}"
            }
            .groupBy({ it.first }, { it.second })
            .mapValues { it.value.distinct() }
    }

    private suspend fun localMedicationPeriods(start: String, end: String): List<MedicationPeriodDisplay> {
        val localEntries = medications.getMedicationEntriesInRange(start, end, null)
        val localRecords = medications.getAllMedicationsOnce(null).associateBy { it.id }
        return medicationPeriods(localEntries, localRecords)
    }
}

private fun medicationPeriods(entries: List<MedicationEntry>, recordsById: Map<Long, MedicationRecord>): List<MedicationPeriodDisplay> {
    val today = DateUtils.today()
    return entries.mapNotNull { entry ->
        val record = recordsById[entry.medicationId] ?: return@mapNotNull null
        MedicationPeriodDisplay(
            medicationName       = record.name,
            isCustom             = record.isCustom,
            category             = record.category,
            startDate            = entry.startDate,
            endDate              = entry.endDate,
            status               = entry.statusOn(today),
            reminderType         = entry.reminderType,
            reminderIntervalDays = entry.reminderIntervalDays,
            reminderWeekdays     = entry.reminderWeekdays
        )
    }
}

private fun mergeIconMaps(
    first: Map<String, List<String>>,
    second: Map<String, List<String>>
): Map<String, List<String>> =
    (first.keys + second.keys).associateWith { date ->
        (first[date].orEmpty() + second[date].orEmpty()).distinct()
    }
