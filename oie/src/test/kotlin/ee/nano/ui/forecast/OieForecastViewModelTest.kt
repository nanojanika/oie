package ee.nano.ui.forecast

import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.enum.OieForecastRiskLevel
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.model.OieForecastSpecies
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.model.UserProfile
import ee.nano.util.AppLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OieForecastViewModelTest {

    @Test
    fun `loadLatestForecast emits content for valid snapshot`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(snapshot = forecastSnapshot()),
            profileRepository = FakeProfileRepository(OieStation.TARTU),
            nowIsoUtc = { "2026-06-21T09:00:00Z" }
        )

        viewModel.loadLatestForecast()

        val state = viewModel.uiState.value
        assertTrue(state is OieForecastUiState.Content)
        state as OieForecastUiState.Content
        assertEquals(OieForecastLocation.TARTU, state.selectedLocation)
        assertEquals("2026-06-21", state.selectedDay.date)
        assertEquals(listOf("ALDER", "HAZEL", "GRASS", "MUGWORT"), state.partialSpeciesKeys)
    }

    @Test
    fun `loadLatestForecast emits unavailable when no snapshot exists`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(snapshot = null),
            profileRepository = FakeProfileRepository(),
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
            profileRepository = FakeProfileRepository(),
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
            profileRepository = FakeProfileRepository(),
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
            profileRepository = FakeProfileRepository(),
            nowIsoUtc = { "2026-06-21T09:00:00Z" }
        )

        viewModel.loadLatestForecast()

        assertTrue(viewModel.uiState.value is OieForecastUiState.Error)
    }

    @Test
    fun `forecast load calls forecast repository only`() = runBlocking {
        val repository = FakeForecastRepository(snapshot = forecastSnapshot())
        val profileRepository = FakeProfileRepository()
        val viewModel = OieForecastViewModel(
            repository = repository,
            profileRepository = profileRepository,
            nowIsoUtc = { "2026-06-21T09:00:00Z" }
        )

        viewModel.loadLatestForecast()

        assertEquals(1, repository.calls)
        assertEquals(0, profileRepository.stationWrites)
        assertTrue(viewModel.uiState.value is OieForecastUiState.Content)
    }

    @Test
    fun `forecast location and day changes do not write measured station preferences`() = runBlocking {
        val profileRepository = FakeProfileRepository(OieStation.TALLINN)
        val repository = FakeForecastRepository(
            snapshotsByLocation = mapOf(
                "tallinn" to forecastSnapshot(locationId = "tallinn", locationName = "Tallinn"),
                "tartu" to forecastSnapshot(
                    locationId = "tartu",
                    locationName = "Tartu",
                    days = listOf(forecastDay("2026-06-21"), forecastDay("2026-06-22"))
                )
            )
        )
        val viewModel = OieForecastViewModel(
            repository = repository,
            profileRepository = profileRepository,
            nowIsoUtc = { "2026-06-21T09:00:00Z" }
        )

        viewModel.loadLatestForecast()
        viewModel.loadLatestForecast(OieForecastLocation.TARTU.locationId)
        viewModel.selectDay("2026-06-22")

        assertEquals(listOf("tallinn", "tartu"), repository.requestedLocationIds)
        assertEquals(0, profileRepository.stationWrites)
        assertEquals(OieStation.TALLINN, profileRepository.getSelectedStation())
    }

    @Test
    fun `stale forecast inside display window remains content with stale metadata`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    isStale = true,
                    dayValidTo = "2026-06-22T00:00:00Z"
                )
            ),
            profileRepository = FakeProfileRepository(),
            nowIsoUtc = { "2026-06-21T09:00:00Z" }
        )

        viewModel.loadLatestForecast()

        val state = viewModel.uiState.value
        assertTrue(state is OieForecastUiState.Content)
        assertEquals(true, (state as OieForecastUiState.Content).snapshot.isStale)
    }

    @Test
    fun `loadLatestForecast reads canonical forecast location id`() = runBlocking {
        val repository = FakeForecastRepository(
            snapshotsByLocation = mapOf(
                "tallinn" to forecastSnapshot(locationId = "tallinn", locationName = "Tallinn"),
                "parnu" to forecastSnapshot(locationId = "parnu", locationName = "Pärnu")
            )
        )
        val viewModel = OieForecastViewModel(
            repository = repository,
            profileRepository = FakeProfileRepository(OieStation.TALLINN),
            nowIsoUtc = { "2026-06-21T09:00:00Z" }
        )

        viewModel.loadLatestForecast()
        viewModel.loadLatestForecast(OieForecastLocation.PARNU.locationId)

        assertEquals(listOf("tallinn", "parnu"), repository.requestedLocationIds)
        assertEquals(OieForecastLocation.PARNU, (viewModel.uiState.value as OieForecastUiState.Content).selectedLocation)
    }

    @Test
    fun `selectable days are sorted capped at five and expired days are excluded`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    days = listOf(
                        forecastDay("2026-06-27"),
                        forecastDay("2026-06-21", validTo = "2026-06-21T00:00:00Z"),
                        forecastDay("2026-06-22"),
                        forecastDay("2026-06-23"),
                        forecastDay("2026-06-24"),
                        forecastDay("2026-06-25"),
                        forecastDay("2026-06-26")
                    )
                )
            ),
            profileRepository = FakeProfileRepository(),
            nowIsoUtc = { "2026-06-21T09:00:00Z" }
        )

        viewModel.loadLatestForecast()

        val state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(
            listOf("2026-06-22", "2026-06-23", "2026-06-24", "2026-06-25", "2026-06-26"),
            state.selectableDays.map { it.date }
        )
    }

    @Test
    fun `selectDay updates species rows while preserving location`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    days = listOf(
                        forecastDay("2026-06-21", birchValue = 12.0),
                        forecastDay("2026-06-22", birchValue = 65.0)
                    )
                )
            ),
            profileRepository = FakeProfileRepository(OieStation.JOHVI),
            nowIsoUtc = { "2026-06-21T09:00:00Z" }
        )

        viewModel.loadLatestForecast()
        viewModel.selectDay("2026-06-22")

        val state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(OieForecastLocation.JOHVI, state.selectedLocation)
        assertEquals("2026-06-22", state.selectedDay.date)
        assertEquals(OieForecastRiskLevel.HIGH, state.selectedDay.species.first { it.speciesKey == "BIRCH" }.riskLevel)
    }

    @Test
    fun `species detail open close preserves selected location and day`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(snapshot = forecastSnapshot()),
            profileRepository = FakeProfileRepository(OieStation.KURESSAARE),
            nowIsoUtc = { "2026-06-21T09:00:00Z" }
        )

        viewModel.loadLatestForecast()
        viewModel.openSpeciesDetail("BIRCH")
        var state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals("BIRCH", state.selectedSpeciesDetail?.speciesKey)
        assertEquals(OieForecastLocation.KURESSAARE, state.selectedLocation)
        assertEquals("2026-06-21", state.selectedDay.date)

        viewModel.closeSpeciesDetail()
        state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(null, state.selectedSpeciesDetail)
        assertEquals(OieForecastLocation.KURESSAARE, state.selectedLocation)
        assertEquals("2026-06-21", state.selectedDay.date)
    }

    @Test
    fun `setDateRange filters selectable days`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    days = listOf(
                        forecastDay("2026-06-21"),
                        forecastDay("2026-06-22"),
                        forecastDay("2026-06-23")
                    )
                )
            ),
            profileRepository = FakeProfileRepository(),
            nowIsoUtc = { "2026-06-21T09:00:00Z" }
        )

        viewModel.loadLatestForecast()
        var state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(3, state.selectableDays.size)

        viewModel.setDateRange("2026-06-22", "2026-06-22")
        state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(1, state.selectableDays.size)
        assertEquals("2026-06-22", state.selectableDays.first().date)
    }

    @Test
    fun `selectable days are filtered by last measured date`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    dayValidTo = "2026-07-10T00:00:00Z",
                    days = listOf(
                        forecastDay("2026-07-02"),
                        forecastDay("2026-07-03"),
                        forecastDay("2026-07-04"),
                        forecastDay("2026-07-05")
                    )
                ).copy(validTo = "2026-07-10T00:00:00Z", hardExpiresAt = "2026-07-10T00:00:00Z")
            ),
            profileRepository = FakeProfileRepository(),
            nowIsoUtc = { "2026-07-01T09:00:00Z" }
        )

        viewModel.loadLatestForecast()
        var state = viewModel.uiState.value
        assertTrue("Expected Content state but got $state", state is OieForecastUiState.Content)
        state as OieForecastUiState.Content
        assertEquals(listOf("2026-07-02", "2026-07-03", "2026-07-04", "2026-07-05"), state.selectableDays.map { it.date })

        viewModel.setLastMeasuredDate("2026-07-03")
        state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(listOf("2026-07-04", "2026-07-05"), state.selectableDays.map { it.date })
    }

    @Test
    fun `forecast latest measurements keep the full measured timestamp`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    days = listOf(
                        forecastDay("2026-07-03"),
                        forecastDay("2026-07-04")
                    ),
                    dayValidTo = "2026-07-05T00:00:00Z",
                    hardExpiresAt = "2026-07-06T00:00:00Z"
                )
            ),
            profileRepository = FakeProfileRepository(OieStation.TALLINN),
            nowIsoUtc = { "2026-07-03T09:00:00Z" }
        )

        viewModel.loadLatestForecast()
        viewModel.setLastMeasuredDate("2026-07-02 01:00:00")

        val state = viewModel.uiState.value as OieForecastUiState.Content
        val birch = state.latestMeasurements["BIRCH"] ?: error("Expected birch measurement")

        assertEquals("2026-07-02 01:00:00", birch.measured)
        assertTrue(birch.isForecast)
    }

    private class FakeForecastRepository(
        private val snapshot: OieForecastSnapshot? = null,
        private val error: Exception? = null,
        private val snapshotsByLocation: Map<String, OieForecastSnapshot?> = emptyMap()
    ) : IOieForecastRepository {
        var calls: Int = 0
            private set
        val requestedLocationIds = mutableListOf<String>()

        override suspend fun getLatestForecast(locationId: String): OieForecastSnapshot? {
            calls += 1
            requestedLocationIds += locationId
            error?.let { throw it }
            return if (snapshotsByLocation.isEmpty()) snapshot else snapshotsByLocation[locationId]
        }
    }

    private class FakeProfileRepository(
        private val station: OieStation = OieStation.TALLINN
    ) : IUserProfileRepository {
        var stationWrites: Int = 0
            private set

        override fun get(): UserProfile = UserProfile(selectedStation = station.id)
        override fun save(profile: UserProfile) = Unit
        override fun getLanguage(): AppLanguage = AppLanguage.ET
        override fun setLanguage(lang: AppLanguage) = Unit
        override fun getSelectedStation(): OieStation = station
        override fun setSelectedStation(stationId: Int) {
            stationWrites += 1
        }
        override fun isSetupComplete(): Boolean = true
        override fun isGuestSession(): Boolean = false
        override fun setFirebaseUid(uid: String) = Unit
        override fun backupForGuestSession() = Unit
        override fun restoreFromBackup() = Unit
    }

    private fun forecastSnapshot(
        locationId: String = "tallinn",
        locationName: String = "Tallinn",
        isStale: Boolean = false,
        dayValidTo: String = "2026-06-22T00:00:00Z",
        hardExpiresAt: String = "2026-06-23T08:00:00Z",
        days: List<OieForecastDay> = listOf(forecastDay("2026-06-21", validTo = dayValidTo))
    ): OieForecastSnapshot = OieForecastSnapshot(
        locationId = locationId,
        locationName = locationName,
        source = "Open-Meteo/CAMS",
        runId = "forecast-20260621T0900",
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
        coverageStatus = "partial",
        partial = true,
        speciesDispositions = mapOf("BIRCH" to "available", "HAZEL" to "unavailable"),
        missingSpecies = listOf("HAZEL"),
        failedSpecies = emptyList(),
        failedLocations = emptyList(),
        days = days
    )

    private fun forecastDay(
        date: String,
        validTo: String = "${date}T23:59:59Z",
        birchValue: Double = 42.0
    ): OieForecastDay = OieForecastDay(
        date = date,
        validFrom = "${date}T00:00:00Z",
        validTo = validTo,
        species = listOf(
            OieForecastSpecies(
                speciesKey = "BIRCH",
                labelEt = "Kask",
                labelEn = "Birch",
                value = birchValue,
                unit = "grains/m3",
                riskLevel = OieForecastRiskLevel.fromConcentration(birchValue),
                trend = null,
                quality = "MODEL_FORECAST",
                isAvailable = true,
                disposition = "available",
                visibility = "visible",
                forecastLabel = "prognoositud",
                unavailableReason = null
            ),
            OieForecastSpecies(
                speciesKey = "HAZEL",
                labelEt = "Sarapuu",
                labelEn = "Hazel",
                value = null,
                unit = null,
                riskLevel = OieForecastRiskLevel.UNKNOWN,
                trend = null,
                quality = "UNKNOWN",
                isAvailable = false,
                disposition = "unavailable",
                visibility = "visible",
                forecastLabel = "prognoositud",
                unavailableReason = "source_variable_not_supported"
            )
        )
    )
}
