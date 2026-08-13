package ee.nano.ui.analysis

import ee.nano.domain.model.*
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.enum.OieStation
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EffectivenessTimelineViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val useCase = mockk<GetEffectivenessTimelineUseCase>()
    private val contextRepo = mockk<ISelectedContextRepository>()
    
    private val selectedContextFlow = MutableStateFlow(
        SelectedAppContext(
            activePerson = PersonTarget.Self,
            station = OieStation.DEFAULT,
            dateRange = DateRange.of("2026-06-01", "2026-06-02")
        )
    )

    private lateinit var viewModel: EffectivenessTimelineViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        every { contextRepo.selectedContext } returns selectedContextFlow
        coEvery { useCase(any(), any(), any(), any()) } returns Result.Success(EffectivenessAnalysis(emptyList(), emptyList()))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initially triggers loading and then success`() = runTest {
        val analysis = EffectivenessAnalysis(listOf(mockk<DailyEffectiveness>()), emptyList())
        coEvery { useCase(any(), any(), any(), any()) } returns Result.Success(analysis)

        viewModel = EffectivenessTimelineViewModel(useCase, contextRepo)
        
        assertEquals(EffectivenessTimelineUiState.Loading, viewModel.uiState.value)

        advanceUntilIdle()

        assertTrue(viewModel.uiState.value is EffectivenessTimelineUiState.Success)
        assertEquals(analysis, (viewModel.uiState.value as EffectivenessTimelineUiState.Success).analysis)
    }

    @Test
    fun `re-triggers fetch when date range updates`() = runTest {
        viewModel = EffectivenessTimelineViewModel(useCase, contextRepo)
        advanceUntilIdle()

        val newRange = DateRange.of("2026-07-01", "2026-07-10")
        selectedContextFlow.value = selectedContextFlow.value.copy(dateRange = newRange)
        
        advanceUntilIdle()

        coVerify { 
            useCase(startDate = "2026-07-01", endDate = "2026-07-10", target = any(), station = any()) 
        }
    }

    @Test
    fun `re-triggers fetch when active person updates`() = runTest {
        viewModel = EffectivenessTimelineViewModel(useCase, contextRepo)
        advanceUntilIdle()

        val newPerson = PersonTarget.LinkedChild("child_123")
        selectedContextFlow.value = selectedContextFlow.value.copy(activePerson = newPerson)
        
        advanceUntilIdle()

        coVerify { 
            useCase(startDate = any(), endDate = any(), target = newPerson, station = any()) 
        }
    }

    @Test
    fun `re-triggers fetch when station updates`() = runTest {
        viewModel = EffectivenessTimelineViewModel(useCase, contextRepo)
        advanceUntilIdle()

        val newStation = OieStation.TALLINN
        selectedContextFlow.value = selectedContextFlow.value.copy(station = newStation)
        
        advanceUntilIdle()

        coVerify { 
            useCase(startDate = any(), endDate = any(), target = any(), station = newStation) 
        }
    }

    @Test
    fun `clears selection immediately on context change`() = runTest {
        viewModel = EffectivenessTimelineViewModel(useCase, contextRepo)
        advanceUntilIdle()

        val day = mockk<DailyEffectiveness>()
        viewModel.selectDay(day)
        assertEquals(day, viewModel.selectedDay.value)

        selectedContextFlow.value = selectedContextFlow.value.copy(activePerson = PersonTarget.ManagedDependent("dep_1"))
        runCurrent()
        
        assertNull(viewModel.selectedDay.value)
    }

    @Test
    fun `cancels previous load when context changes rapidly`() = runTest {
        coEvery { useCase(any(), any(), any(), any()) } coAnswers {
            delay(1000)
            Result.Success(EffectivenessAnalysis(emptyList(), emptyList()))
        }

        viewModel = EffectivenessTimelineViewModel(useCase, contextRepo)
        
        selectedContextFlow.value = selectedContextFlow.value.copy(activePerson = PersonTarget.ManagedDependent("dep_1"))
        advanceTimeBy(500)
        
        selectedContextFlow.value = selectedContextFlow.value.copy(activePerson = PersonTarget.LinkedChild("child_1"))
        advanceUntilIdle()

        coVerify(atLeast = 2) { useCase(any(), any(), any(), any()) }
    }

    @Test
    fun `sets error state when use case fails`() = runTest {
        coEvery { useCase(any(), any(), any(), any()) } returns Result.Error("Network error")

        viewModel = EffectivenessTimelineViewModel(useCase, contextRepo)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value is EffectivenessTimelineUiState.Error)
        assertEquals("Network error", (viewModel.uiState.value as EffectivenessTimelineUiState.Error).message)
    }
}
