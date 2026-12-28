package ee.nano.ui.forecast

import androidx.lifecycle.SavedStateHandle
import ee.nano.testsupport.today
import androidx.lifecycle.viewModelScope
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.ForecastDisposition
import ee.nano.domain.enum.PollenForecastLocation
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.PollenForecastDay
import ee.nano.domain.model.PollenForecastSnapshot
import ee.nano.domain.model.PollenForecastSpecies
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.usecase.ForecastMarkOverlays
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeForecastRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.pollenForecastViewModel
import ee.nano.testsupport.repoFile
import ee.nano.util.DateUtils
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.selectedContextRepository

@OptIn(ExperimentalCoroutinesApi::class)
class ForecastUiStateTest {

    @get:Rule
    val appLog = AppLogRule()

    private var dispatcher: TestDispatcher = UnconfinedTestDispatcher().also { Dispatchers.setMain(it) }
    private val collectors = mutableListOf<Job>()

    @After
    fun tearDown() {
        collectors.forEach { it.cancel() }
        Dispatchers.resetMain()
    }

    private val today = DateUtils.today()
    private val tomorrow = DateUtils.addDays(today, 1)
    private val profile = FakeUserProfileRepository(PollenStation.TALLINN)
    private val context = selectedContextRepository(profile)
    private val sync = FakeSyncRoles()

    private fun viewModel(
        repository: FakeForecastRepository = FakeForecastRepository(
            snapshotsByLocation = PollenForecastLocation.entries.associate {
                it.locationId to snapshot(it.locationId)
            }
        ),
        dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
        savedState: SavedStateHandle = SavedStateHandle()
    ) = pollenForecastViewModel(
        repository = repository,
        profileRepository = profile,
        contextRepo = context,
        dayMarks = dayMarks,
        sync = sync,
        savedState = savedState
    )

    private fun PollenForecastViewModel.collect() {
        collectors += viewModelScope.launch { uiState.collect {} }
    }

    @Test
    fun `the first value is built from the sources of now, before anyone collects`() {
        sync.linkedChildren.value = listOf(LinkedChild("kid", "Mia", "🐱", 0))
        context.transformContext { it.copy(activePerson = PersonTarget.LinkedChild("kid"), monitoredSymptomIds = setOf(3L)) }

        val state = viewModel().uiState.value

        assertEquals(PersonTarget.LinkedChild("kid"), state.selectedContext.activePerson)
        assertEquals(setOf(3L), state.selectedContext.monitoredSymptomIds)
        assertEquals("Mia", state.linkedChildren.single().nickname)
        assertTrue(state.forecast is PollenForecastUiState.Loading)
    }

    @Test
    fun `refreshing after the pipeline stopped gives the context and forecast of now`() {
        val vm = viewModel()
        vm.onScreenShown()
        context.transformContext { it.copy(station = PollenStation.TARTU, lastMeasuredDate = null) }

        val stale = vm.uiState.value
        val fresh = vm.refreshUiState().value

        assertEquals(PollenStation.TALLINN, stale.selectedContext.station)
        assertEquals(PollenStation.TARTU, fresh.selectedContext.station)
        assertEquals(PollenForecastLocation.TARTU, (fresh.forecast as PollenForecastUiState.Loading).selectedLocation)
    }

    @Test
    fun `overlays of another person, filter or account are never shown, not even in the first frame`() {
        val vm = viewModel(dayMarks = FakeDayMarkRepository(symptomMarks = listOf(SymptomMark(id = 2L, date = today))))
        vm.loadForecastMarkOverlays(today, tomorrow)
        assertEquals(setOf(today), vm.refreshUiState().value.overlays.trendMarkedDates)

        context.transformContext { it.copy(activePerson = PersonTarget.ManagedDependent("dep")) }
        assertEquals(ForecastMarkOverlays.NONE, vm.refreshUiState().value.overlays)
        context.transformContext { it.copy(activePerson = PersonTarget.Self) }
        assertEquals(setOf(today), vm.refreshUiState().value.overlays.trendMarkedDates)

        context.transformContext { it.copy(monitoredSymptomIds = setOf(7L)) }
        assertEquals(ForecastMarkOverlays.NONE, vm.refreshUiState().value.overlays)
        context.transformContext { it.copy(monitoredSymptomIds = emptySet()) }

        profile.save(profile.get().copy(firebaseUid = "someone-else"))
        assertEquals(ForecastMarkOverlays.NONE, vm.refreshUiState().value.overlays)
    }

