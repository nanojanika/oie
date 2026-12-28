package ee.nano.ui.analysis

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.domain.analysis.FilterableEffectiveness
import ee.nano.domain.analysis.OverlapFilter
import ee.nano.domain.model.*
import ee.nano.domain.model.MedicationCohort.MEDICATION
import ee.nano.domain.model.MedicationCohort.NON_MEDICATION
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.isAnalysisRangeTooLong
import ee.nano.domain.repository.IAnalysisRunner
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.ui.common.showsOwnRecords
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingCommand
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ee.nano.util.AppLog
import kotlin.time.Duration.Companion.seconds

private const val TAG = "EffectivenessTimeline"

private fun evidenceTarget(person: PersonTarget): PersonTarget? = when {
    person.showsOwnRecords() -> PersonTarget.Self
    person == PersonTarget.Self -> null
    else -> person
}

private data class TimelineInputs(
    val bounds: Pair<String, String>?,
    val person: PersonTarget,
    val station: PollenStation,
)

data class TimelineScreenState(
    val timeline: EffectivenessTimelineUiState = EffectivenessTimelineUiState.Loading,
    val selectedDay: DailyEffectiveness? = null,
    val selectedEvidence: SelectedComparisonEvidence? = null
)

sealed class EffectivenessTimelineUiState {
    object Loading : EffectivenessTimelineUiState()
    data class Success(val analysis: EffectivenessAnalysis) : EffectivenessTimelineUiState()
    data class Error(val message: String, val sourceServerFailure: Boolean = false) : EffectivenessTimelineUiState()
    object RangeTooLong : EffectivenessTimelineUiState()
}

private fun selectedEvidenceIn(analysis: EffectivenessAnalysis, indicator: PollenIndicator, cohort: MedicationCohort): SelectedComparisonEvidence? {
    val comparison = analysis.pollenComparisons.firstOrNull { it.indicator == indicator } ?: return null
    val stats = when (cohort) {
        MEDICATION -> comparison.evidence.medicationStats
        NON_MEDICATION -> comparison.evidence.nonMedicationStats
    }
    return SelectedComparisonEvidence(
        indicator = indicator,
        cohort = cohort,
        exposedDates = stats.exposedDates.toSet(),
        overlapDates = stats.overlapDates.toSet()
    )
}

