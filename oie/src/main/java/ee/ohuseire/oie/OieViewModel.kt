package ee.ohuseire.oie

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

sealed class OieUiState {
    object Loading : OieUiState()
    data class Success(val measurements: List<OieMeasurement>) : OieUiState()
    data class Error(val message: String) : OieUiState()
}

class OieViewModel : ViewModel() {
    private val repository = OieRepository()
    
    private val _uiState = MutableStateFlow<OieUiState>(OieUiState.Loading)
    val uiState: StateFlow<OieUiState> = _uiState

    init {
        fetchOieData()
    }

    fun fetchOieData() {
        viewModelScope.launch {
            _uiState.value = OieUiState.Loading
            try {
                val range = "01.05.2024,31.05.2024"
                val data = repository.getOieData("04.05.2026,28.05.2026")
                _uiState.value = OieUiState.Success(data)
            } catch (e: Exception) {
                _uiState.value = OieUiState.Error(e.localizedMessage ?: "Unknown error")
            }
        }
    }
}