    @Test
    fun `entry and Refresh reload the overlays`() {
        var loads = 0
        val dayMarks = mockk<IDayMarkRepository>()
        coEvery { dayMarks.getMarkedDatesInRange(any(), any(), any()) } coAnswers {
            loads++
            emptyList()
        }
        val vm = viewModel(dayMarks = dayMarks)
        vm.collect()
        vm.onScreenShown()
        assertEquals(1, loads)

        vm.retryForecastRead()
        assertEquals(2, loads)
        vm.onScreenShown()
        assertEquals(3, loads)
    }

    @Test
    fun `a failed overlay load shows none`() {
        val dayMarks = mockk<IDayMarkRepository>()
        coEvery { dayMarks.getMarkedDatesInRange(any(), any(), any()) } throws IllegalStateException("db closed")
        val vm = viewModel(dayMarks = dayMarks)
        vm.collect()
        vm.onScreenShown()

        assertTrue(vm.uiState.value.forecast is PollenForecastUiState.Content)
        assertEquals(ForecastMarkOverlays.NONE, vm.uiState.value.overlays)
        assertEquals(1, appLog.count("PollenForecast") { it.startsWith("Overlay load failed") })
    }

    @Test
    fun `while collected, the state follows its sources`() {
        val vm = viewModel()
        vm.collect()
        vm.onScreenShown()
        vm.setHeaderExpanded(true)
        vm.setTab(ActiveTab.HISTORY)
        profile.setShowSymptoms(true)

        val state = vm.uiState.value
        assertTrue(state.headerExpanded)
        assertEquals(ActiveTab.HISTORY, state.activeTab)
        assertTrue(state.showSymptoms)
        assertTrue(state.forecast is PollenForecastUiState.Content)
    }

    @Test
    fun `the overlays follow the person and the monitored symptoms while collected`() {
        sync.childrenSymptomMarks.value = mapOf("kid" to listOf(SymptomMark(id = 1L, date = tomorrow)))
        val vm = viewModel(dayMarks = FakeDayMarkRepository(symptomMarks = listOf(SymptomMark(id = 2L, date = today))))
        vm.collect()
        vm.onScreenShown()
        assertEquals(setOf(today), vm.uiState.value.overlays.trendMarkedDates)

        context.transformContext { it.copy(activePerson = PersonTarget.LinkedChild("kid")) }
        assertEquals(setOf(tomorrow), vm.uiState.value.overlays.trendMarkedDates)

        context.transformContext { it.copy(monitoredSymptomIds = setOf(7L)) }
        assertEquals(emptySet<String>(), vm.uiState.value.overlays.trendMarkedDates)

        context.transformContext { it.copy(monitoredSymptomIds = setOf(MARKED_DAY_SYMPTOM_ID)) }
        assertEquals(setOf(tomorrow), vm.uiState.value.overlays.trendMarkedDates)
    }

    @Test
    fun `nothing loads overlays while nobody collects, and entering reloads them`() {
        val dayMarks = FakeDayMarkRepository()
        val vm = viewModel(dayMarks = dayMarks)
        vm.onScreenShown()
        kotlinx.coroutines.runBlocking { dayMarks.insertSymptomMark(SymptomMark(date = today)) }
        assertEquals(ForecastMarkOverlays.NONE, vm.uiState.value.overlays)

        vm.collect()
        assertEquals(setOf(today), vm.uiState.value.overlays.trendMarkedDates)

        kotlinx.coroutines.runBlocking { dayMarks.insertSymptomMark(SymptomMark(date = tomorrow)) }
        vm.onScreenShown()
        assertEquals(setOf(today, tomorrow), vm.uiState.value.overlays.trendMarkedDates)
    }

    @Test
    fun `a newer overlay load wins over an older one still running`() {
        val older = CompletableDeferred<List<String>>()
        val dayMarks = mockk<IDayMarkRepository>()
        coEvery { dayMarks.getMarkedDatesInRange(any(), any(), any()) } coAnswers {
            if (firstArg<String>() == "2026-01-01") older.await() else listOf(secondArg())
        }
        val vm = viewModel(dayMarks = dayMarks)

        vm.loadForecastMarkOverlays("2026-01-01", "2026-01-02")
        vm.loadForecastMarkOverlays("2026-02-01", "2026-02-02")
        older.complete(listOf("2026-01-01"))

        assertEquals(setOf("2026-02-02"), vm.refreshUiState().value.overlays.trendMarkedDates)
    }

    @Test
    fun `a null or blank start or end clears the overlays at once`() {
        val vm = viewModel(dayMarks = FakeDayMarkRepository(symptomMarks = listOf(SymptomMark(id = 1L, date = "2026-05-02"))))
        for ((start, end) in listOf(null to "2026-05-31", "2026-05-01" to null, " " to "2026-05-31", "2026-05-01" to "")) {
            vm.loadForecastMarkOverlays("2026-05-01", "2026-05-31")
            assertEquals(setOf("2026-05-02"), vm.refreshUiState().value.overlays.trendMarkedDates)

            vm.loadForecastMarkOverlays(start, end)

            assertEquals("$start..$end must clear the overlays at once", ForecastMarkOverlays.NONE, vm.refreshUiState().value.overlays)
        }
    }

