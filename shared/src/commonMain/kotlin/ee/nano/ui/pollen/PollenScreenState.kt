package ee.nano.ui.pollen

import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationChoice
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationPeriodDisplay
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
import ee.nano.ui.common.SharedSelectionActions
import ee.nano.ui.common.ShownPeriod
import ee.nano.ui.common.targetUid
import ee.nano.util.AppLanguage
import kotlinx.coroutines.flow.StateFlow

data class PollenScreenState(
    val pollen: PollenUiState = PollenUiState.Loading,
    val activeTab: ActiveTab = ActiveTab.CURRENT,
    val headerExpanded: Boolean = false,
    val selectedPreset: DateRangePreset = DateRangePreset.DAYS_30,
    val selectedStation: PollenStation = PollenStation.DEFAULT,
    val useCustomRange: Boolean = false,
    val customStartDate: String? = null,
    val customEndDate: String? = null,
    val showSymptoms: Boolean = false,
    val symptomMarkedDates: Set<String> = emptySet(),
    val symptomsByDate: Map<String, List<String>> = emptyMap(),
    val showMedications: Boolean = false,
    val medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    val medicationChoice: MedicationChoice = MedicationChoice(),
    val selectedContext: SelectedAppContext = SelectedAppContext(),
    val profile: UserProfile = UserProfile(),
    val linkedChildren: List<LinkedChild> = emptyList(),
    val dependents: List<DependentPerson> = emptyList(),
    val allSymptoms: List<SymptomRecord> = emptyList(),
    val shownPeriod: ShownPeriod? = null
) {
    val monitoredSymptomIds: Set<Long> get() = selectedContext.monitoredSymptomIds

}

sealed interface PollenEvent {
    data object Refresh : PollenEvent
    data class HeaderExpanded(val expanded: Boolean) : PollenEvent
    data class TabSelected(val tab: ActiveTab) : PollenEvent
    data object ShowSymptomsToggled : PollenEvent
    data object ShowMedicationsToggled : PollenEvent
    data class PersonSelected(val uid: String?) : PollenEvent
    data class PresetSelected(val preset: DateRangePreset) : PollenEvent
    data class SharedRangeChanged(val start: String, val end: String, val useCustom: Boolean) : PollenEvent
    data class StationSelected(val station: PollenStation) : PollenEvent
    data class MonitoredSymptomToggled(val symptomId: Long) : PollenEvent
    data object MonitoredSymptomsCleared : PollenEvent
    sealed interface CourseChoice : PollenEvent
    data class MedicationCourseToggled(val courseId: Long) : CourseChoice
    data object EveryMedicationCourseShown : CourseChoice
    data class LanguageChanged(val language: AppLanguage) : PollenEvent
}

internal fun SharedSelectionActions.chooseCourses(event: PollenEvent.CourseChoice) = when (event) {
    is PollenEvent.MedicationCourseToggled -> toggleMedicationCourse(event.courseId)
    PollenEvent.EveryMedicationCourseShown -> showEveryMedicationCourse()
}

internal class PollenSyncedFeed(
    private val contextRepo: ISelectedContextRepository,
    private val ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData
) {
    val sources: List<StateFlow<*>> = listOf(
        contextRepo.selectedContext,
        linkedChildrenData.childrenSymptomMarks, linkedChildrenData.childrenMedicationEntries, linkedChildrenData.childrenMedicationRecords,
        linkedChildrenData.childrenDiaryDetails,
        dependentsData.dependentSymptomMarks, dependentsData.dependentMedicationEntries, dependentsData.dependentMedicationRecords,
        ownRemoteData.remoteOwnSymptomMarks, ownRemoteData.remoteOwnMedicationEntries, ownRemoteData.remoteOwnMedicationRecords
    )

    fun snapshot(): PollenSyncedSnapshot {
        val person = contextRepo.selectedContext.value.activePerson
        val childUid = (person as? PersonTarget.LinkedChild)?.uid
        val dependentId = (person as? PersonTarget.ManagedDependent)?.id
        val ownRemote = person == PersonTarget.Self
        return PollenSyncedSnapshot(
            targetUid = person.targetUid(),
            marks = linkedChildrenData.childrenSymptomMarks.value[childUid].orEmpty() +
                dependentsData.dependentSymptomMarks.value[dependentId].orEmpty() +
                (if (ownRemote) ownRemoteData.remoteOwnSymptomMarks.value else emptyList()),
            medicationEntries = when {
                childUid != null -> linkedChildrenData.childrenMedicationEntries.value[childUid].orEmpty()
                dependentId != null -> dependentsData.dependentMedicationEntries.value[dependentId].orEmpty()
                ownRemote -> ownRemoteData.remoteOwnMedicationEntries.value
                else -> emptyList()
            },
            medicationRecords = when {
                childUid != null -> linkedChildrenData.childrenMedicationRecords.value[childUid].orEmpty()
                dependentId != null -> dependentsData.dependentMedicationRecords.value[dependentId].orEmpty()
                ownRemote -> ownRemoteData.remoteOwnMedicationRecords.value
                else -> emptyList()
            },
            diaryDetails = linkedChildrenData.childrenDiaryDetails.value[childUid].orEmpty()
        )
    }
}

internal data class PollenSyncedSnapshot(
    val targetUid: String? = null,
    val marks: List<SymptomMark> = emptyList(),
    val medicationEntries: List<MedicationEntry> = emptyList(),
    val medicationRecords: List<MedicationRecord> = emptyList(),
    val diaryDetails: List<DiaryEntryWithDetails> = emptyList()
)

internal fun pollenSymptomLabels(
    local: List<Pair<String, DiarySymptom>>,
    synced: List<DiaryEntryWithDetails>,
    catalog: List<SymptomRecord>,
    shows: (Long) -> Boolean
): Map<String, List<String>> {
    val catalogue = SyncedSymptomCatalogue(catalog, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
    val syncedPairs = synced.flatMap { detail -> catalogue.symptomsOf(detail).map { detail.entry.date to it } }
    val records = catalogue.all.associateBy { it.id }
    return (local + syncedPairs)
        .filter { (_, symptom) -> shows(symptom.symptomId) }
        .mapNotNull { (date, symptom) -> records[symptom.symptomId]?.let { date to "${it.icon} ${it.nameEt}" } }
        .groupBy({ it.first }, { it.second })
        .mapValues { it.value.distinct() }
}
