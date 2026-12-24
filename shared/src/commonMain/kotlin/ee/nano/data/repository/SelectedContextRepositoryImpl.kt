package ee.nano.data.repository

import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class SelectedContextRepositoryImpl(
    private val profileStore: IUserProfileRepository,
    clock: IClock
) : ISelectedContextRepository {

    private val _selectedContext = MutableStateFlow(
        SelectedAppContext(
            activePerson = PersonTarget.Self,
            station = profileStore.getSelectedStation(),
            dateRange = DateUtils.today(clock).let { today ->
                DateRange.of(DateUtils.addDays(today, -(DateRangePreset.DAYS_30.days - 1)), today)
            },
            dateRangePreset = DateRangePreset.DAYS_30,
            useCustomRange = false,
            monitoredSymptomIds = profileStore.getMonitoredSymptomIds(),
            chosenCourses = profileStore.getChosenCourses()
        )
    )

    override val selectedContext: StateFlow<SelectedAppContext> = _selectedContext.asStateFlow()

    override fun updateContext(context: SelectedAppContext) {
        _selectedContext.value = context
    }

    override fun transformContext(transform: (SelectedAppContext) -> SelectedAppContext) {
        _selectedContext.update(transform)
    }
}
