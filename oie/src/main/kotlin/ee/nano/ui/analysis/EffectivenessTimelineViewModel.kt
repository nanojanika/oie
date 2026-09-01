package ee.nano.ui.analysis

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.domain.model.*
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.repository.ISelectedContextRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

sealed class EffectivenessTimelineUiState {
    object Loading : EffectivenessTimelineUiState()
    data class Success(val analysis: EffectivenessAnalysis) : EffectivenessTimelineUiState()
    data class Error(val message: String) : EffectivenessTimelineUiState()
    object RangeTooLong : EffectivenessTimelineUiState()
}

class EffectivenessTimelineViewModel(
    private val getEffectivenessTimelineUseCase: GetEffectivenessTimelineUseCase,
    private val contextRepo: ISelectedContextRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<EffectivenessTimelineUiState>(EffectivenessTimelineUiState.Loading)
    val uiState: StateFlow<EffectivenessTimelineUiState> = _uiState.asStateFlow()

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
                val range = context.dateRange

                if (!range.isComplete) {
                    _selectedDay.value = null
                    _selectedEvidence.value = null
                    _uiState.value = EffectivenessTimelineUiState.Success(EffectivenessAnalysis(emptyList(), emptyList()))
                    return@collectLatest
                }

                getEffectivenessTimelineUseCase.observeEvidenceChanges(context.activePerson)
                    .onStart { emit(Unit) }
                    .collectLatest {
                        _selectedDay.value = null
                        _selectedEvidence.value = null
                        _uiState.value = EffectivenessTimelineUiState.Loading

                        val result = getEffectivenessTimelineUseCase(
                            startDate = range.startIso!!,
                            endDate = range.endIso!!,
                            target = context.activePerson,
                            station = context.station
                        )

                        _uiState.value = when (result) {
                            is Result.Success -> EffectivenessTimelineUiState.Success(result.data)
                            is Result.Error -> {
                                when {
                                    result.message.contains("Date range too large") -> {
                                        EffectivenessTimelineUiState.RangeTooLong
                                    }
                                    result.message.contains("Synchronized evidence is unavailable") || 
                                    result.message.contains("no data", ignoreCase = true) -> {
                                        EffectivenessTimelineUiState.Success(EffectivenessAnalysis(emptyList(), emptyList()))
                                    }
                                    else -> {
                                        EffectivenessTimelineUiState.Error(result.message)
                                    }
                                }
                            }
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

        val analysis = (_uiState.value as? EffectivenessTimelineUiState.Success)?.analysis ?: return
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
}
