package ee.nano.ui.oie

import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.LinkedParentsData
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.ui.common.targetUid
import ee.nano.util.AppLanguage
import kotlinx.coroutines.flow.StateFlow

data class OieScreenState(
    val oie: OieUiState = OieUiState.Loading,
    val activeTab: ActiveTab = ActiveTab.CURRENT,
    val headerExpanded: Boolean = false,
    val selectedPreset: DateRangePreset = DateRangePreset.DAYS_30,
    val selectedStation: OieStation = OieStation.DEFAULT,
    val useCustomRange: Boolean = false,
    val customStartDate: String? = null,
    val customEndDate: String? = null,
    val showSymptoms: Boolean = false,
    val symptomMarkedDates: Set<String> = emptySet(),
    val symptomsByDate: Map<String, List<String>> = emptyMap(),
    val showMedications: Boolean = false,
    val medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    val selectedContext: SelectedAppContext = SelectedAppContext(),
    val profile: UserProfile = UserProfile(),
    val linkedChildren: List<LinkedChild> = emptyList(),
    val dependents: List<DependentPerson> = emptyList(),
    val allSymptoms: List<SymptomRecord> = emptyList()
) {
    val monitoredSymptomIds: Set<Long> get() = selectedContext.monitoredSymptomIds
}

sealed interface OieEvent {
    data object Refresh : OieEvent
    data class HeaderExpanded(val expanded: Boolean) : OieEvent
    data class TabSelected(val tab: ActiveTab) : OieEvent
    data object ShowSymptomsToggled : OieEvent
    data object ShowMedicationsToggled : OieEvent
    data class PersonSelected(val uid: String?) : OieEvent
    data class PresetSelected(val preset: DateRangePreset) : OieEvent
    data class SharedRangeChanged(val start: String, val end: String, val useCustom: Boolean) : OieEvent
    data class StationSelected(val station: OieStation) : OieEvent
    data class MonitoredSymptomToggled(val symptomId: Long) : OieEvent
    data object MonitoredSymptomsCleared : OieEvent
    data class LanguageChanged(val language: AppLanguage) : OieEvent
}

internal class OieSyncedFeed(
    private val contextRepo: ISelectedContextRepository,
    private val ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    private val linkedParentsData: LinkedParentsData
) {
    val sources: List<StateFlow<*>> = listOf(
        contextRepo.selectedContext, linkedParentsData.hasLinkedParents,
        linkedChildrenData.childrenSymptomMarks, linkedChildrenData.childrenMedicationEntries, linkedChildrenData.childrenMedicationRecords,
        dependentsData.dependentSymptomMarks, dependentsData.dependentMedicationEntries, dependentsData.dependentMedicationRecords,
        ownRemoteData.remoteOwnSymptomMarks, ownRemoteData.remoteOwnMedicationEntries, ownRemoteData.remoteOwnMedicationRecords
    )

    fun snapshot(): OieSyncedSnapshot {
        val person = contextRepo.selectedContext.value.activePerson
        val childUid = (person as? PersonTarget.LinkedChild)?.uid
        val dependentId = (person as? PersonTarget.ManagedDependent)?.id
        val ownRemote = person == PersonTarget.Self && linkedParentsData.hasLinkedParents.value
        return OieSyncedSnapshot(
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
            }
        )
    }
}

internal data class OieSyncedSnapshot(
    val targetUid: String? = null,
    val marks: List<SymptomMark> = emptyList(),
    val medicationEntries: List<MedicationEntry> = emptyList(),
    val medicationRecords: List<MedicationRecord> = emptyList()
)
