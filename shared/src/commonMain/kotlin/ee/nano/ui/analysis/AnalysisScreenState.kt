package ee.nano.ui.analysis

import ee.nano.domain.analysis.OverlapFilter
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.model.MedicationChoice
import ee.nano.domain.model.MedicationCohort
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.SyncedSymptomCatalogue
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.sync.ExportSyncReadiness
import ee.nano.util.AppLanguage
import kotlinx.coroutines.flow.StateFlow

data class AnalysisScreenState(
    val data: AnalysisDataUiState,
    val headerExpanded: Boolean = false,
    val selectedContext: SelectedAppContext = SelectedAppContext(),
    val profile: UserProfile = UserProfile(),
    val linkedChildren: List<LinkedChild> = emptyList(),
    val dependents: List<DependentPerson> = emptyList(),
    val allSymptoms: List<SymptomRecord> = emptyList(),
    val correlation: CorrelationUiState = CorrelationUiState.Loading,
    val timeline: TimelineScreenState = TimelineScreenState(),
    val selectedTab: Int = 0,
    val exportReadiness: ExportSyncReadiness = ExportSyncReadiness(),
    val exportAllergenKeys: Set<String> = emptySet(),
    val medicationChoice: MedicationChoice = MedicationChoice()
) {
    val monitoredSymptomIds: Set<Long> get() = selectedContext.monitoredSymptomIds

    val overlapFilter: OverlapFilter get() = OverlapFilter(
        symptomIds = monitoredSymptomIds.filterTo(LinkedHashSet()) { id ->
            id == MARKED_DAY_SYMPTOM_ID || allSymptoms.isEmpty() || allSymptoms.any { it.id == id }
        },
        courseIds = medicationChoice.chosenIds,
        indicatorIds = data.selectedIndicatorIds
    )
}

sealed interface AnalysisEvent {
    data class HeaderExpanded(val expanded: Boolean) : AnalysisEvent
    data class TabSelected(val index: Int) : AnalysisEvent
    data class PersonSelected(val uid: String?) : AnalysisEvent
    data class PresetSelected(val preset: DateRangePreset) : AnalysisEvent
    data class SharedRangeChanged(val start: String, val end: String, val useCustom: Boolean) : AnalysisEvent
    data class StationSelected(val station: PollenStation) : AnalysisEvent
    data object ShowSymptomsToggled : AnalysisEvent
    data class MonitoredSymptomToggled(val symptomId: Long) : AnalysisEvent
    data object MonitoredSymptomsCleared : AnalysisEvent
    data object ShowMedicationsToggled : AnalysisEvent
    data class MedicationCourseToggled(val courseId: Long) : AnalysisEvent
    data object EveryMedicationCourseShown : AnalysisEvent
    data class IndicatorToggled(val id: Int) : AnalysisEvent
    data object AllIndicatorsSelected : AnalysisEvent
    data object AllIndicatorsDeselected : AnalysisEvent
    data object OverlapFiltersCleared : AnalysisEvent
    data object ShowSumToggled : AnalysisEvent
    data object ZoomIn : AnalysisEvent
    data object ZoomOut : AnalysisEvent
    data object ZoomReset : AnalysisEvent
    data class ZoomChanged(val zoom: Float) : AnalysisEvent
    data class WindowSized(val largeWindow: Boolean) : AnalysisEvent
    data object RetryData : AnalysisEvent
    data object ExportRequested : AnalysisEvent
    data object RetryCorrelation : AnalysisEvent
    data object RetryTimeline : AnalysisEvent
    data class TimelineDaySelected(val day: DailyEffectiveness?) : AnalysisEvent
    data class EvidenceSelected(val indicator: PollenIndicator, val cohort: MedicationCohort) : AnalysisEvent
    data object EvidenceCleared : AnalysisEvent
    data object OpenDiary : AnalysisEvent
    data class LanguageChanged(val language: AppLanguage) : AnalysisEvent
}

