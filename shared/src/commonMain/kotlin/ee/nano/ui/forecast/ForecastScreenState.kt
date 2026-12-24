package ee.nano.ui.forecast

import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationChoice
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.UserProfile
import ee.nano.domain.usecase.ForecastMarkOverlays
import ee.nano.util.AppLanguage

data class ForecastScreenState(
    val forecast: PollenForecastUiState,
    val activeTab: ActiveTab = ActiveTab.CURRENT,
    val headerExpanded: Boolean = false,
    val selectedContext: SelectedAppContext = SelectedAppContext(),
    val profile: UserProfile = UserProfile(),
    val linkedChildren: List<LinkedChild> = emptyList(),
    val dependents: List<DependentPerson> = emptyList(),
    val allSymptoms: List<SymptomRecord> = emptyList(),
    val showSymptoms: Boolean = false,
    val overlays: ForecastMarkOverlays = ForecastMarkOverlays.NONE,
    val showMedications: Boolean = false,
    val medicationChoice: MedicationChoice = MedicationChoice()
)

sealed interface ForecastEvent {
    data object Refresh : ForecastEvent
    data class HeaderExpanded(val expanded: Boolean) : ForecastEvent
    data class TabSelected(val tab: ActiveTab) : ForecastEvent
    data class PersonSelected(val uid: String?) : ForecastEvent
    data class StationSelected(val station: PollenStation) : ForecastEvent
    data object ShowSymptomsToggled : ForecastEvent
    data class MonitoredSymptomToggled(val symptomId: Long) : ForecastEvent
    data object MonitoredSymptomsCleared : ForecastEvent
    data object ShowMedicationsToggled : ForecastEvent
    data class MedicationCourseToggled(val courseId: Long) : ForecastEvent
    data object EveryMedicationCourseShown : ForecastEvent
    data class LanguageChanged(val language: AppLanguage) : ForecastEvent
}
