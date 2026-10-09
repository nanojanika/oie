package ee.nano.ui.analysis

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.domain.model.*
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.isAnalysisRangeTooLong
import ee.nano.domain.repository.IAnalysisRunner
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.repository.ISelectedContextRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingCommand
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

data class TimelineScreenState(
    val timeline: EffectivenessTimelineUiState = EffectivenessTimelineUiState.Loading,
    val selectedDay: DailyEffectiveness? = null,
    val selectedEvidence: SelectedComparisonEvidence? = null
)

sealed class EffectivenessTimelineUiState {
    object Loading : EffectivenessTimelineUiState()
    data class Success(val analysis: EffectivenessAnalysis) : EffectivenessTimelineUiState()
    data class Error(val message: String) : EffectivenessTimelineUiState()
    object RangeTooLong : EffectivenessTimelineUiState()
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

    private var observationJob: Job? = null

    init {
        observeDateRange()
    }

    private fun observeDateRange() {
        observationJob?.cancel()
        observationJob = viewModelScope.launch {
            contextRepo.selectedContext.collectLatest { context ->
                val bounds = context.dateRange.bounds
                if (bounds == null) {
                    _selectedDay.value = null
                    _selectedEvidence.value = null
                    _timelineState.value = EffectivenessTimelineUiState.Success(EffectivenessAnalysis(emptyList(), emptyList()))
                    return@collectLatest
                }

                val (startDate, endDate) = bounds
                if (isAnalysisRangeTooLong(startDate, endDate)) {
                    _selectedDay.value = null
                    _selectedEvidence.value = null
                    _timelineState.value = EffectivenessTimelineUiState.RangeTooLong
                    return@collectLatest
                }
                getEffectivenessTimelineUseCase.observeEvidenceChanges(context.activePerson)
                    .onStart { emit(Unit) }
                    .collectLatest {
                        _selectedDay.value = null
                        _selectedEvidence.value = null
                        _timelineState.value = EffectivenessTimelineUiState.Loading

                        val result = analysisRunner.compute {
                            getEffectivenessTimelineUseCase(
                                startDate = startDate,
                                endDate = endDate,
                                target = context.activePerson,
                                station = context.station
                            )
                        }

                        _timelineState.value = when (result) {
                            is Result.Success -> EffectivenessTimelineUiState.Success(result.data)
                            is Result.Error -> EffectivenessTimelineUiState.Error(result.message)
                            is Result.Loading -> EffectivenessTimelineUiState.Loading
                        }
                    }
                }
        }
    }
    
    fun retry() {
        observeDateRange()
    }

    fun selectDay(day: DailyEffectiveness?) {
        _selectedDay.value = day
    }

    fun selectEvidence(indicator: OieIndicator, cohort: MedicationCohort) {
        val currentSelection = _selectedEvidence.value
        if (currentSelection?.indicator == indicator && currentSelection.cohort == cohort) {
            _selectedEvidence.value = null
            return
        }

        val analysis = (_timelineState.value as? EffectivenessTimelineUiState.Success)?.analysis ?: return
        val comparison = analysis.oieComparisons.firstOrNull { it.indicator == indicator } ?: return
        val stats = when (cohort) {
            MedicationCohort.MEDICATION -> comparison.evidence.medicationStats
            MedicationCohort.NON_MEDICATION -> comparison.evidence.nonMedicationStats
        }
        _selectedEvidence.value = SelectedComparisonEvidence(
            indicator = indicator,
            cohort = cohort,
            exposedDates = stats.exposedDates.toSet(),
            overlapDates = stats.overlapDates.toSet()
        )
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
            SharingStarted.WhileSubscribed(5_000).command(_uiState.subscriptionCount)
                .distinctUntilChanged()
                .collectLatest { command ->
                    if (command == SharingCommand.START) {
                        combine(_timelineState, _selectedDay, _selectedEvidence) { _, _, _ -> stateNow() }.collect { _uiState.value = it }
                    }
                }
        }
    }
}
