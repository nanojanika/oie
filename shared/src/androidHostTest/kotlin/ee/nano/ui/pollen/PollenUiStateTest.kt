package ee.nano.ui.pollen

import androidx.lifecycle.SavedStateHandle
import ee.nano.testsupport.daysAgo
import ee.nano.testsupport.today
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.usecase.LoadMeasuredPollenUseCase
import ee.nano.testsupport.FakePollenRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.pollenViewModel
import ee.nano.testsupport.repoFile
import ee.nano.testsupport.selectedContextRepository
import ee.nano.util.DateUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PollenUiStateTest {

    private val dispatcher = StandardTestDispatcher()
    private val profiles = FakeUserProfileRepository()
    private val context = selectedContextRepository(profiles)
    private val sync = FakeSyncRoles()
    private val yesterday = DateUtils.daysAgo(1)
    private val repository = FakePollenRepository(
        listOf(PollenMeasurement(measured = "$yesterday 01:00:00", value = "20", station = 23, indicator = 44))
    )
    private val collectors = CoroutineScope(dispatcher)

    init {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        collectors.cancel()
        Dispatchers.resetMain()
    }

    private fun viewModel(savedState: SavedStateHandle = SavedStateHandle()) =
        pollenViewModel(repository = repository, profileStore = profiles, contextRepo = context, sync = sync, savedState = savedState)

    private fun PollenViewModel.collect() = collectors.launch { uiState.collect {} }

    private fun settle() = dispatcher.scheduler.advanceUntilIdle()

    @Test
    fun `a linked child's synced marks and medications reach the overlays once the child is selected`() {
        val viewModel = viewModel()
        viewModel.collect()
        viewModel.toggleShowMedications()
        settle()
        assertTrue(viewModel.uiState.value.symptomMarkedDates.isEmpty())

        sync.linkedChildren.value = listOf(LinkedChild(uid = CHILD, nickname = "Jaan", avatar = "🦊", colorIndex = 0))
        sync.childrenSymptomMarks.value = mapOf(CHILD to listOf(SymptomMark(id = 1L, date = yesterday)))
        sync.childrenMedicationEntries.value = mapOf(CHILD to listOf(MedicationEntry(id = 2L, medicationId = 3L, startDate = yesterday)))
        sync.childrenMedicationRecords.value = mapOf(CHILD to listOf(MedicationRecord(id = 3L, name = "Zyrtec")))
        settle()
        assertTrue("not before the child is selected", viewModel.uiState.value.symptomMarkedDates.isEmpty())

        context.transformContext { it.copy(activePerson = PersonTarget.LinkedChild(CHILD)) }
        settle()

        val state = viewModel.uiState.value
        assertEquals(setOf(yesterday), state.symptomMarkedDates)
        assertTrue(state.medicationPeriods.map { it.medicationName }.toString(), state.medicationPeriods.any { it.medicationName == "Zyrtec" })
        assertEquals(listOf("Jaan"), state.linkedChildren.map { it.nickname })
    }

    @Test
    fun `own remote marks count without a linked parent`() {
        val viewModel = viewModel()
        viewModel.collect()
        sync.remoteOwnSymptomMarks.value = listOf(SymptomMark(id = 1L, date = yesterday))
        settle()
        assertEquals(setOf(yesterday), viewModel.uiState.value.symptomMarkedDates)
    }

    @Test
    fun `refreshUiState shows the person, period and symptoms of now even with the pipeline stopped`() {
        sync.remoteOwnSymptomMarks.value = listOf(SymptomMark(id = 1L, date = yesterday))
        val viewModel = viewModel()
        settle()
        assertEquals("the own overlays before the switch", setOf(yesterday), viewModel.refreshUiState().value.symptomMarkedDates)
        sync.childrenSymptomMarks.value = mapOf(CHILD to listOf(SymptomMark(id = 1L, date = yesterday)))
        context.transformContext {
            it.copy(activePerson = PersonTarget.LinkedChild(CHILD), dateRangePreset = DateRangePreset.DAYS_7, monitoredSymptomIds = setOf(4L))
        }

        val state = viewModel.refreshUiState().value

        assertEquals(PersonTarget.LinkedChild(CHILD), state.selectedContext.activePerson)
        assertEquals(setOf(4L), state.monitoredSymptomIds)
        assertTrue("never the previous person's overlays under the new person", state.symptomMarkedDates.isEmpty())
    }

    @Test
    fun `the route collects only the view model's state and the shell makes it on Õietolm's first visit`() {
        val route = repoFile("shared/src/commonMain/kotlin/ee/nano/ui/pollen/PollenSectionContent.kt").readText()
        val shell = repoFile("shared/src/commonMain/kotlin/ee/nano/ui/navigation/AppShell.kt").readText()

        assertEquals(1, Regex("""\.collectAsStateWithLifecycle\(\)""").findAll(route).count())
        assertTrue(route.contains("remember(viewModel) { viewModel.refreshUiState() }"))
        assertTrue(route.contains("LifecycleStartEffect(viewModel)"))
        assertFalse(Regex("""\bset(External\w*|ActiveTargetUid)\(|LaunchedEffect\(""").containsMatchIn(route))
        assertFalse(Regex("""val\s+\w+\s*:\s*PollenViewModel\s*=\s*metroViewModel""").containsMatchIn(shell))
        assertTrue(shell.contains("viewModel = metroViewModel<PollenViewModel>()"))
    }

    @Test
    fun `the header is Õietolm's own and survives process death`() {
        val handle = SavedStateHandle()
        viewModel(handle).setHeaderExpanded(true)

        val restored = viewModel(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))

        assertTrue(restored.refreshUiState().value.headerExpanded)
    }

    @Test
    fun `a first visit reuses what start-up loaded, and Refresh asks afresh`() = runTest(dispatcher) {
        var calls = 0
        var freshCalls = 0
        val counting = object : IPollenRepository by repository {
            override suspend fun getPollenData(range: String, station: PollenStation): List<PollenMeasurement> {
                calls++
                return repository.getPollenData(range, station)
            }

            override suspend fun getPollenDataFresh(range: String, station: PollenStation): List<PollenMeasurement> {
                calls++
                freshCalls++
                return repository.getPollenDataFresh(range, station)
            }
        }
        val shared = LoadMeasuredPollenUseCase(counting) { DateUtils.today() }
        shared(LoadMeasuredPollenUseCase.rangeOf(DateRangePreset.DAYS_30, null, DateUtils.today()), PollenStation.TALLINN)

        val viewModel = pollenViewModel(repository = counting, profileStore = profiles, contextRepo = context, sync = sync, loadMeasured = shared)
        settle()
        assertEquals(1, calls)
        assertTrue(viewModel.pollenState.value is PollenUiState.Success)

        viewModel.fetchPollenData()
        settle()
        assertEquals(2, calls)
        assertEquals("Refresh takes the fresh path", 1, freshCalls)
        assertFalse(viewModel.pollenState.value is PollenUiState.Error)
    }

    private companion object {
        const val CHILD = "kid"
    }
}
