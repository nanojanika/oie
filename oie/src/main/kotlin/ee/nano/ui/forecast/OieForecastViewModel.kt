package ee.nano.ui.forecast

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.repository.IOieForecastRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

sealed interface OieForecastUiState {
    data object Loading : OieForecastUiState
    data class Content(
        val snapshot: OieForecastSnapshot,
        val selectedDay: OieForecastDay
    ) : OieForecastUiState
    data class Unavailable(val reasonKey: String = "forecast.unavailable.no_data") : OieForecastUiState
    data class Error(val messageKey: String = "forecast.error.generic") : OieForecastUiState
}

class OieForecastViewModel(
    private val repository: IOieForecastRepository,
    private val nowIsoUtc: () -> String = ::currentIsoUtc
) : ViewModel() {
    private val _uiState = MutableStateFlow<OieForecastUiState>(OieForecastUiState.Loading)
    val uiState: StateFlow<OieForecastUiState> = _uiState.asStateFlow()

    fun retryForecastRead() {
        viewModelScope.launch {
            loadLatestForecast()
        }
    }

    suspend fun loadLatestForecast(
        locationId: String = OieForecastLocation.TALLINN.locationId
    ) {
        _uiState.value = OieForecastUiState.Loading
        try {
            val snapshot = repository.getLatestForecast(locationId)
            _uiState.value = snapshot.toUiState()
        } catch (_: Exception) {
            _uiState.value = OieForecastUiState.Error()
        }
    }

    private fun OieForecastSnapshot?.toUiState(): OieForecastUiState {
        val snapshot = this ?: return OieForecastUiState.Unavailable()
        val selectedDay = snapshot.days.firstOrNull()
            ?: return OieForecastUiState.Unavailable("forecast.unavailable.no_day")
        val now = nowIsoUtc()
        if (snapshot.hardExpiresAt != null && snapshot.hardExpiresAt <= now) {
            return OieForecastUiState.Unavailable("forecast.unavailable.stale_expired")
        }
        val displayWindowEnd = selectedDay.validTo ?: snapshot.validTo
        if (snapshot.isStale && displayWindowEnd != null && displayWindowEnd <= now) {
            return OieForecastUiState.Unavailable("forecast.unavailable.stale_expired")
        }
        return OieForecastUiState.Content(snapshot, selectedDay)
    }
}

private fun currentIsoUtc(): String =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date())
