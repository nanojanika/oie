package ee.nano.ui.analysis

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.Result
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.repository.ISelectedContextRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

sealed class EffectivenessTimelineUiState {
    object Loading : EffectivenessTimelineUiState()
    data class Success(val timeline: List<DailyEffectiveness>) : EffectivenessTimelineUiState()
    data class Error(val message: String) : EffectivenessTimelineUiState()
}

class EffectivenessTimelineViewModel(
    private val getEffectivenessTimelineUseCase: GetEffectivenessTimelineUseCase,
    private val contextRepo: ISelectedContextRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<EffectivenessTimelineUiState>(EffectivenessTimelineUiState.Loading)
    val uiState: StateFlow<EffectivenessTimelineUiState> = _uiState.asStateFlow()

    private val _selectedDay = MutableStateFlow<DailyEffectiveness?>(null)
    val selectedDay: StateFlow<DailyEffectiveness?> = _selectedDay.asStateFlow()

    private var observationJob: Job? = null

    init {
        observeDateRange()
    }

    private fun observeDateRange() {
        observationJob?.cancel()
        observationJob = viewModelScope.launch {
            contextRepo.selectedContext.collectLatest { context ->
                _selectedDay.value = null
                val range = context.dateRange
                
                if (!range.isComplete) {
                    _uiState.value = EffectivenessTimelineUiState.Success(emptyList())
                    return@collectLatest
                }

                val targetUid = when (val p = context.activePerson) {
                    is PersonTarget.Self -> null
                    is PersonTarget.LinkedChild -> p.uid
                    is PersonTarget.ManagedDependent -> p.id
                }
                
                _uiState.value = EffectivenessTimelineUiState.Loading
                
                val result = getEffectivenessTimelineUseCase(
                    startDate = range.startIso!!,
                    endDate = range.endIso!!,
                    targetUid = targetUid,
                    station = context.station
                )
                
                _uiState.value = when (result) {
                    is Result.Success -> EffectivenessTimelineUiState.Success(result.data)
                    is Result.Error -> EffectivenessTimelineUiState.Error(result.message)
                    is Result.Loading -> EffectivenessTimelineUiState.Loading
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
}