internal class AnalysisSyncedFeed(
    private val contextRepo: ISelectedContextRepository,
    private val ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData
) {
    val sources: List<StateFlow<*>> = listOf(
        contextRepo.selectedContext,
        linkedChildrenData.childrenSymptomMarks, linkedChildrenData.childrenDiaryEntries, linkedChildrenData.childrenDiaryDetails,
        linkedChildrenData.childrenMedicationEntries, linkedChildrenData.childrenMedicationRecords,
        dependentsData.dependentSymptomMarks, dependentsData.dependentMedicationEntries, dependentsData.dependentMedicationRecords,
        ownRemoteData.remoteOwnSymptomMarks, ownRemoteData.remoteOwnMedicationEntries, ownRemoteData.remoteOwnMedicationRecords,
        ownRemoteData.remoteOwnDiaryEntries, ownRemoteData.remoteOwnDiaryDetails
    )

    fun snapshot() = AnalysisSyncedSnapshot(
        context = contextRepo.selectedContext.value.let { context ->
            SelectedAppContext(
                activePerson = context.activePerson,
                station = context.station,
                dateRange = context.dateRange,
                lastMeasuredDate = context.lastMeasuredDate
            )
        },
        childrenSymptomMarks = linkedChildrenData.childrenSymptomMarks.value,
        childrenDiaryEntries = linkedChildrenData.childrenDiaryEntries.value,
        childrenDiaryDetails = linkedChildrenData.childrenDiaryDetails.value,
        childrenMedicationEntries = linkedChildrenData.childrenMedicationEntries.value,
        childrenMedicationRecords = linkedChildrenData.childrenMedicationRecords.value,
        dependentSymptomMarks = dependentsData.dependentSymptomMarks.value,
        dependentMedicationEntries = dependentsData.dependentMedicationEntries.value,
        dependentMedicationRecords = dependentsData.dependentMedicationRecords.value,
        remoteOwnSymptomMarks = ownRemoteData.remoteOwnSymptomMarks.value,
        remoteOwnMedicationEntries = ownRemoteData.remoteOwnMedicationEntries.value,
        remoteOwnMedicationRecords = ownRemoteData.remoteOwnMedicationRecords.value,
        remoteOwnDiaryEntries = ownRemoteData.remoteOwnDiaryEntries.value,
        remoteOwnDiaryDetails = ownRemoteData.remoteOwnDiaryDetails.value
    )
}

internal data class AnalysisSyncedSnapshot(
    val context: SelectedAppContext = SelectedAppContext(),
    val childrenSymptomMarks: Map<String, List<SymptomMark>> = emptyMap(),
    val childrenDiaryEntries: Map<String, List<DiaryEntry>> = emptyMap(),
    val childrenDiaryDetails: Map<String, List<DiaryEntryWithDetails>> = emptyMap(),
    val childrenMedicationEntries: Map<String, List<MedicationEntry>> = emptyMap(),
    val childrenMedicationRecords: Map<String, List<MedicationRecord>> = emptyMap(),
    val dependentSymptomMarks: Map<String, List<SymptomMark>> = emptyMap(),
    val dependentMedicationEntries: Map<String, List<MedicationEntry>> = emptyMap(),
    val dependentMedicationRecords: Map<String, List<MedicationRecord>> = emptyMap(),
    val remoteOwnSymptomMarks: List<SymptomMark> = emptyList(),
    val remoteOwnMedicationEntries: List<MedicationEntry> = emptyList(),
    val remoteOwnMedicationRecords: List<MedicationRecord> = emptyList(),
    val remoteOwnDiaryEntries: List<DiaryEntry> = emptyList(),
    val remoteOwnDiaryDetails: List<DiaryEntryWithDetails> = emptyList()
) {
    val selectedChildUids: Set<String> get() = setOfNotNull((context.activePerson as? PersonTarget.LinkedChild)?.uid)
    val selectedDependentIds: Set<String> get() = setOfNotNull((context.activePerson as? PersonTarget.ManagedDependent)?.id)
    val showOwnData: Boolean get() = context.activePerson == PersonTarget.Self

    val externalMarks: List<SymptomMark> get() =
        selectedChildUids.flatMap { uid -> childrenSymptomMarks[uid].orEmpty() } +
            selectedDependentIds.flatMap { id -> dependentSymptomMarks[id].orEmpty() }

    val childDiaryDetails: List<DiaryEntryWithDetails> get() = selectedChildUids.flatMap { uid -> childrenDiaryDetails[uid].orEmpty() }

    val externalMedicationEntries: List<MedicationEntry> get() =
        selectedChildUids.flatMap { uid -> childrenMedicationEntries[uid].orEmpty() } +
            selectedDependentIds.flatMap { id -> dependentMedicationEntries[id].orEmpty() }

    val externalMedicationRecords: List<MedicationRecord> get() =
        selectedChildUids.flatMap { uid -> childrenMedicationRecords[uid].orEmpty() } +
            selectedDependentIds.flatMap { id -> dependentMedicationRecords[id].orEmpty() }
}

