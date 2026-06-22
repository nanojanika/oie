package ee.nano.ui.forecast

import ee.nano.domain.enum.OieForecastRiskLevel
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.model.OieForecastSpecies
import ee.nano.domain.repository.IOieForecastRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OieForecastViewModelTest {

    @Test
    fun `loadLatestForecast emits content for valid snapshot`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(snapshot = forecastSnapshot()),
            nowIsoUtc = { "2026-06-21T09:00:00Z" }
        )

        viewModel.loadLatestForecast()

        val state = viewModel.uiState.value
        assertTrue(state is OieForecastUiState.Content)
        assertEquals("2026-06-21", (state as OieForecastUiState.Content).selectedDay.date)
    }

    @Test
    fun `loadLatestForecast emits unavailable when no snapshot exists`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(snapshot = null),
            nowIsoUtc = { "2026-06-21T09:00:00Z" }
        )

        viewModel.loadLatestForecast()

        assertTrue(viewModel.uiState.value is OieForecastUiState.Unavailable)
    }

    @Test
    fun `stale forecast beyond display window emits unavailable`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    isStale = true,
                    dayValidTo = "2026-06-21T00:00:00Z"
                )
            ),
            nowIsoUtc = { "2026-06-22T00:00:00Z" }
        )

        viewModel.loadLatestForecast()

        val state = viewModel.uiState.value
        assertTrue(state is OieForecastUiState.Unavailable)
        assertEquals("forecast.unavailable.stale_expired", (state as OieForecastUiState.Unavailable).reasonKey)
    }

    @Test
    fun `hard expired forecast emits unavailable even when forecast window remains`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    hardExpiresAt = "2026-06-23T09:00:00Z",
                    dayValidTo = "2026-06-25T00:00:00Z"
                )
            ),
            nowIsoUtc = { "2026-06-23T10:00:00Z" }
        )

        viewModel.loadLatestForecast()

        val state = viewModel.uiState.value
        assertTrue(state is OieForecastUiState.Unavailable)
        assertEquals("forecast.unavailable.stale_expired", (state as OieForecastUiState.Unavailable).reasonKey)
    }

    @Test
    fun `repository failure emits forecast error`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(error = IllegalStateException("boom")),
            nowIsoUtc = { "2026-06-21T09:00:00Z" }
        )

        viewModel.loadLatestForecast()

        assertTrue(viewModel.uiState.value is OieForecastUiState.Error)
    }

    @Test
    fun `forecast load calls forecast repository only`() = runBlocking {
        val repository = FakeForecastRepository(snapshot = forecastSnapshot())
        val viewModel = OieForecastViewModel(
            repository = repository,
            nowIsoUtc = { "2026-06-21T09:00:00Z" }
        )

        viewModel.loadLatestForecast()

        assertEquals(1, repository.calls)
        assertTrue(viewModel.uiState.value is OieForecastUiState.Content)
    }

    private class FakeForecastRepository(
        private val snapshot: OieForecastSnapshot? = null,
        private val error: Exception? = null
    ) : IOieForecastRepository {
        var calls: Int = 0
            private set

        override suspend fun getLatestForecast(locationId: String): OieForecastSnapshot? {
            calls += 1
            error?.let { throw it }
            return snapshot
        }
    }

    private fun forecastSnapshot(
        isStale: Boolean = false,
        dayValidTo: String = "2026-06-22T00:00:00Z",
        hardExpiresAt: String = "2026-06-23T08:00:00Z"
    ): OieForecastSnapshot = OieForecastSnapshot(
        locationId = "tallinn",
        locationName = "Tallinn",
        source = "Open-Meteo/CAMS",
        modelRunAt = "2026-06-21T08:00:00Z",
        generatedAt = "2026-06-21T08:00:00Z",
        updatedAt = "2026-06-21T08:00:00Z",
        expectedNextUpdateAt = "2026-06-22T08:00:00Z",
        staleAfter = "2026-06-22T14:00:00Z",
        hardExpiresAt = hardExpiresAt,
        validFrom = "2026-06-21T00:00:00Z",
        validTo = "2026-06-23T00:00:00Z",
        isStale = isStale,
        staleReason = if (isStale) "SOURCE_DELAYED" else null,
        aggregationMethod = "daily_max",
        thresholdVersion = "oie-oie-severity-2026-06",
        disclaimerEt = null,
        disclaimerEn = null,
        days = listOf(
            OieForecastDay(
                date = "2026-06-21",
                validFrom = "2026-06-21T00:00:00Z",
                validTo = dayValidTo,
                species = listOf(
                    OieForecastSpecies(
                        speciesKey = "BIRCH",
                        labelEt = "Kask",
                        labelEn = "Birch",
                        value = 42.0,
                        unit = "grains/m3",
                        riskLevel = OieForecastRiskLevel.HIGH,
                        trend = null,
                        quality = "MODEL_FORECAST",
                        isAvailable = true,
                        visibility = "visible",
                        forecastLabel = "prognoositud",
                        sourceVariable = "birch_oie",
                        unavailableReason = null
                    )
                )
            )
        )
    )
}
