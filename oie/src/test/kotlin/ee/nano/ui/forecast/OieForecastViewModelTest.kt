package ee.nano.ui.forecast

import ee.nano.domain.enum.ActiveTab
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
import ee.nano.util.DateUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OieForecastViewModelTest {

    @Test
    fun `loadLatestForecast emits content for valid snapshot`() = runBlocking {
        val today = DateUtils.today()
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(snapshot = forecastSnapshot(date = today)),
            profileRepository = FakeProfileRepository(OieStation.TARTU)
        )

        viewModel.loadLatestForecast()

        val state = viewModel.uiState.value
        assertTrue(state is OieForecastUiState.Content)
        state as OieForecastUiState.Content
        assertEquals(OieForecastLocation.TARTU, state.selectedLocation)
        assertEquals(today, state.selectedDay.date)
        assertEquals(listOf("ALDER", "GRASS", "MUGWORT"), state.partialSpeciesKeys)
        assertFalse(state.selectedDay.species.any { it.speciesKey in setOf("HAZEL", "ALTERNARIA", "JUNIPER", "GOOSEFOOT") })
    }

    @Test
    fun `loadLatestForecast emits unavailable when no snapshot exists`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(snapshot = null),
            profileRepository = FakeProfileRepository()
        )

        viewModel.loadLatestForecast()

        assertTrue(viewModel.uiState.value is OieForecastUiState.Unavailable)
    }

    @Test
    fun `stale forecast remains content when days are available`() = runBlocking {
        val today = DateUtils.today()
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    date = today,
                    isStale = true,
                    dayValidTo = "${today}T00:00:00Z"
                )
            ),
            profileRepository = FakeProfileRepository()
        )

        viewModel.loadLatestForecast()

        val state = viewModel.uiState.value
        assertTrue(state is OieForecastUiState.Content)
    }

    @Test
    fun `hard expired forecast still emits content if days available`() = runBlocking {
        val today = DateUtils.today()
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    date = today,
                    hardExpiresAt = DateUtils.addDays(today, 13) + "T09:00:00Z",
                    dayValidTo = DateUtils.addDays(today, 15) + "T00:00:00Z"
                )
            ),
            profileRepository = FakeProfileRepository()
        )

        viewModel.loadLatestForecast()

        val state = viewModel.uiState.value
        assertTrue(state is OieForecastUiState.Content)
    }

    @Test
    fun `repository failure emits forecast error`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(error = IllegalStateException("boom")),
            profileRepository = FakeProfileRepository()
        )

        viewModel.loadLatestForecast()

        assertTrue(viewModel.uiState.value is OieForecastUiState.Error)
    }

    @Test
    fun `forecast load calls forecast repository only`() = runBlocking {
        val today = DateUtils.today()
        val repository = FakeForecastRepository(snapshot = forecastSnapshot(date = today))
        val profileRepository = FakeProfileRepository()
        val viewModel = OieForecastViewModel(
            repository = repository,
            profileRepository = profileRepository
        )

        viewModel.loadLatestForecast()

        assertEquals(1, repository.calls)
        assertEquals(0, profileRepository.stationWrites)
        assertTrue(viewModel.uiState.value is OieForecastUiState.Content)
    }

    @Test
    fun `forecast location and day changes do not write measured station preferences`() = runBlocking {
        val today = DateUtils.today()
        val tomorrow = DateUtils.addDays(today, 1)
        val profileRepository = FakeProfileRepository(OieStation.TALLINN)
        val repository = FakeForecastRepository(
            snapshotsByLocation = mapOf(
                "tallinn" to forecastSnapshot(date = today, locationId = "tallinn", locationName = "Tallinn"),
                "tartu" to forecastSnapshot(
                    locationId = "tartu",
                    locationName = "Tartu",
                    days = listOf(forecastDay(today), forecastDay(tomorrow))
                )
            )
        )
        val viewModel = OieForecastViewModel(
            repository = repository,
            profileRepository = profileRepository
        )

        viewModel.loadLatestForecast()
        viewModel.loadLatestForecast(OieForecastLocation.TARTU.locationId)
        viewModel.selectDay(tomorrow)

        assertEquals(listOf("tallinn", "tartu"), repository.requestedLocationIds)
        assertEquals(0, profileRepository.stationWrites)
        assertEquals(OieStation.TALLINN, profileRepository.getSelectedStation())
    }

    @Test
    fun `stale forecast inside display window remains content with stale metadata`() = runBlocking {
        val today = DateUtils.today()
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    date = today,
                    isStale = true,
                    dayValidTo = "${today}T00:00:00Z"
                )
            ),
            profileRepository = FakeProfileRepository()
        )

        viewModel.loadLatestForecast()

        val state = viewModel.uiState.value
        assertTrue(state is OieForecastUiState.Content)
        assertEquals(true, (state as OieForecastUiState.Content).snapshot.isStale)
    }

    @Test
    fun `loadLatestForecast reads canonical forecast location id`() = runBlocking {
        val today = DateUtils.today()
        val repository = FakeForecastRepository(
            snapshotsByLocation = mapOf(
                "tallinn" to forecastSnapshot(date = today, locationId = "tallinn", locationName = "Tallinn"),
                "parnu" to forecastSnapshot(date = today, locationId = "parnu", locationName = "Pärnu")
            )
        )
        val viewModel = OieForecastViewModel(
            repository = repository,
            profileRepository = FakeProfileRepository(OieStation.TALLINN)
        )

        viewModel.loadLatestForecast()
        viewModel.loadLatestForecast(OieForecastLocation.PARNU.locationId)

        assertEquals(listOf("tallinn", "parnu"), repository.requestedLocationIds)
        assertEquals(OieForecastLocation.PARNU, (viewModel.uiState.value as OieForecastUiState.Content).selectedLocation)
    }

    @Test
    fun `selectable days include eight past days but exclude older days`() = runBlocking {
        val today = DateUtils.today()
        val yesterday = DateUtils.addDays(today, -1)
        val eightDaysAgo = DateUtils.addDays(today, -8)
        val nineDaysAgo = DateUtils.addDays(today, -9)
        val tomorrow = DateUtils.addDays(today, 1)
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    days = listOf(
                        forecastDay(tomorrow),
                        forecastDay(yesterday),
                        forecastDay(eightDaysAgo),
                        forecastDay(nineDaysAgo),
                        forecastDay(today)
                    )
                )
            ),
            profileRepository = FakeProfileRepository()
        )

        viewModel.loadLatestForecast()

        val state = viewModel.uiState.value as OieForecastUiState.Content
        val dates = state.selectableDays.map { it.date }
        assertTrue("Yesterday should be included", yesterday in dates)
        assertTrue("Eight days ago should be included", eightDaysAgo in dates)
        assertFalse("Nine days ago should be excluded", nineDaysAgo in dates)
        assertEquals(listOf(eightDaysAgo, yesterday, today, tomorrow), dates)
    }

    @Test
    fun `selectable days include full fifteen day forecast horizon`() = runBlocking {
        val today = DateUtils.today()
        val forecastDates = (0..15).map { offset ->
            DateUtils.addDays(today, offset)
        }
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(days = forecastDates.map(::forecastDay))
            ),
            profileRepository = FakeProfileRepository()
        )

        viewModel.loadLatestForecast()

        val state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(15, state.selectableDays.size)
        assertEquals(forecastDates.take(15), state.selectableDays.map { it.date })
    }

    @Test
    fun `forecast days start after latest measured date for mainland stations`() = runBlocking {
        val measuredDate = "2026-07-09"
        val firstForecastDate = "2026-07-10"
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    days = listOf(
                        forecastDay("2026-07-09"),
                        forecastDay(firstForecastDate),
                        forecastDay("2026-07-11"),
                        forecastDay("2026-07-12")
                    )
                )
            ),
            profileRepository = FakeProfileRepository(OieStation.TALLINN)
        )

        viewModel.setLastMeasuredDate(measuredDate)
        viewModel.loadLatestForecast()

        val state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(OieForecastLocation.TALLINN, state.selectedLocation)
        assertEquals(firstForecastDate, state.selectableDays.first().date)
        assertEquals(firstForecastDate, state.selectedDay.date)
        assertFalse(state.selectableDays.map { it.date }.contains(measuredDate))
    }

    @Test
    fun `kuressaare forecast starts on day after later measured data`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    locationId = "kuressaare",
                    locationName = "Kuressaare",
                    days = listOf(
                        forecastDay("2026-07-11"),
                        forecastDay("2026-07-12"),
                        forecastDay("2026-07-13")
                    )
                )
            ),
            profileRepository = FakeProfileRepository(OieStation.KURESSAARE)
        )

        viewModel.setLastMeasuredDate("2026-07-11")
        viewModel.loadLatestForecast()

        val state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(OieForecastLocation.KURESSAARE, state.selectedLocation)
        assertEquals(listOf("2026-07-12", "2026-07-13"), state.selectableDays.map { it.date })
        assertEquals("2026-07-12", state.selectedDay.date)
    }

    @Test
    fun `late latest measured date propagation remaps existing forecast content`() = runBlocking {
        val today = DateUtils.today()
        val tomorrow = DateUtils.addDays(today, 1)
        val dayAfter = DateUtils.addDays(today, 2)
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    days = listOf(
                        forecastDay(today),
                        forecastDay(tomorrow),
                        forecastDay(dayAfter)
                    )
                )
            ),
            profileRepository = FakeProfileRepository(OieStation.TARTU)
        )

        viewModel.loadLatestForecast()
        var state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(today, state.selectableDays.first().date)

        viewModel.setLastMeasuredDate(today)

        state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(listOf(tomorrow, dayAfter), state.selectableDays.map { it.date })
        assertEquals(tomorrow, state.selectedDay.date)
    }

    @Test
    fun `latest measured date update clears previously selected later forecast day`() = runBlocking {
        val today = DateUtils.today()
        val measuredDate = DateUtils.addDays(today, -1)
        val firstForecastDate = today
        val laterForecastDate = DateUtils.addDays(today, 2)
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    days = listOf(
                        forecastDay(firstForecastDate),
                        forecastDay(DateUtils.addDays(today, 1)),
                        forecastDay(laterForecastDate)
                    )
                )
            ),
            profileRepository = FakeProfileRepository(OieStation.TARTU)
        )

        viewModel.loadLatestForecast()
        viewModel.selectDay(laterForecastDate)
        viewModel.setLastMeasuredDate(measuredDate)

        val state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(firstForecastDate, state.selectableDays.first().date)
        assertEquals(firstForecastDate, state.selectedDay.date)
    }

    @Test
    fun `location switch clears previous station measured boundary`() = runBlocking {
        val today = DateUtils.today()
        val yesterday = DateUtils.addDays(today, -1)
        val tomorrow = DateUtils.addDays(today, 1)
        val repository = FakeForecastRepository(
            snapshotsByLocation = mapOf(
                "tallinn" to forecastSnapshot(
                    locationId = "tallinn",
                    locationName = "Tallinn",
                    days = listOf(
                        forecastDay(yesterday),
                        forecastDay(today),
                        forecastDay(tomorrow)
                    )
                ),
                "parnu" to forecastSnapshot(
                    locationId = "parnu",
                    locationName = "Pärnu",
                    days = listOf(
                        forecastDay(yesterday),
                        forecastDay(today),
                        forecastDay(tomorrow)
                    )
                )
            )
        )
        val viewModel = OieForecastViewModel(
            repository = repository,
            profileRepository = FakeProfileRepository(OieStation.TALLINN)
        )

        viewModel.setLastMeasuredDate(today)
        viewModel.loadLatestForecast()
        var state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(listOf(tomorrow), state.selectableDays.map { it.date })

        viewModel.loadLatestForecast(OieForecastLocation.PARNU.locationId)

        state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(OieForecastLocation.PARNU, state.selectedLocation)
        assertEquals(listOf(yesterday, today, tomorrow), state.selectableDays.map { it.date })
    }

    @Test
    fun `trend rows use forecast horizon peaks and sort zero or unavailable species last`() = runBlocking {
        val today = DateUtils.today()
        val tomorrow = DateUtils.addDays(today, 1)
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    days = listOf(
                        forecastDay(
                            today,
                            alderValue = 5.0,
                            birchValue = 9.0,
                            grassValue = 0.0,
                            mugwortValue = null
                        ),
                        forecastDay(
                            tomorrow,
                            alderValue = 16.0,
                            birchValue = 7.0,
                            grassValue = 0.0,
                            mugwortValue = null
                        )
                    )
                )
            ),
            profileRepository = FakeProfileRepository()
        )

        viewModel.loadLatestForecast()

        val state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(listOf("ALDER", "BIRCH", "GRASS", "MUGWORT"), state.sortedSpeciesKeys)
        assertEquals("16.0", state.latestMeasurements["ALDER"]?.value)
        assertEquals("9.0", state.latestMeasurements["BIRCH"]?.value)
        assertEquals("0.0", state.latestMeasurements["GRASS"]?.value)
        assertEquals("0.0", state.latestMeasurements["MUGWORT"]?.value)
        assertEquals(2, state.stats["ALDER"]?.dataPoints?.size)
        assertEquals(0, state.stats["MUGWORT"]?.dataPoints?.size)
    }

    @Test
    fun `setLastMeasuredDate updates forecast trend measurement timestamps`() = runBlocking {
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(snapshot = forecastSnapshot(date = DateUtils.today())),
            profileRepository = FakeProfileRepository(OieStation.TARTU)
        )

        viewModel.loadLatestForecast()
        viewModel.setLastMeasuredDate("2026-07-08 01:00:00")

        val state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals("2026-07-08 01:00:00", state.latestMeasurements["BIRCH"]?.measured)
        assertEquals(OieForecastLocation.TARTU.mappedStationId, state.latestMeasurements["BIRCH"]?.station)
    }

    @Test
    fun `selectDay updates species rows while preserving location`() = runBlocking {
        val today = DateUtils.today()
        val tomorrow = DateUtils.addDays(today, 1)
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    days = listOf(
                        forecastDay(today, birchValue = 12.0),
                        forecastDay(tomorrow, birchValue = 65.0)
                    )
                )
            ),
            profileRepository = FakeProfileRepository(OieStation.JOHVI)
        )

        viewModel.loadLatestForecast()
        viewModel.selectDay(tomorrow)

        val state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(OieForecastLocation.JOHVI, state.selectedLocation)
        assertEquals(tomorrow, state.selectedDay.date)
        assertEquals(OieForecastRiskLevel.HIGH, state.selectedDay.species.first { it.speciesKey == "BIRCH" }.riskLevel)
        assertEquals("65.0", state.latestMeasurements["BIRCH"]?.value)
    }

    @Test
    fun `species detail open close preserves selected location and day`() = runBlocking {
        val today = DateUtils.today()
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(snapshot = forecastSnapshot(date = today)),
            profileRepository = FakeProfileRepository(OieStation.KURESSAARE)
        )

        viewModel.loadLatestForecast()
        viewModel.openSpeciesDetail("BIRCH")
        var state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals("BIRCH", state.selectedSpeciesDetail?.speciesKey)
        assertEquals(OieForecastLocation.KURESSAARE, state.selectedLocation)
        assertEquals(today, state.selectedDay.date)

        viewModel.closeSpeciesDetail()
        state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(null, state.selectedSpeciesDetail)
        assertEquals(OieForecastLocation.KURESSAARE, state.selectedLocation)
        assertEquals(today, state.selectedDay.date)
    }

    @Test
    fun `setDateRange is ignored if it would filter out all days`() = runBlocking {
        val today = DateUtils.today()
        val tomorrow = DateUtils.addDays(today, 1)
        val dayAfter = DateUtils.addDays(today, 2)
        val viewModel = OieForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    days = listOf(
                        forecastDay(today),
                        forecastDay(tomorrow),
                        forecastDay(dayAfter)
                    )
                )
            ),
            profileRepository = FakeProfileRepository()
        )

        viewModel.loadLatestForecast()
        var state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(3, state.selectableDays.size)

        viewModel.setDateRange(tomorrow, tomorrow)
        state = viewModel.uiState.value as OieForecastUiState.Content
        assertEquals(3, state.selectableDays.size) 
    }


    @Test
    fun `a forecast run covering a past date still renders the forecast value`() = runBlocking {
        val yesterday = DateUtils.daysAgo(1)
        val today = DateUtils.today()
        val repository = FakeForecastRepository(
            snapshot = forecastSnapshot(
                date = yesterday,
                days = listOf(
                    forecastDay(yesterday, birchValue = 11.0),
                    forecastDay(today, birchValue = 22.0)
                )
            )
        )
        val viewModel = OieForecastViewModel(
            repository = repository,
            profileRepository = FakeProfileRepository()
        )

        viewModel.loadLatestForecast()

        val state = viewModel.uiState.value
        assertTrue(state is OieForecastUiState.Content)
        state as OieForecastUiState.Content

        val pastDay = state.selectableDays.firstOrNull { it.date == yesterday }
        assertTrue("the past forecast day must remain selectable - else the assertion is vacuous", pastDay != null)

        val birch = pastDay!!.species.first { it.speciesKey == "BIRCH" }
        assertEquals(11.0, birch.value!!, 0.001)

        assertTrue(
            "Prognoos synthesized no measurements - the assertion would be vacuous",
            state.latestMeasurements.isNotEmpty()
        )
        assertTrue(
            "every row Prognoos exposes must be flagged as forecast",
            state.latestMeasurements.values.all { it.isForecast }
        )
        state.stats.values.forEach { stat ->
            assertTrue(
                "every charted point must be flagged as forecast",
                stat.dataPoints.all { it.isForecast }
            )
        }
    }

    @Test
    fun `prognoos reads no measured source at all`() = runBlocking {
        val repository = FakeForecastRepository(snapshot = forecastSnapshot(date = DateUtils.today()))
        val profileRepository = FakeProfileRepository()
        val viewModel = OieForecastViewModel(
            repository = repository,
            profileRepository = profileRepository
        )

        viewModel.loadLatestForecast()

        assertEquals(1, repository.calls)
        assertEquals(listOf("tallinn"), repository.requestedLocationIds)
        assertEquals(0, profileRepository.stationWrites)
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

        private val _showSymptomsFlow = MutableStateFlow(true)
        override val showSymptomsFlow: StateFlow<Boolean> = _showSymptomsFlow.asStateFlow()
        override fun getShowSymptoms(): Boolean = _showSymptomsFlow.value
        override fun setShowSymptoms(show: Boolean) { _showSymptomsFlow.value = show }

        private val personTypes = mutableMapOf<String, String>()
        override fun savePersonType(uid: String, type: String) { personTypes[uid] = type }
        override fun getPersonType(uid: String): String? = personTypes[uid]
    }

    @Test
    fun `forecast tabs provide localized labels`() {
        assertEquals("Trendid", ActiveTab.CURRENT.label(AppLanguage.ET))
        assertEquals("Trends", ActiveTab.CURRENT.label(AppLanguage.EN))
        assertEquals("Väärtused", ActiveTab.HISTORY.label(AppLanguage.ET))
        assertEquals("Values", ActiveTab.HISTORY.label(AppLanguage.EN))
    }

    private fun forecastSnapshot(
        locationId: String = "tallinn",
        locationName: String = "Tallinn",
        isStale: Boolean = false,
        date: String = DateUtils.today(),
        dayValidTo: String = "${date}T23:59:59Z",
        hardExpiresAt: String = DateUtils.addDays(date, 13) + "T08:00:00Z",
        days: List<OieForecastDay> = listOf(forecastDay(date, validTo = dayValidTo))
    ): OieForecastSnapshot = OieForecastSnapshot(
        locationId = locationId,
        locationName = locationName,
        source = "Open-Meteo/CAMS",
        runId = "forecast-20260710T0900",
        modelRunAt = "${date}T08:00:00Z",
        generatedAt = "${date}T08:00:00Z",
        updatedAt = "${date}T08:00:00Z",
        expectedNextUpdateAt = "2026-07-11T08:00:00Z",
        staleAfter = "2026-07-11T14:00:00Z",
        hardExpiresAt = hardExpiresAt,
        validFrom = "${date}T00:00:00Z",
        validTo = "2026-07-12T00:00:00Z",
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
        alderValue: Double? = null,
        hazelValue: Double? = null,
        birchValue: Double = 42.0,
        grassValue: Double? = null,
        mugwortValue: Double? = null,
        alternariaValue: Double? = null,
        juniperValue: Double? = null,
        goosefootValue: Double? = null
    ): OieForecastDay = OieForecastDay(
        date = date,
        validFrom = "${date}T00:00:00Z",
        validTo = validTo,
        species = listOf(
            forecastSpecies("ALDER", "Lepp", "Alder", alderValue),
            forecastSpecies("HAZEL", "Sarapuu", "Hazel", hazelValue),
            forecastSpecies("BIRCH", "Kask", "Birch", birchValue),
            forecastSpecies("GRASS", "Kõrrelised", "Grass", grassValue),
            forecastSpecies("MUGWORT", "Puju", "Mugwort", mugwortValue),
            forecastSpecies("ALTERNARIA", "Alternaria", "Alternaria", alternariaValue),
            forecastSpecies("JUNIPER", "Kadakas", "Juniper", juniperValue),
            forecastSpecies("GOOSEFOOT", "Malts", "Goosefoot", goosefootValue)
        )
    )

    private fun forecastSpecies(
        key: String,
        labelEt: String,
        labelEn: String,
        value: Double?
    ): OieForecastSpecies = OieForecastSpecies(
        speciesKey = key,
        labelEt = labelEt,
        labelEn = labelEn,
        value = value,
        unit = value?.let { "grains/m3" },
        riskLevel = OieForecastRiskLevel.fromConcentration(value),
        trend = null,
        quality = if (value != null) "MODEL_FORECAST" else "UNKNOWN",
        isAvailable = value != null,
        disposition = if (value != null) "available" else "unavailable",
        visibility = "visible",
        forecastLabel = "prognoositud",
        unavailableReason = if (value == null) "source_variable_not_supported" else null
    )
}
