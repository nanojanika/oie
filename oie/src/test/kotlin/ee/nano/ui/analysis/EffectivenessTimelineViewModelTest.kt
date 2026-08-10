package ee.nano.ui.analysis

import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.Result
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.enum.OieStation
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.assertEquals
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
        coEvery { useCase(any(), any(), any(), any()) } returns Result.Success(emptyList())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initially triggers loading and then success`() = runTest {
        val timeline = listOf(mockk<DailyEffectiveness>())
        coEvery { useCase(any(), any(), any(), any()) } returns Result.Success(timeline)

        viewModel = EffectivenessTimelineViewModel(useCase, contextRepo)
        
        assertEquals(EffectivenessTimelineUiState.Loading, viewModel.uiState.value)

        advanceUntilIdle()

        assertTrue(viewModel.uiState.value is EffectivenessTimelineUiState.Success)
        assertEquals(timeline, (viewModel.uiState.value as EffectivenessTimelineUiState.Success).timeline)
    }

    @Test
    fun `re-triggers fetch when date range updates`() = runTest {
        viewModel = EffectivenessTimelineViewModel(useCase, contextRepo)
        advanceUntilIdle()

        val newRange = DateRange.of("2026-07-01", "2026-07-10")
        selectedContextFlow.value = selectedContextFlow.value.copy(dateRange = newRange)
        
        advanceUntilIdle()

        coVerify { 
            useCase(startDate = "2026-07-01", endDate = "2026-07-10", any(), any()) 
        }
    }

    @Test
    fun `sets error state when use case fails`() = runTest {
        coEvery { useCase(any(), any(), any(), any()) } returns Result.Error("Network error")

        viewModel = EffectivenessTimelineViewModel(useCase, contextRepo)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value is EffectivenessTimelineUiState.Error)
        assertEquals("Network error", (viewModel.uiState.value as EffectivenessTimelineUiState.Error).message)
    }

    @Test
    fun `retry cancels existing job and re-triggers observation`() = runTest {
        viewModel = EffectivenessTimelineViewModel(useCase, contextRepo)
        advanceUntilIdle()
        
        viewModel.retry()
        advanceUntilIdle()
        
        coVerify(exactly = 2) { useCase(any(), any(), any(), any()) }
    }
}
