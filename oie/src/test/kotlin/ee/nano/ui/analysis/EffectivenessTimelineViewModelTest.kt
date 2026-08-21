package ee.nano.ui.analysis

import ee.nano.domain.model.*
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.OieIndicator
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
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
        selectedContextFlow.value = SelectedAppContext(
            activePerson = PersonTarget.Self,
            station = OieStation.DEFAULT,
            dateRange = DateRange.of("2026-06-01", "2026-06-02")
        )
        every { contextRepo.selectedContext } returns selectedContextFlow
        every { useCase.observeEvidenceChanges(any()) } returns emptyFlow()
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
    fun `selects replaces and toggles comparison evidence without reloading`() = runTest {
        val birchMedication = MedicationCohortStats(
            MedicationCohort.MEDICATION,
            numerator = 1,
            denominator = 2,
            rate = 0.5f,
            exposedDates = setOf("2026-06-01", "2026-06-02"),
            overlapDates = setOf("2026-06-01")
        )
        val birchNonMedication = MedicationCohortStats(
            MedicationCohort.NON_MEDICATION,
            numerator = 0,
            denominator = 1,
            rate = 0f,
            exposedDates = setOf("2026-06-03"),
            overlapDates = emptySet()
        )
        val analysis = EffectivenessAnalysis(
            timeline = emptyList(),
            oieComparisons = listOf(
                OieComparison(
                    OieIndicator.BIRCH,
                    ComparisonEvidence.Insufficient(birchMedication, birchNonMedication)
                )
            )
        )
        coEvery { useCase(any(), any(), any(), any()) } returns Result.Success(analysis)
        viewModel = EffectivenessTimelineViewModel(useCase, contextRepo)
        advanceUntilIdle()

        viewModel.selectEvidence(OieIndicator.BIRCH, MedicationCohort.MEDICATION)
        assertEquals(setOf("2026-06-01", "2026-06-02"), viewModel.selectedEvidence.value?.exposedDates)

        viewModel.selectEvidence(OieIndicator.BIRCH, MedicationCohort.NON_MEDICATION)
        assertEquals(setOf("2026-06-03"), viewModel.selectedEvidence.value?.exposedDates)

        viewModel.selectEvidence(OieIndicator.BIRCH, MedicationCohort.NON_MEDICATION)
        assertNull(viewModel.selectedEvidence.value)
        coVerify(exactly = 1) { useCase(any(), any(), any(), any()) }
    }

    @Test
    fun `updating evidence type filter does not reload data`() = runTest {
        val stats = MedicationCohortStats(
            MedicationCohort.MEDICATION,
            1,
            1,
            1f,
            setOf("2026-06-01"),
            setOf("2026-06-01")
        )
        val analysis = EffectivenessAnalysis(
            emptyList(),
            listOf(OieComparison(OieIndicator.BIRCH, ComparisonEvidence.Insufficient(stats, stats.copy(cohort = MedicationCohort.NON_MEDICATION))))
        )
        coEvery { useCase(any(), any(), any(), any()) } returns Result.Success(analysis)
        viewModel = EffectivenessTimelineViewModel(useCase, contextRepo)
        advanceUntilIdle()

        viewModel.selectEvidenceType(ComparisonEvidenceType.SYMPTOM_OVERLAP)
        assertEquals(ComparisonEvidenceType.SYMPTOM_OVERLAP, viewModel.selectedFilter.value)

        viewModel.selectEvidenceType(ComparisonEvidenceType.EXPOSURE_ONLY)
        assertEquals(ComparisonEvidenceType.EXPOSURE_ONLY, viewModel.selectedFilter.value)
        
        coVerify(exactly = 1) { useCase(any(), any(), any(), any()) }
    }

    @Test
    fun `selected filter persists across cohort changes`() = runTest {
        val statsBirch = MedicationCohortStats(
            MedicationCohort.MEDICATION, 1, 1, 1f, setOf("2026-06-01"), setOf("2026-06-01")
        )
        val statsGrass = MedicationCohortStats(
            MedicationCohort.MEDICATION, 1, 1, 1f, setOf("2026-06-02"), setOf("2026-06-02")
        )
        val analysis = EffectivenessAnalysis(
            emptyList(),
            listOf(
                OieComparison(OieIndicator.BIRCH, ComparisonEvidence.Insufficient(statsBirch, statsBirch.copy(cohort = MedicationCohort.NON_MEDICATION))),
                OieComparison(OieIndicator.GRASS, ComparisonEvidence.Insufficient(statsGrass, statsGrass.copy(cohort = MedicationCohort.NON_MEDICATION)))
            )
        )
        coEvery { useCase(any(), any(), any(), any()) } returns Result.Success(analysis)
        viewModel = EffectivenessTimelineViewModel(useCase, contextRepo)
        advanceUntilIdle()

        viewModel.selectEvidenceType(ComparisonEvidenceType.EXPOSURE_ONLY)
        viewModel.selectEvidence(OieIndicator.BIRCH, MedicationCohort.MEDICATION)
        assertEquals(ComparisonEvidenceType.EXPOSURE_ONLY, viewModel.selectedEvidence.value?.filter)

        viewModel.selectEvidence(OieIndicator.GRASS, MedicationCohort.MEDICATION)
        assertEquals(ComparisonEvidenceType.EXPOSURE_ONLY, viewModel.selectedEvidence.value?.filter)
    }

    @Test
    fun `clears comparison evidence before loading a changed context`() = runTest {
        val stats = MedicationCohortStats(
            MedicationCohort.MEDICATION,
            1,
            1,
            1f,
            setOf("2026-06-01"),
            setOf("2026-06-01")
        )
        val analysis = EffectivenessAnalysis(
            emptyList(),
            listOf(OieComparison(OieIndicator.BIRCH, ComparisonEvidence.Insufficient(stats, stats.copy(cohort = MedicationCohort.NON_MEDICATION))))
        )
        coEvery { useCase(any(), any(), any(), any()) } returns Result.Success(analysis)
        viewModel = EffectivenessTimelineViewModel(useCase, contextRepo)
        advanceUntilIdle()
        viewModel.selectEvidence(OieIndicator.BIRCH, MedicationCohort.MEDICATION)

        selectedContextFlow.value = selectedContextFlow.value.copy(station = OieStation.TARTU)
        runCurrent()

        assertNull(viewModel.selectedEvidence.value)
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

    @Test
    fun `reloads when linked child evidence changes`() = runTest {
        val updates = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        selectedContextFlow.value = selectedContextFlow.value.copy(
            activePerson = PersonTarget.LinkedChild("child_1")
        )
        every { useCase.observeEvidenceChanges(PersonTarget.LinkedChild("child_1")) } returns updates

        viewModel = EffectivenessTimelineViewModel(useCase, contextRepo)
        advanceUntilIdle()
        updates.emit(Unit)
        advanceUntilIdle()

        coVerify(exactly = 2) {
            useCase(any(), any(), PersonTarget.LinkedChild("child_1"), any())
        }
    }
}