class EffectivenessTimelineViewModel(
    private val getEffectivenessTimelineUseCase: GetEffectivenessTimelineUseCase,
    private val contextRepo: ISelectedContextRepository,
    private val analysisRunner: IAnalysisRunner,
) : ViewModel() {

    private val _timelineState = MutableStateFlow<EffectivenessTimelineUiState>(EffectivenessTimelineUiState.Loading)
    val timelineState: StateFlow<EffectivenessTimelineUiState> = _timelineState.asStateFlow()

    private val _selectedDay = MutableStateFlow<DailyEffectiveness?>(null)
    val selectedDay: StateFlow<DailyEffectiveness?> = _selectedDay.asStateFlow()

    private val _selectedEvidence = MutableStateFlow<SelectedComparisonEvidence?>(null)
    val selectedEvidence: StateFlow<SelectedComparisonEvidence?> = _selectedEvidence.asStateFlow()

    private val loaded = MutableStateFlow<FilterableEffectiveness?>(null)
    private val chosenFilter = MutableStateFlow(OverlapFilter())

    var filter: OverlapFilter
        get() = chosenFilter.value
        set(value) {
            chosenFilter.value = value
        }

    private var observationJob: Job? = null

    init {
        retry()
        viewModelScope.launch {
            combine(loaded, chosenFilter) { data, chosen -> data to chosen }.collectLatest { (data, chosen) ->
                if (data == null) return@collectLatest
                try {
                    val analysis = analysisRunner.compute { data.withFilter(chosen) }
                    if (loaded.value === data) showAnalysis(analysis)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "timeline calculation failed", e)
                    showWithoutData(EffectivenessTimelineUiState.Error(""))
                }
            }
        }
    }

    private fun showWithoutData(state: EffectivenessTimelineUiState) {
        loaded.value = null
        _selectedDay.value = null
        _selectedEvidence.value = null
        _timelineState.value = state
    }

    fun retry() {
        observationJob?.cancel()
        observationJob = viewModelScope.launch {
            contextRepo.selectedContext
                .map { TimelineInputs(it.dateRange.bounds, it.activePerson, it.station) }
                .distinctUntilChanged()
                .collectLatest { inputs ->
                    val bounds = inputs.bounds
                    if (bounds == null) {
                        showWithoutData(EffectivenessTimelineUiState.Success(EffectivenessAnalysis(emptyList(), emptyList())))
                        return@collectLatest
                    }

                    val (startDate, endDate) = bounds
                    if (isAnalysisRangeTooLong(startDate, endDate)) {
                        showWithoutData(EffectivenessTimelineUiState.RangeTooLong)
                        return@collectLatest
                    }
                    val target = evidenceTarget(inputs.person)
                    if (target == null) {
                        showWithoutData(EffectivenessTimelineUiState.Success(EffectivenessAnalysis(emptyList(), emptyList())))
                        return@collectLatest
                    }
                    var initialLoad = true
                    getEffectivenessTimelineUseCase.observeEvidenceChanges(target)
                        .onStart { emit(Unit) }
                        .collectLatest {
                            val keepShown = !initialLoad && _timelineState.value is EffectivenessTimelineUiState.Success
                            initialLoad = false
                            if (!keepShown) showWithoutData(EffectivenessTimelineUiState.Loading)

                            val result = analysisRunner.compute {
                                getEffectivenessTimelineUseCase.load(
                                    startDate = startDate,
                                    endDate = endDate,
                                    target = target,
                                    station = inputs.station
                                )
                            }

                            show(result, keepShown)
                        }
                }
        }
    }

    private fun show(result: Result<FilterableEffectiveness>, keptShown: Boolean) {
        if (result is Result.Success) {
            loaded.value = result.data
            return
        }
        if (keptShown) {
            AppLog.w(TAG, "evidence reload kept the shown timeline") { if (result is Result.Error) result.message else "evidence incomplete" }
            return
        }
        showWithoutData(
            if (result is Result.Error) {
                EffectivenessTimelineUiState.Error(result.message, result.cause?.isSourceServerFailure() == true)
            } else {
                EffectivenessTimelineUiState.Loading
            }
        )
    }

    private fun showAnalysis(analysis: EffectivenessAnalysis) {
        _timelineState.value = EffectivenessTimelineUiState.Success(analysis)
        keepSelectionOn(analysis)
    }

    private fun keepSelectionOn(analysis: EffectivenessAnalysis) {
        _selectedDay.update { day -> day?.let { analysis.timeline.firstOrNull { it.date == day.date } } }
        _selectedEvidence.update { selected -> selected?.let { selectedEvidenceIn(analysis, it.indicator, it.cohort) } }
    }

    fun selectDay(day: DailyEffectiveness?) {
        _selectedDay.value = day
    }

    fun selectEvidence(indicator: PollenIndicator, cohort: MedicationCohort) {
        val currentSelection = _selectedEvidence.value
        if (currentSelection?.indicator == indicator && currentSelection.cohort == cohort) {
            _selectedEvidence.value = null
            return
        }

        val analysis = (_timelineState.value as? EffectivenessTimelineUiState.Success)?.analysis ?: return
        _selectedEvidence.value = selectedEvidenceIn(analysis, indicator, cohort) ?: return
    }

    fun clearEvidenceSelection() {
        _selectedEvidence.value = null
    }

    private fun stateNow() = TimelineScreenState(_timelineState.value, _selectedDay.value, _selectedEvidence.value)

    private val _uiState = MutableStateFlow(stateNow())

    val uiState: StateFlow<TimelineScreenState> = _uiState.asStateFlow()

    fun refreshUiState(): StateFlow<TimelineScreenState> {
        _uiState.value = stateNow()
        return uiState
    }

    init {
        viewModelScope.launch {
            SharingStarted.WhileSubscribed(5.seconds).command(_uiState.subscriptionCount)
                .distinctUntilChanged()
                .collectLatest { command ->
                    if (command == SharingCommand.START) {
                        combine(_timelineState, _selectedDay, _selectedEvidence) { _, _, _ -> stateNow() }.collect { _uiState.value = it }
                    }
                }
        }
    }
}