    @Test
    fun `a city picked elsewhere is loaded by the view model while shown, and on the next entry when away`() {
        val repository = FakeForecastRepository(snapshotsByLocation = PollenForecastLocation.entries.associate { it.locationId to snapshot(it.locationId) })
        val vm = viewModel(repository = repository)
        vm.collect()
        vm.onScreenShown()

        context.transformContext { it.copy(station = PollenStation.PARNU, lastMeasuredDate = null) }
        assertEquals(listOf("tallinn", "parnu"), repository.requestedLocationIds)
        assertEquals(PollenForecastLocation.PARNU, (vm.forecastState.value as PollenForecastUiState.Content).selectedLocation)

        collectors.forEach { it.cancel() }
        context.transformContext { it.copy(station = PollenStation.TARTU, lastMeasuredDate = null) }
        assertEquals(listOf("tallinn", "parnu"), repository.requestedLocationIds)

        vm.onScreenShown()
        assertEquals(listOf("tallinn", "parnu", "tartu"), repository.requestedLocationIds)
        assertEquals(PollenForecastLocation.TARTU, (vm.forecastState.value as PollenForecastUiState.Content).selectedLocation)
    }

    @Test
    fun `the header is saved and a rebuilt view model shows it expanded`() {
        dispatcher = StandardTestDispatcher().also { Dispatchers.setMain(it) }
        val handle = SavedStateHandle()
        viewModel(savedState = handle).setHeaderExpanded(true)

        val restored = viewModel(savedState = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))

        assertTrue(restored.uiState.value.headerExpanded)
        assertEquals(true, handle[PollenForecastViewModel.KEY_HEADER])
    }

    @Test
    fun `the route collects only the view model's state and the shell makes it on the first visit`() {
        val route = repoFile("shared/src/commonMain/kotlin/ee/nano/ui/forecast/PollenForecastSectionContent.kt").readText()
        val shell = repoFile("shared/src/commonMain/kotlin/ee/nano/ui/navigation/AppShell.kt").readText()
        val syncVm = repoFile("shared/src/commonMain/kotlin/ee/nano/sync/SyncViewModel.kt").readText()

        assertEquals(1, Regex("""collectAsStateWithLifecycle\(""").findAll(route).count())
        assertTrue(Regex("""remember\(viewModel\)\s*\{\s*viewModel\.refreshUiState\(\)\s*}\.collectAsStateWithLifecycle\(\)""").containsMatchIn(route))
        assertTrue(Regex("""LifecycleStartEffect\(viewModel\)\s*\{\s*viewModel\.refreshUiState\(\)\s*viewModel\.onScreenShown\(\)""").containsMatchIn(route))
        assertFalse(Regex("""syncViewModel\.\w+\.collect""").containsMatchIn(route))
        assertTrue(Regex("""\bPOLLEN_FORECAST\s*->\s*ForecastRoute\(\s*viewModel\s*=\s*metroViewModel<PollenForecastViewModel>\(\)""").containsMatchIn(shell))
        assertFalse(Regex("""PollenForecastViewModel\s*=\s*metroViewModel\(\)""").containsMatchIn(shell))
        assertFalse(syncVm.contains("forecastHeaderExpanded") || syncVm.contains("loadForecastMarkOverlays"))
    }

    private fun snapshot(locationId: String) = PollenForecastSnapshot(
        locationId = locationId,
        locationName = locationId,
        source = "Open-Meteo/CAMS",
        runId = null,
        modelRunAt = "${today}T08:00:00Z",
        validFrom = null,
        validTo = null,
        aggregationMethod = null,
        thresholdVersion = null,
        coverageStatus = null,
        partial = false,
        speciesDispositions = emptyMap(),
        missingSpecies = emptyList(),
        failedSpecies = emptyList(),
        failedLocations = emptyList(),
        days = listOf(day(today), day(tomorrow))
    )

    private fun day(date: String) = PollenForecastDay(
        date = date,
        validFrom = null,
        validTo = null,
        species = listOf(
            PollenForecastSpecies(
                speciesKey = "BIRCH",
                labelEt = "Kask",
                labelEn = "Birch",
                value = 12.0,
                unit = "grains/m3",
                trend = null,
                quality = null,
                isAvailable = true,
                disposition = ForecastDisposition.AVAILABLE,
                visibility = "visible",
                forecastLabel = null
            )
        )
    )
}
