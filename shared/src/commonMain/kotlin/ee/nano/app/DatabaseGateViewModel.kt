package ee.nano.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.domain.repository.IDiaryDatabaseOpener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class DatabaseGateViewModel(opener: IDiaryDatabaseOpener) : ViewModel() {
    private val _state = MutableStateFlow<DatabaseGateState>(DatabaseGateState.Checking)
    val state: StateFlow<DatabaseGateState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            _state.value = opener.open()?.let { DatabaseGateState.Failed(it) } ?: DatabaseGateState.Open
        }
    }
}

