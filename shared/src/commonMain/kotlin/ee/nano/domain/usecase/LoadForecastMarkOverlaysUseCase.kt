package ee.nano.domain.usecase

import ee.nano.util.DateUtils
import ee.nano.util.IClock
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.medicationPeriodsOf
import ee.nano.domain.model.mergeMedicationLayers
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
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
    private val clock: IClock,
) {

    suspend operator fun invoke(
        start: String,
        end: String,
        symptomIds: Set<Long>,
        activePerson: PersonTarget,
        symptomsOf: (DiaryEntryWithDetails) -> List<DiarySymptom>,
        symptomRecords: () -> List<SymptomRecord>
    ): ForecastMarkOverlays {
        val today = DateUtils.today(clock)
        fun List<DiaryEntryWithDetails>.resolved() = map { it.copy(symptoms = symptomsOf(it)) }
        fun filter() = OverlayFilter(start, end, symptomIds, symptomRecords(), today)
        return when (activePerson) {
            is PersonTarget.LinkedChild -> {
                val childDetails = linkedChildrenData.childrenDiaryDetails.value[activePerson.uid]?.resolved()
                linkedChildOverlays(activePerson.uid, childDetails, filter())
            }
            is PersonTarget.ManagedDependent -> {
                val dependentDetails = dependentsData.dependentDiaryDetails.value[activePerson.id]?.resolved()
                dependentOverlays(activePerson.id, dependentDetails, filter())
            }
            PersonTarget.Self -> selfOverlays(ownRemoteData.remoteOwnDiaryDetails.value.resolved(), filter())
        }
    }

    private class OverlayFilter(
        val start: String,
        val end: String,
        val symptomIds: Set<Long>,
        val symptomRecords: List<SymptomRecord>,
        val today: String,
    ) {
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
                val smDates = marks?.filter { it.marked && it.date in range }?.map { it.date }?.toSet() ?: emptySet()
                val deDates = entries?.filter { it.date in range }?.map { it.date }?.toSet() ?: emptySet()
                return smDates + deDates
            }
            val smDates = if (MARKED_DAY_SYMPTOM_ID in symptomIds) {
                marks?.filter { it.marked && it.date in range }?.map { it.date }?.toSet() ?: emptySet()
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
            medicationPeriods: List<MedicationPeriodDisplay>
        ) = ForecastMarkOverlays(
            trendMarkedDates = syncedTrendDates(marks, entries, details),
            markIconsByDate = mergeDistinctByDate(details?.let { detailIcons(it) } ?: emptyMap(), quickMarkIcons(quickMarks)),
            symptomsByDate = details?.let { detailSymptomLabels(it) } ?: emptyMap(),
            medicationPeriods = medicationPeriods
        )
    }

    private suspend fun linkedChildOverlays(uid: String, childDetails: List<DiaryEntryWithDetails>?, filter: OverlayFilter) =
        filter.syncedOverlays(
            marks = linkedChildrenData.childrenSymptomMarks.value[uid],
            entries = linkedChildrenData.childrenDiaryEntries.value[uid],
            details = childDetails,
            quickMarks = linkedChildrenData.childrenQuickMarks.value[uid],
            medicationPeriods = medicationPeriods(
                uid, linkedChildrenData.childrenMedicationEntries.value[uid], linkedChildrenData.childrenMedicationRecords.value[uid], filter
            )
        )

    private suspend fun dependentOverlays(depId: String, dependentDetails: List<DiaryEntryWithDetails>?, filter: OverlayFilter) =
        filter.syncedOverlays(
            marks = dependentsData.dependentSymptomMarks.value[depId],
            entries = dependentDetails?.map { it.entry },
            details = dependentDetails,
            quickMarks = dependentsData.dependentQuickMarks.value[depId],
            medicationPeriods = medicationPeriods(
                depId, dependentsData.dependentMedicationEntries.value[depId], dependentsData.dependentMedicationRecords.value[depId], filter
            )
        )

    private suspend fun selfOverlays(ownRemoteDetails: List<DiaryEntryWithDetails>, filter: OverlayFilter): ForecastMarkOverlays {
        val local = roomSelfOverlays(filter)
        val remote = filter.syncedOverlays(
            marks = ownRemoteData.remoteOwnSymptomMarks.value,
            entries = ownRemoteData.remoteOwnDiaryEntries.value,
            details = ownRemoteDetails,
            quickMarks = ownRemoteData.remoteOwnQuickMarks.value,
            medicationPeriods = emptyList()
        )
        return ForecastMarkOverlays(
            trendMarkedDates = local.trendMarkedDates + remote.trendMarkedDates,
            markIconsByDate = mergeDistinctByDate(local.markIconsByDate, remote.markIconsByDate),
            symptomsByDate = mergeDistinctByDate(local.symptomsByDate, remote.symptomsByDate),
            medicationPeriods = medicationPeriods(
                null, ownRemoteData.remoteOwnMedicationEntries.value, ownRemoteData.remoteOwnMedicationRecords.value, filter
            )
        )
    }

    private suspend fun roomSelfOverlays(filter: OverlayFilter): ForecastMarkOverlays {
        val start = filter.start
        val end = filter.end
        val markedDates = if (filter.showsPlainMarks) dayMarks.getMarkedDatesInRange(start, end, null).toSet() else emptySet()
        val specificIds = filter.specificIds
        val symptomDates = if (!filter.showsAll && specificIds.isNotEmpty()) {
            diaryEntries.getDatesWithSymptomsInRange(specificIds, start, end, null).toSet()
        } else emptySet()

        val dateById = diaryEntries.getEntriesInRange(start, end, null).associate { it.id to it.date }
        val symptomsById = symptomCatalog.getAllSymptomsOnce().associateBy { it.id }
        val shown = diaryEntries.getDiarySymptomsInRange(start, end, null)
            .filter { filter.showsAll || it.symptomId in specificIds }
            .mapNotNull { symptom ->
                val date = dateById[symptom.diaryEntryId] ?: return@mapNotNull null
                val record = symptomsById[symptom.symptomId] ?: return@mapNotNull null
                date to record
            }
        val quickMarkIconsByDate = if (filter.showsPlainMarks) {
            dayMarks.getQuickMarksInRange(start, end, null).groupBy({ it.date }, { it.icon })
        } else emptyMap()

        return ForecastMarkOverlays(
            trendMarkedDates = markedDates + symptomDates,
            markIconsByDate = mergeDistinctByDate(shown.groupBy({ it.first }, { it.second.icon }), quickMarkIconsByDate),
            symptomsByDate = shown.groupBy({ it.first }, { "${it.second.icon} ${it.second.nameEt}" }).mapValues { it.value.distinct() },
            medicationPeriods = emptyList()
        )
    }

    private suspend fun medicationPeriods(
        targetUid: String?,
        syncedEntries: List<MedicationEntry>?,
        syncedRecords: List<MedicationRecord>?,
        filter: OverlayFilter
    ): List<MedicationPeriodDisplay> {
        val entries = if (targetUid == null) medications.getAllMedicationEntriesOwn() else medications.getAllMedicationEntriesTarget(targetUid)
        val merged = mergeMedicationLayers(
            MedicationLayer(entries, medications.getAllMedicationsOnce(targetUid)),
            MedicationLayer(syncedEntries.orEmpty(), syncedRecords.orEmpty())
        )
        val inRange = merged.entries.filter { it.startDate <= filter.end && (it.endDate == null || it.endDate >= filter.start) }
        return medicationPeriodsOf(inRange, merged.records.associateBy { it.id }, filter.today)
    }
}

private fun mergeDistinctByDate(
    first: Map<String, List<String>>,
    second: Map<String, List<String>>
): Map<String, List<String>> =
    (first.keys + second.keys).associateWith { date ->
        (first[date].orEmpty() + second[date].orEmpty()).distinct()
    }