internal data class OwnRemoteAnalysisData(
    val marks: List<SymptomMark>,
    val medicationEntries: List<MedicationEntry>,
    val medicationRecords: List<MedicationRecord>,
    val diary: List<PlacedDiaryEntry>
)

internal data class PlacedDiaryEntry(
    val entry: DiaryEntry,
    val symptoms: List<DiarySymptom> = emptyList(),
    val allergens: List<AllergenEvent> = emptyList()
)

internal data class AnalysisDataFeed(
    val syncedSymptomRecords: List<SymptomRecord>,
    val externalMarks: List<SymptomMark>,
    val externalEntries: List<DiaryEntry>,
    val childAllergensByDate: Map<String, List<AllergenEvent>>,
    val childSymptomIdsByDate: Map<String, List<Long>>,
    val childDiarySymptomsByDate: Map<String, List<DiarySymptom>>,
    val ownRemote: OwnRemoteAnalysisData,
    val externalMedicationEntries: List<MedicationEntry>,
    val externalMedicationRecords: List<MedicationRecord>
)

internal fun analysisDataFeed(snapshot: AnalysisSyncedSnapshot, localSymptoms: List<SymptomRecord>): AnalysisDataFeed {
    val childDetails = snapshot.childDiaryDetails
    val catalogue = localSymptoms.takeIf { it.isNotEmpty() }
        ?.let { SyncedSymptomCatalogue(it, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID) }
    val childDiarySymptomsByDate = catalogue?.symptomsByDate(childDetails) ?: syncedSymptomsByDate(childDetails)
    val ownRemoteDiary = snapshot.remoteOwnDiaryDetails.map { detail ->
        PlacedDiaryEntry(detail.entry, catalogue?.symptomsOf(detail) ?: detail.symptoms, allergenEvents(detail))
    }
    val childrenDiaryEntries = snapshot.selectedChildUids.flatMap { uid -> snapshot.childrenDiaryEntries[uid].orEmpty() }
    return AnalysisDataFeed(
        syncedSymptomRecords = catalogue?.addedRecords.orEmpty(),
        externalMarks = snapshot.externalMarks,
        externalEntries = childrenDiaryEntries,
        childAllergensByDate = allergenEventsByDate(childDetails),
        childSymptomIdsByDate = childDiarySymptomsByDate.mapValues { (_, symptoms) -> symptoms.map { it.symptomId } },
        childDiarySymptomsByDate = childDiarySymptomsByDate,
        ownRemote = OwnRemoteAnalysisData(
            marks = snapshot.remoteOwnSymptomMarks,
            medicationEntries = snapshot.remoteOwnMedicationEntries,
            medicationRecords = snapshot.remoteOwnMedicationRecords,
            diary = ownRemoteDiary
        ),
        externalMedicationEntries = snapshot.externalMedicationEntries,
        externalMedicationRecords = snapshot.externalMedicationRecords
    )
}

private fun syncedSymptomsByDate(details: List<DiaryEntryWithDetails>): Map<String, List<DiarySymptom>> = details
    .flatMap { detail -> detail.symptoms.map { detail.entry.date to it } }
    .groupBy({ it.first }, { it.second })

private fun allergenEventsByDate(details: List<DiaryEntryWithDetails>): Map<String, List<AllergenEvent>> = details
    .flatMap { detail -> allergenEvents(detail).map { detail.entry.date to it } }
    .groupBy({ it.first }, { it.second })

private fun allergenEvents(detail: DiaryEntryWithDetails): List<AllergenEvent> =
    detail.allergens.map { allergen -> AllergenEvent(allergen.name, allergen.severity, allergen.category) }
