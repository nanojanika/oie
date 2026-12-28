package ee.nano.ui.forecast

import ee.nano.domain.enum.ForecastDisposition
import ee.nano.testsupport.daysAgo
import ee.nano.testsupport.today
import ee.nano.testsupport.FakeForecastRepository
import ee.nano.data.repository.ForecastTimeoutException
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.domain.model.RemoteFetchException
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.PollenForecastLocation
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.PollenForecastDay
import ee.nano.domain.model.PollenForecastSnapshot
import ee.nano.domain.model.PollenForecastSpecies
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import androidx.lifecycle.viewModelScope
import ee.nano.domain.repository.IPollenForecastRepository
import ee.nano.testsupport.AppLogRule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.seconds
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.pollenForecastViewModel
import ee.nano.testsupport.selectedContextRepository

@OptIn(ExperimentalCoroutinesApi::class)
class PollenForecastViewModelTest {

    @get:Rule
    val appLog = AppLogRule()

    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a cancelled forecast load stays Loading and logs no failure`() {
        val repository = GatedForecastRepository()
        val viewModel = pollenForecastViewModel(repository = repository, profileRepository = FakeUserProfileRepository())

        viewModel.onScreenShown()
        assertTrue(viewModel.forecastState.value is PollenForecastUiState.Loading)
        viewModel.viewModelScope.coroutineContext.cancelChildren()

        assertTrue(viewModel.forecastState.value is PollenForecastUiState.Loading)
        assertEquals(1, repository.cancelled)
        assertEquals(0, appLog.count("PollenForecast") { it.startsWith("Load failed") })
    }

    @Test
    fun `a load superseded by a city switch is cancelled and never shows Error`() {
        val repository = GatedForecastRepository()
        val viewModel = pollenForecastViewModel(
            repository = repository,
            profileRepository = FakeUserProfileRepository(PollenStation.TALLINN)
        )
        val states = mutableListOf<PollenForecastUiState>()
        viewModel.onScreenShown()
        repository.release("tallinn", forecastSnapshot(locationId = "tallinn"))
        assertTrue(viewModel.forecastState.value is PollenForecastUiState.Content)

        val recorder = viewModel.viewModelScope.launch { viewModel.forecastState.collect { states += it } }
        viewModel.retryForecastRead()
        viewModel.selectLocation(PollenForecastLocation.TARTU)
        repository.release("tartu", forecastSnapshot(locationId = "tartu", locationName = "Tartu"))
        recorder.cancel()

        assertEquals(1, repository.cancelled)
        assertFalse("states: $states", states.any { it is PollenForecastUiState.Error })
        val state = viewModel.forecastState.value as PollenForecastUiState.Content
        assertEquals(PollenForecastLocation.TARTU, state.selectedLocation)
        assertEquals(0, appLog.count("PollenForecast") { it.startsWith("Load failed") })
    }

    private class GatedForecastRepository : IPollenForecastRepository {
        private val gates = mutableMapOf<String, CompletableDeferred<PollenForecastSnapshot?>>()
        var cancelled = 0
            private set

        override suspend fun getLatestForecast(locationId: String): PollenForecastSnapshot? {
            val gate = CompletableDeferred<PollenForecastSnapshot?>().also { gates[locationId] = it }
            try {
                return gate.await()
            } catch (e: CancellationException) {
                cancelled++
                throw e
            }
        }

        fun release(locationId: String, snapshot: PollenForecastSnapshot?) {
            checkNotNull(gates.remove(locationId)) { "no read waiting for $locationId" }.complete(snapshot)
        }
    }

    @Test
    fun `onScreenShown emits content for valid snapshot`() = runBlocking {
        val today = DateUtils.today()
        val viewModel = pollenForecastViewModel(
            repository = FakeForecastRepository(snapshot = forecastSnapshot(date = today)),
            profileRepository = FakeUserProfileRepository(PollenStation.TARTU)
        )

        viewModel.onScreenShown()

        val state = viewModel.forecastState.value
        assertTrue(state is PollenForecastUiState.Content)
        state as PollenForecastUiState.Content
        assertEquals(PollenForecastLocation.TARTU, state.selectedLocation)
        assertEquals(today, state.selectableDays.first().date)
        assertEquals(listOf("ALDER", "GRASS", "MUGWORT"), state.partialSpeciesKeys)
        assertFalse(state.selectableDays.first().species.any { it.speciesKey in setOf("HAZEL", "ALTERNARIA", "JUNIPER", "GOOSEFOOT") })
    }

    @Test
    fun `onScreenShown emits unavailable when no snapshot exists`() = runBlocking {
        val viewModel = pollenForecastViewModel(
            repository = FakeForecastRepository(snapshot = null),
            profileRepository = FakeUserProfileRepository()
        )

        viewModel.onScreenShown()

        assertTrue(viewModel.forecastState.value is PollenForecastUiState.Unavailable)
    }

    @Test
    fun `repository failure emits forecast error`() = runBlocking {
        val viewModel = pollenForecastViewModel(
            repository = FakeForecastRepository(error = IllegalStateException("boom")),
            profileRepository = FakeUserProfileRepository()
        )

        viewModel.onScreenShown()

        val state = viewModel.forecastState.value as PollenForecastUiState.Error
        assertEquals(RemoteErrorKind.SERVER, state.kind)
        assertEquals("forecast.error.server", state.messageKey)
        assertFalse("no connection hint for a service fault", state.showsConnectionHint)
        assertEquals(1, appLog.count("PollenForecast") { it.startsWith("Load failed") })
    }

    @Test
    fun `a forecast timeout or lost connection emits the offline error`() = runBlocking {
        listOf(
            ForecastTimeoutException("tallinn", 20.seconds),
            RemoteFetchException(RemoteErrorKind.OFFLINE, "Network failure")
        ).forEach { failure ->
            val viewModel = pollenForecastViewModel(
                repository = FakeForecastRepository(error = failure),
                profileRepository = FakeUserProfileRepository()
            )

            viewModel.onScreenShown()

            val state = viewModel.forecastState.value as PollenForecastUiState.Error
            assertEquals(RemoteErrorKind.OFFLINE, state.kind)
            assertEquals("forecast.error.offline", state.messageKey)
            assertTrue(state.showsConnectionHint)
        }
    }

    @Test
    fun `forecast load calls forecast repository only`() = runBlocking {
        val today = DateUtils.today()
        val repository = FakeForecastRepository(snapshot = forecastSnapshot(date = today))
        val profileRepository = FakeUserProfileRepository()
        val viewModel = pollenForecastViewModel(
            repository = repository,
            profileRepository = profileRepository
        )

        viewModel.onScreenShown()

        assertEquals(1, repository.calls)
        assertEquals(0, profileRepository.stationWrites)
        assertTrue(viewModel.forecastState.value is PollenForecastUiState.Content)
    }

    @Test
    fun `forecast location changes do not write measured station preferences`() = runBlocking {
        val today = DateUtils.today()
        val tomorrow = DateUtils.addDays(today, 1)
        val profileRepository = FakeUserProfileRepository(PollenStation.TALLINN)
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
        val viewModel = pollenForecastViewModel(
            repository = repository,
            profileRepository = profileRepository
        )

        viewModel.onScreenShown()
        viewModel.selectLocation(PollenForecastLocation.TARTU)

        assertEquals(listOf("tallinn", "tartu"), repository.requestedLocationIds)
        assertEquals(0, profileRepository.stationWrites)
        assertEquals(PollenStation.TALLINN, profileRepository.getSelectedStation())
    }

    @Test
    fun `selectLocation reads canonical forecast location id`() = runBlocking {
        val today = DateUtils.today()
        val repository = FakeForecastRepository(
            snapshotsByLocation = mapOf(
                "tallinn" to forecastSnapshot(date = today, locationId = "tallinn", locationName = "Tallinn"),
                "parnu" to forecastSnapshot(date = today, locationId = "parnu", locationName = "Pärnu")
            )
        )
        val viewModel = pollenForecastViewModel(
            repository = repository,
            profileRepository = FakeUserProfileRepository(PollenStation.TALLINN)
        )

        viewModel.onScreenShown()
        viewModel.selectLocation(PollenForecastLocation.PARNU)

        assertEquals(listOf("tallinn", "parnu"), repository.requestedLocationIds)
        assertEquals(PollenForecastLocation.PARNU, (viewModel.forecastState.value as PollenForecastUiState.Content).selectedLocation)
    }

    @Test
    fun `selectable days include eight past days but exclude older days`() = runBlocking {
        val today = DateUtils.today()
        val yesterday = DateUtils.addDays(today, -1)
        val eightDaysAgo = DateUtils.addDays(today, -8)
        val nineDaysAgo = DateUtils.addDays(today, -9)
        val tomorrow = DateUtils.addDays(today, 1)
        val viewModel = pollenForecastViewModel(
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
            profileRepository = FakeUserProfileRepository()
        )

        viewModel.onScreenShown()

        val state = viewModel.forecastState.value as PollenForecastUiState.Content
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
        val viewModel = pollenForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(days = forecastDates.map(::forecastDay))
            ),
            profileRepository = FakeUserProfileRepository()
        )

        viewModel.onScreenShown()

        val state = viewModel.forecastState.value as PollenForecastUiState.Content
        assertEquals(15, state.selectableDays.size)
        assertEquals(forecastDates.take(15), state.selectableDays.map { it.date })
    }

    @Test
    fun `a 13-day measurement lag keeps today to today+3 and drops the oldest past day`() =
        assertWindow(lagDays = 13, snapshotOffsets = -14..3, expectedOffsets = -11..3)

    @Test
    fun `a 14-day measurement lag keeps today to today+3`() =
        assertWindow(lagDays = 14, snapshotOffsets = -14..3, expectedOffsets = -11..3)

    @Test
    fun `a 15-day measurement lag keeps today to today+3`() =
        assertWindow(lagDays = 15, snapshotOffsets = -14..3, expectedOffsets = -11..3)

    @Test
    fun `a 20-day measurement lag keeps today to today+3`() =
        assertWindow(lagDays = 20, snapshotOffsets = -14..3, expectedOffsets = -11..3)

    @Test
    fun `seventeen days from today on keep today to today+14`() =
        assertWindow(lagDays = null, snapshotOffsets = 0..16, expectedOffsets = 0..14)

    @Test
    fun `an all-past snapshot without a measured day keeps the 8-day look-back`() =
        assertWindow(lagDays = null, snapshotOffsets = -20..-1, expectedOffsets = -8..-1)

    @Test
    fun `an all-past snapshot on a 21-day lag keeps its newest fifteen days`() =
        assertWindow(lagDays = 21, snapshotOffsets = -20..-1, expectedOffsets = -15..-1)

    private fun assertWindow(lagDays: Int?, snapshotOffsets: IntRange, expectedOffsets: IntRange) = runBlocking {
        val today = "2026-05-14"
        val viewModel = pollenForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(date = today, days = snapshotOffsets.map { forecastDay(DateUtils.addDays(today, it)) })
            ),
            profileRepository = FakeUserProfileRepository(PollenStation.TALLINN),
            clock = TestClock("${today}T09:00:00Z")
        )

        lagDays?.let { viewModel.setLastMeasuredDate(DateUtils.addDays(today, -it)) }
        viewModel.onScreenShown()

        val dates = (viewModel.forecastState.value as PollenForecastUiState.Content).selectableDays.map { it.date }
        assertEquals(expectedOffsets.map { DateUtils.addDays(today, it) }, dates)
    }

    @Test
    fun `days without any available species give the no-species reason`() = runBlocking {
        val today = "2026-05-14"
        val viewModel = pollenForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(date = today, days = (0..3).map { forecastDay(DateUtils.addDays(today, it), birchValue = null) })
            ),
            profileRepository = FakeUserProfileRepository(PollenStation.TALLINN),
            clock = TestClock("${today}T09:00:00Z")
        )

        viewModel.onScreenShown()

        val state = viewModel.forecastState.value as PollenForecastUiState.Unavailable
        assertEquals("forecast.unavailable.no_species", state.reasonKey)
        assertEquals("Lähipäevade prognoosis pole ühtegi kuvatavat liiki.", AppStrings.get(state.reasonKey, AppLanguage.ET))
        assertEquals("The forecast has no species to show for the coming days.", AppStrings.get(state.reasonKey, AppLanguage.EN))
    }

    @Test
    fun `species only up to the last measured day give the no-species reason`() = runBlocking {
        val today = "2026-05-14"
        val days = (-3..-1).map { forecastDay(DateUtils.addDays(today, it)) } +
            (0..2).map { forecastDay(DateUtils.addDays(today, it), birchValue = null) }
        val viewModel = pollenForecastViewModel(
            repository = FakeForecastRepository(snapshot = forecastSnapshot(date = today, days = days)),
            profileRepository = FakeUserProfileRepository(PollenStation.TALLINN),
            clock = TestClock("${today}T09:00:00Z")
        )

        viewModel.setLastMeasuredDate(DateUtils.addDays(today, -1))
        viewModel.onScreenShown()

        val state = viewModel.forecastState.value as PollenForecastUiState.Unavailable
        assertEquals("forecast.unavailable.no_species", state.reasonKey)
    }

    @Test
    fun `days only up to the last measured day give the no-days reason`() = runBlocking {
        val today = "2026-05-14"
        val viewModel = pollenForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(date = today, days = (-3..0).map { forecastDay(DateUtils.addDays(today, it)) })
            ),
            profileRepository = FakeUserProfileRepository(PollenStation.TALLINN),
            clock = TestClock("${today}T09:00:00Z")
        )

        viewModel.setLastMeasuredDate(today)
        viewModel.onScreenShown()

        val state = viewModel.forecastState.value as PollenForecastUiState.Unavailable
        assertEquals("forecast.unavailable.no_days_to_show", state.reasonKey)
    }

    @Test
    fun `forecast days start after latest measured date for mainland stations`() = runBlocking {
        val measuredDate = "2026-07-09"
        val firstForecastDate = "2026-07-10"
        val viewModel = pollenForecastViewModel(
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
            profileRepository = FakeUserProfileRepository(PollenStation.TALLINN)
        )

        viewModel.setLastMeasuredDate(measuredDate)
        viewModel.onScreenShown()

        val state = viewModel.forecastState.value as PollenForecastUiState.Content
        assertEquals(PollenForecastLocation.TALLINN, state.selectedLocation)
        assertEquals(firstForecastDate, state.selectableDays.first().date)
        assertFalse(state.selectableDays.map { it.date }.contains(measuredDate))
    }

    @Test
    fun `the last measured date is followed from the shared context, nulls included`() = runBlocking {
        val profile = FakeUserProfileRepository(PollenStation.TALLINN)
        val context = selectedContextRepository(profile)
        val snapshot = forecastSnapshot(days = listOf(forecastDay("2026-07-09"), forecastDay("2026-07-10"), forecastDay("2026-07-11")))
        val viewModel = pollenForecastViewModel(
            repository = FakeForecastRepository(snapshot = snapshot),
            profileRepository = profile,
            contextRepo = context,
        )
        viewModel.onScreenShown()
        val withoutDate = pollenForecastViewModel(
            repository = FakeForecastRepository(snapshot = snapshot),
            profileRepository = FakeUserProfileRepository(PollenStation.TALLINN),
        ).apply { onScreenShown() }

        context.updateContext(context.selectedContext.value.copy(lastMeasuredDate = "2026-07-09"))
        assertEquals("2026-07-10", firstDay(viewModel))

        context.updateContext(context.selectedContext.value.copy(station = PollenStation.TARTU, lastMeasuredDate = null))
        context.updateContext(context.selectedContext.value.copy(station = PollenStation.TALLINN, lastMeasuredDate = null))
        viewModel.onScreenShown()
        assertEquals(firstDay(withoutDate), firstDay(viewModel))

        context.updateContext(context.selectedContext.value.copy(lastMeasuredDate = "2026-07-10"))
        assertEquals("2026-07-11", firstDay(viewModel))
    }

    private fun firstDay(viewModel: PollenForecastViewModel): String? =
        (viewModel.forecastState.value as? PollenForecastUiState.Content)?.selectableDays?.firstOrNull()?.date

    @Test
    fun `kuressaare forecast starts on day after later measured data`() = runBlocking {
        val viewModel = pollenForecastViewModel(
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
            profileRepository = FakeUserProfileRepository(PollenStation.KURESSAARE)
        )

        viewModel.setLastMeasuredDate("2026-07-11")
        viewModel.onScreenShown()

        val state = viewModel.forecastState.value as PollenForecastUiState.Content
        assertEquals(PollenForecastLocation.KURESSAARE, state.selectedLocation)
        assertEquals(listOf("2026-07-12", "2026-07-13"), state.selectableDays.map { it.date })
    }

    @Test
    fun `the partial-data note describes the first day after the measured day, not today`() = runBlocking {
        val today = DateUtils.today()
        val yesterday = DateUtils.addDays(today, -1)
        val viewModel = pollenForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    days = listOf(forecastDay(yesterday, alderValue = 5.0), forecastDay(today, grassValue = 7.0))
                )
            ),
            profileRepository = FakeUserProfileRepository(PollenStation.TALLINN)
        )

        viewModel.setLastMeasuredDate(DateUtils.addDays(today, -2))
        viewModel.onScreenShown()

        val state = viewModel.forecastState.value as PollenForecastUiState.Content
        assertEquals(listOf(yesterday, today), state.selectableDays.map { it.date })
        assertEquals(listOf("GRASS", "MUGWORT"), state.partialSpeciesKeys)
    }

    @Test
    fun `late latest measured date propagation remaps existing forecast content`() = runBlocking {
        val today = DateUtils.today()
        val tomorrow = DateUtils.addDays(today, 1)
        val dayAfter = DateUtils.addDays(today, 2)
        val viewModel = pollenForecastViewModel(
            repository = FakeForecastRepository(
                snapshot = forecastSnapshot(
                    days = listOf(
                        forecastDay(today),
                        forecastDay(tomorrow),
                        forecastDay(dayAfter)
                    )
                )
            ),
            profileRepository = FakeUserProfileRepository(PollenStation.TARTU)
        )

        viewModel.onScreenShown()
        var state = viewModel.forecastState.value as PollenForecastUiState.Content
        assertEquals(today, state.selectableDays.first().date)

        viewModel.setLastMeasuredDate(today)

        state = viewModel.forecastState.value as PollenForecastUiState.Content
        assertEquals(listOf(tomorrow, dayAfter), state.selectableDays.map { it.date })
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
        val viewModel = pollenForecastViewModel(
            repository = repository,
            profileRepository = FakeUserProfileRepository(PollenStation.TALLINN)
        )

        viewModel.setLastMeasuredDate(today)
        viewModel.onScreenShown()
        var state = viewModel.forecastState.value as PollenForecastUiState.Content
        assertEquals(listOf(tomorrow), state.selectableDays.map { it.date })

        viewModel.selectLocation(PollenForecastLocation.PARNU)

        state = viewModel.forecastState.value as PollenForecastUiState.Content
        assertEquals(PollenForecastLocation.PARNU, state.selectedLocation)
        assertEquals(listOf(yesterday, today, tomorrow), state.selectableDays.map { it.date })
    }

    @Test
    fun `each location starts the day after its own measured data across location switches`() = runBlocking {
        val days = listOf("2026-09-25", "2026-09-26", "2026-09-27", "2026-09-28", "2026-09-29", "2026-09-30")
            .map { forecastDay(it) }
        val viewModel = pollenForecastViewModel(
            repository = FakeForecastRepository(
                snapshotsByLocation = mapOf(
                    "tallinn" to forecastSnapshot(locationId = "tallinn", days = days),
                    "kuressaare" to forecastSnapshot(locationId = "kuressaare", locationName = "Kuressaare", days = days)
                )
            ),
            profileRepository = FakeUserProfileRepository(PollenStation.TALLINN)
        )

        viewModel.setLastMeasuredDate("2026-09-26", PollenStation.TALLINN)
        viewModel.onScreenShown()
        var state = viewModel.forecastState.value as PollenForecastUiState.Content
        assertEquals("2026-09-27", state.selectableDays.first().date)

        viewModel.selectLocation(PollenForecastLocation.KURESSAARE)
        viewModel.setLastMeasuredDate("2026-09-28", PollenStation.KURESSAARE)
        state = viewModel.forecastState.value as PollenForecastUiState.Content
        assertEquals(PollenForecastLocation.KURESSAARE, state.selectedLocation)
        assertEquals("2026-09-29", state.selectableDays.first().date)

        viewModel.selectLocation(PollenForecastLocation.TALLINN)
        state = viewModel.forecastState.value as PollenForecastUiState.Content
        assertEquals("2026-09-27", state.selectableDays.first().date)
    }

    @Test
    fun `measured date arriving before the location switch is kept for that location`() = runBlocking {
        val days = listOf("2026-09-26", "2026-09-27", "2026-09-28", "2026-09-29").map { forecastDay(it) }
        val viewModel = pollenForecastViewModel(
            repository = FakeForecastRepository(
                snapshotsByLocation = mapOf(
                    "tallinn" to forecastSnapshot(locationId = "tallinn", days = days),
                    "kuressaare" to forecastSnapshot(locationId = "kuressaare", locationName = "Kuressaare", days = days)
                )
            ),
            profileRepository = FakeUserProfileRepository(PollenStation.TALLINN)
        )
        viewModel.setLastMeasuredDate("2026-09-26", PollenStation.TALLINN)
        viewModel.onScreenShown()

        viewModel.setLastMeasuredDate("2026-09-28", PollenStation.KURESSAARE)
        var state = viewModel.forecastState.value as PollenForecastUiState.Content
        assertEquals("2026-09-27", state.selectableDays.first().date)

        viewModel.selectLocation(PollenForecastLocation.KURESSAARE)
        state = viewModel.forecastState.value as PollenForecastUiState.Content
        assertEquals(PollenForecastLocation.KURESSAARE, state.selectedLocation)
        assertEquals(listOf("2026-09-29"), state.selectableDays.map { it.date })
    }

    @Test
    fun `trend rows use forecast horizon peaks and sort zero or unavailable species last`() = runBlocking {
        val today = DateUtils.today()
        val tomorrow = DateUtils.addDays(today, 1)
        val viewModel = pollenForecastViewModel(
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
            profileRepository = FakeUserProfileRepository()
        )

        viewModel.onScreenShown()

        val state = viewModel.forecastState.value as PollenForecastUiState.Content
        assertEquals(listOf("ALDER", "BIRCH", "GRASS", "MUGWORT"), state.sortedSpeciesKeys)
        assertEquals("16.0", state.latestMeasurements["ALDER"]?.value)
        assertEquals("9.0", state.latestMeasurements["BIRCH"]?.value)
        assertEquals("0.0", state.latestMeasurements["GRASS"]?.value)
        assertNull(state.latestMeasurements["MUGWORT"])
        assertEquals(0, state.stats["MUGWORT"]?.totalReadings)
        assertEquals(2, state.stats["ALDER"]?.dataPoints?.size)
        assertEquals(0, state.stats["MUGWORT"]?.dataPoints?.size)
    }

    @Test
    fun `setLastMeasuredDate updates forecast trend measurement timestamps`() = runBlocking {
        val viewModel = pollenForecastViewModel(
            repository = FakeForecastRepository(snapshot = forecastSnapshot(date = DateUtils.today())),
            profileRepository = FakeUserProfileRepository(PollenStation.TARTU)
        )

        viewModel.onScreenShown()
        viewModel.setLastMeasuredDate("2026-07-08 01:00:00")

        val state = viewModel.forecastState.value as PollenForecastUiState.Content
        assertEquals("2026-07-08 01:00:00", state.latestMeasurements["BIRCH"]?.measured)
        assertEquals(PollenForecastLocation.TARTU.mappedStationId, state.latestMeasurements["BIRCH"]?.station)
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
        val viewModel = pollenForecastViewModel(repository = repository, profileRepository = FakeUserProfileRepository())

        viewModel.onScreenShown()

        val state = viewModel.forecastState.value
        assertTrue(state is PollenForecastUiState.Content)
        state as PollenForecastUiState.Content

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
    fun `prognoos makes one forecast request for the profile city and writes no station preference`() = runBlocking {
        val repository = FakeForecastRepository(snapshot = forecastSnapshot(date = DateUtils.today()))
        val profileRepository = FakeUserProfileRepository()
        val viewModel = pollenForecastViewModel(
            repository = repository,
            profileRepository = profileRepository
        )

        viewModel.onScreenShown()

        assertEquals(1, repository.calls)
        assertEquals(listOf("tallinn"), repository.requestedLocationIds)
        assertEquals(0, profileRepository.stationWrites)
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
        date: String = DateUtils.today(),
        dayValidTo: String = "${date}T23:59:59Z",
        days: List<PollenForecastDay> = listOf(forecastDay(date, validTo = dayValidTo))
    ): PollenForecastSnapshot = PollenForecastSnapshot(
        locationId = locationId,
        locationName = locationName,
        source = "Open-Meteo/CAMS",
        runId = "forecast-20260710T0900",
        modelRunAt = "${date}T08:00:00Z",
        validFrom = "${date}T00:00:00Z",
        validTo = "2026-07-12T00:00:00Z",
        aggregationMethod = "daily_max",
        thresholdVersion = "oie-pollen-severity-2026-06",
        coverageStatus = "partial",
        partial = true,
        speciesDispositions = mapOf("BIRCH" to ForecastDisposition.AVAILABLE, "HAZEL" to ForecastDisposition.UNAVAILABLE),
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
        birchValue: Double? = 42.0,
        grassValue: Double? = null,
        mugwortValue: Double? = null,
        alternariaValue: Double? = null,
        juniperValue: Double? = null,
        goosefootValue: Double? = null
    ): PollenForecastDay = PollenForecastDay(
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
    ): PollenForecastSpecies = PollenForecastSpecies(
        speciesKey = key,
        labelEt = labelEt,
        labelEn = labelEn,
        value = value,
        unit = value?.let { "grains/m3" },
        trend = null,
        quality = if (value != null) "MODEL_FORECAST" else "UNKNOWN",
        isAvailable = value != null,
        disposition = if (value != null) ForecastDisposition.AVAILABLE else ForecastDisposition.UNAVAILABLE,
        visibility = "visible",
        forecastLabel = "prognoositud",
        unavailableReason = if (value == null) "source_variable_not_supported" else null
    )
}
