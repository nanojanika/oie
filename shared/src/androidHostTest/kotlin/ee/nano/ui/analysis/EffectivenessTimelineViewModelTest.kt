package ee.nano.ui.analysis

import ee.nano.domain.analysis.FilterableEffectiveness
import ee.nano.domain.analysis.OverlapFilter
import ee.nano.domain.model.RemoteFetchException
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.domain.model.*
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.PollenIndicator
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
import ee.nano.testsupport.effectivenessTimelineViewModel
import ee.nano.testsupport.loadedEffectiveness
import ee.nano.ui.common.showsOwnRecords
import ee.nano.testsupport.stubAndroidLog
import ee.nano.testsupport.unstubAndroidLog
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class EffectivenessTimelineViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val useCase = mockk<GetEffectivenessTimelineUseCase>()
    private val contextRepo = mockk<ISelectedContextRepository>()

    private val selectedContextFlow = MutableStateFlow(
        SelectedAppContext(
            activePerson = PersonTarget.Self,
            station = PollenStation.DEFAULT,
            dateRange = DateRange.of("2026-06-01", "2026-06-02")
        )
    )

    private lateinit var viewModel: EffectivenessTimelineViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        selectedContextFlow.value = SelectedAppContext(
            activePerson = PersonTarget.Self,
            station = PollenStation.DEFAULT,
            dateRange = DateRange.of("2026-06-01", "2026-06-02")
        )
        every { contextRepo.selectedContext } returns selectedContextFlow
        every { useCase.observeEvidenceChanges(any()) } returns emptyFlow()
        coEvery { useCase.load(any(), any(), any(), any()) } returns loadedEffectiveness(EffectivenessAnalysis(emptyList(), emptyList()))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initially triggers loading and then success`() = runTest {
        val analysis = EffectivenessAnalysis(listOf(mockk<DailyEffectiveness>()), emptyList())
        coEvery { useCase.load(any(), any(), any(), any()) } returns loadedEffectiveness(analysis)

        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)

        assertEquals(EffectivenessTimelineUiState.Loading, viewModel.timelineState.value)

        advanceUntilIdle()

        assertTrue(viewModel.timelineState.value is EffectivenessTimelineUiState.Success)
        assertEquals(analysis, (viewModel.timelineState.value as EffectivenessTimelineUiState.Success).analysis)
    }

    @Test
    fun `re-triggers fetch when date range updates`() = runTest {
        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        advanceUntilIdle()

        val newRange = DateRange.of("2026-07-01", "2026-07-10")
        selectedContextFlow.value = selectedContextFlow.value.copy(dateRange = newRange)

        advanceUntilIdle()

        coVerify {
            useCase.load(startDate = "2026-07-01", endDate = "2026-07-10", target = any(), station = any())
        }
    }

    @Test
    fun `re-triggers fetch when active person updates`() = runTest {
        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        advanceUntilIdle()

        val newPerson = PersonTarget.LinkedChild("child_123")
        selectedContextFlow.value = selectedContextFlow.value.copy(activePerson = newPerson)

        advanceUntilIdle()

        coVerify {
            useCase.load(startDate = any(), endDate = any(), target = newPerson, station = any())
        }
    }

    @Test
    fun `reads the owner's evidence through the shared own-records rule`() = runTest {
        mockkStatic(PERSON_TARGET_IDS)
        try {
            every { PersonTarget.Self.showsOwnRecords() } returns false
            every { PersonTarget.LinkedChild("child_1").showsOwnRecords() } returns true
            viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
            advanceUntilIdle()

            coVerify(exactly = 0) { useCase.load(any(), any(), any(), any()) }
            assertEquals(EffectivenessTimelineUiState.Success(EffectivenessAnalysis(emptyList(), emptyList())), viewModel.timelineState.value)

            selectedContextFlow.value = selectedContextFlow.value.copy(activePerson = PersonTarget.LinkedChild("child_1"))
            advanceUntilIdle()
            coVerify(exactly = 1) { useCase.load(any(), any(), PersonTarget.Self, any()) }
            verify { useCase.observeEvidenceChanges(PersonTarget.Self) }
        } finally {
            unmockkStatic(PERSON_TARGET_IDS)
        }
    }

    @Test
    fun `with the real rule the owner's evidence is read for Self and another person's for them`() = runTest {
        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        advanceUntilIdle()
        selectedContextFlow.value = selectedContextFlow.value.copy(activePerson = PersonTarget.ManagedDependent("dep_1"))
        advanceUntilIdle()

        val targets = mutableListOf<PersonTarget>()
        coVerify { useCase.load(any(), any(), capture(targets), any()) }
        assertEquals(listOf(PersonTarget.Self, PersonTarget.ManagedDependent("dep_1")), targets)
    }

    @Test
    fun `re-triggers fetch when station updates`() = runTest {
        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        advanceUntilIdle()

        val newStation = PollenStation.TALLINN
        selectedContextFlow.value = selectedContextFlow.value.copy(station = newStation)

        advanceUntilIdle()

        coVerify {
            useCase.load(startDate = any(), endDate = any(), target = any(), station = newStation)
        }
    }

    @Test
    fun `clears selection immediately on context change`() = runTest {
        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        advanceUntilIdle()

        val day = mockk<DailyEffectiveness>()
        viewModel.selectDay(day)
        assertEquals(day, viewModel.selectedDay.value)

        selectedContextFlow.value = selectedContextFlow.value.copy(activePerson = PersonTarget.ManagedDependent("dep_1"))
        runCurrent()

        assertNull(viewModel.selectedDay.value)
    }

    @Test
    fun `a change of the monitored symptoms or the last measured day does not reload or clear the open day`() = runTest {
        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        advanceUntilIdle()
        val day = mockk<DailyEffectiveness>()
        viewModel.selectDay(day)

        selectedContextFlow.value = selectedContextFlow.value.copy(monitoredSymptomIds = setOf(3L))
        runCurrent()
        assertEquals(day, viewModel.selectedDay.value)
        selectedContextFlow.value = selectedContextFlow.value.copy(lastMeasuredDate = "2026-06-02")
        runCurrent()
        assertEquals(day, viewModel.selectedDay.value)
        advanceUntilIdle()

        assertTrue(viewModel.timelineState.value is EffectivenessTimelineUiState.Success)
        assertEquals(day, viewModel.selectedDay.value)
        coVerify(exactly = 1) { useCase.load(any(), any(), any(), any()) }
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
            pollenComparisons = listOf(
                PollenComparison(
                    PollenIndicator.BIRCH,
                    ComparisonEvidence.Comparable(birchMedication, birchNonMedication)
                )
            )
        )
        coEvery { useCase.load(any(), any(), any(), any()) } returns loadedEffectiveness(analysis)
        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        advanceUntilIdle()

        viewModel.selectEvidence(PollenIndicator.BIRCH, MedicationCohort.MEDICATION)
        assertEquals(setOf("2026-06-01", "2026-06-02"), viewModel.selectedEvidence.value?.exposedDates)

        viewModel.selectEvidence(PollenIndicator.BIRCH, MedicationCohort.NON_MEDICATION)
        assertEquals(setOf("2026-06-03"), viewModel.selectedEvidence.value?.exposedDates)

        viewModel.selectEvidence(PollenIndicator.BIRCH, MedicationCohort.NON_MEDICATION)
        assertNull(viewModel.selectedEvidence.value)
        coVerify(exactly = 1) { useCase.load(any(), any(), any(), any()) }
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
            listOf(PollenComparison(PollenIndicator.BIRCH, ComparisonEvidence.Comparable(stats, stats.copy(cohort = MedicationCohort.NON_MEDICATION))))
        )
        coEvery { useCase.load(any(), any(), any(), any()) } returns loadedEffectiveness(analysis)
        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        advanceUntilIdle()
        viewModel.selectEvidence(PollenIndicator.BIRCH, MedicationCohort.MEDICATION)

        selectedContextFlow.value = selectedContextFlow.value.copy(station = PollenStation.TARTU)
        runCurrent()

        assertNull(viewModel.selectedEvidence.value)
    }

    @Test
    fun `cancels previous load when context changes rapidly`() = runTest {
        val oldContext = SelectedAppContext(
            activePerson = PersonTarget.ManagedDependent("dep_1"),
            station = PollenStation.TARTU,
            dateRange = DateRange.of("2026-06-01", "2026-06-10")
        )
        val newContext = SelectedAppContext(
            activePerson = PersonTarget.LinkedChild("child_1"),
            station = PollenStation.PARNU,
            dateRange = DateRange.of("2026-07-01", "2026-07-05")
        )
        val oldAnalysis = EffectivenessAnalysis(listOf(mockk<DailyEffectiveness>()), emptyList())
        val newAnalysis = EffectivenessAnalysis(listOf(mockk<DailyEffectiveness>()), emptyList())
        val calls = mutableListOf<TimelineCall>()
        var oldLoadFinished = false
        coEvery { useCase.load(any(), any(), any(), any()) } coAnswers {
            val call = TimelineCall(firstArg(), secondArg(), thirdArg(), arg(3))
            calls += call
            if (call.target == oldContext.activePerson) {
                delay(1.seconds)
                oldLoadFinished = true
                loadedEffectiveness(oldAnalysis)
            } else {
                delay(100.milliseconds)
                loadedEffectiveness(newAnalysis)
            }
        }
        selectedContextFlow.value = oldContext

        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        val shown = mutableListOf<EffectivenessTimelineUiState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.timelineState.collect { shown += it } }
        advanceTimeBy(500.milliseconds)

        selectedContextFlow.value = newContext
        advanceUntilIdle()

        assertEquals(
            listOf(
                TimelineCall("2026-06-01", "2026-06-10", PersonTarget.ManagedDependent("dep_1"), PollenStation.TARTU),
                TimelineCall("2026-07-01", "2026-07-05", PersonTarget.LinkedChild("child_1"), PollenStation.PARNU)
            ),
            calls
        )
        assertEquals(EffectivenessTimelineUiState.Success(newAnalysis), viewModel.timelineState.value)
        assertTrue("the superseded load's result was shown: $shown", EffectivenessTimelineUiState.Success(oldAnalysis) !in shown)
        assertTrue("the superseded load ran to its end instead of being cancelled", !oldLoadFinished)
    }

    @Test
    fun `a period over a year shows range too long without running the use case`() = runTest {
        selectedContextFlow.value = selectedContextFlow.value.copy(dateRange = DateRange.of("2025-01-01", "2026-01-03"))

        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        advanceUntilIdle()

        assertTrue(viewModel.timelineState.value is EffectivenessTimelineUiState.RangeTooLong)
        coVerify(exactly = 0) { useCase.load(any(), any(), any(), any()) }
    }

    @Test
    fun `sets error state when use case fails with other error`() = runTest {
        coEvery { useCase.load(any(), any(), any(), any()) } returns Result.Error("Network error")

        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        advanceUntilIdle()

        assertTrue(viewModel.timelineState.value is EffectivenessTimelineUiState.Error)
        assertEquals("Network error", (viewModel.timelineState.value as EffectivenessTimelineUiState.Error).message)
    }

    @Test
    fun `an ohuseire 500 behind the error is kept so the blocks can say the failure is on the source's side`() = runTest {
        val cause = RemoteFetchException(
            RemoteErrorKind.SERVER,
            "Ohuseire fetch failed",
            RemoteFetchException(RemoteErrorKind.SERVER, "HTTP 500", httpStatus = 500)
        )
        coEvery { useCase.load(any(), any(), any(), any()) } returns Result.Error("Failed to fetch effectiveness analysis", cause)

        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        advanceUntilIdle()

        assertEquals(
            EffectivenessTimelineUiState.Error("Failed to fetch effectiveness analysis", sourceServerFailure = true),
            viewModel.timelineState.value
        )
    }

    @Test
    fun `an error that is not a 5xx from the source carries no source-side flag`() = runTest {
        val cause = RemoteFetchException(RemoteErrorKind.OFFLINE, "Network failure")
        coEvery { useCase.load(any(), any(), any(), any()) } returns Result.Error("offline", cause)

        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        advanceUntilIdle()

        assertEquals(EffectivenessTimelineUiState.Error("offline"), viewModel.timelineState.value)
    }

    @Test
    fun `synchronized evidence unavailability remains an error`() = runTest {
        val message = "Synchronized evidence is unavailable"
        selectedContextFlow.value = selectedContextFlow.value.copy(activePerson = PersonTarget.LinkedChild("child_1"))
        coEvery { useCase.load(any(), any(), any(), any()) } returns Result.Error(message)

        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        advanceUntilIdle()

        assertEquals(EffectivenessTimelineUiState.Error(message), viewModel.timelineState.value)
    }

    @Test
    fun `linked-person Enesetunne-only timeline remains successful`() = runTest {
        selectedContextFlow.value = selectedContextFlow.value.copy(activePerson = PersonTarget.LinkedChild("child_1"))
        val day = DailyEffectiveness(
            date = selectedContextFlow.value.dateRange.startIso!!,
            dominantPollen = null,
            pollenSeverity = PollenSeverity.NONE,
            hasSymptoms = true,
            hasMarkedDay = true,
            symptoms = emptyList(),
            isMedicationDay = false,
            medications = emptyList()
        )
        val analysis = EffectivenessAnalysis(listOf(day), emptyList())
        coEvery { useCase.load(any(), any(), any(), any()) } returns loadedEffectiveness(analysis)

        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        advanceUntilIdle()

        assertEquals(EffectivenessTimelineUiState.Success(analysis), viewModel.timelineState.value)
    }

    @Test
    fun `reloads when linked child evidence changes`() = runTest {
        val updates = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        selectedContextFlow.value = selectedContextFlow.value.copy(activePerson = PersonTarget.LinkedChild("child_1"))
        every { useCase.observeEvidenceChanges(PersonTarget.LinkedChild("child_1")) } returns updates

        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        advanceUntilIdle()
        updates.emit(Unit)
        advanceUntilIdle()

        coVerify(exactly = 2) {
            useCase.load(any(), any(), PersonTarget.LinkedChild("child_1"), any())
        }
    }

    @Test
    fun `a reload for changed evidence keeps the open day, re-read from the new timeline, without a loading state`() = runTest {
        val updates = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        every { useCase.observeEvidenceChanges(PersonTarget.Self) } returns updates
        val day = DailyEffectiveness(
            date = "2026-06-01",
            dominantPollen = null,
            pollenSeverity = PollenSeverity.NONE,
            hasSymptoms = false,
            symptoms = emptyList(),
            isMedicationDay = false,
            medications = emptyList()
        )
        coEvery { useCase.load(any(), any(), any(), any()) } returnsMany listOf(
            loadedEffectiveness(EffectivenessAnalysis(listOf(day), emptyList())),
            loadedEffectiveness(EffectivenessAnalysis(listOf(day.copy(hasSymptoms = true)), emptyList()))
        )
        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        advanceUntilIdle()
        viewModel.selectDay(day)
        val states = mutableListOf<EffectivenessTimelineUiState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.timelineState.collect { states += it } }

        updates.emit(Unit)
        advanceUntilIdle()

        assertEquals("the open day is the new timeline's", true, viewModel.selectedDay.value?.hasSymptoms)
        assertTrue("no loading state while the new timeline is computed", states.none { it is EffectivenessTimelineUiState.Loading })
    }

    @Test
    fun `a reload for changed evidence that fails or is incomplete keeps the shown timeline and the open day`() = runTest {
        stubAndroidLog()
        try {
            val updates = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
            every { useCase.observeEvidenceChanges(PersonTarget.Self) } returns updates
            val day = DailyEffectiveness(
                date = "2026-06-01",
                dominantPollen = null,
                pollenSeverity = PollenSeverity.NONE,
                hasSymptoms = true,
                symptoms = emptyList(),
                isMedicationDay = false,
                medications = emptyList()
            )
            val shown = EffectivenessTimelineUiState.Success(EffectivenessAnalysis(listOf(day), emptyList()))
            coEvery {
                useCase.load(any(), any(), any(), any())
            } returnsMany listOf(shown.let { loadedEffectiveness(it.analysis) }, Result.Error("offline"), Result.Loading)
            viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
            advanceUntilIdle()
            viewModel.selectDay(day)

            updates.emit(Unit)
            advanceUntilIdle()
            assertEquals("an error keeps the shown timeline", shown, viewModel.timelineState.value)
            assertEquals(day, viewModel.selectedDay.value)

            updates.emit(Unit)
            advanceUntilIdle()
            assertEquals("incomplete evidence keeps it too", shown, viewModel.timelineState.value)
            assertEquals(day, viewModel.selectedDay.value)
        } finally {
            unstubAndroidLog()
        }
    }

    private fun timelineDay(shownSymptom: Boolean = true) = DailyEffectiveness(
        date = "2026-06-01",
        dominantPollen = null,
        pollenSeverity = PollenSeverity.NONE,
        hasSymptoms = shownSymptom,
        symptoms = emptyList(),
        isMedicationDay = false,
        medications = emptyList()
    )

    @Test
    fun `a changed filter recalculates what was loaded, without a new load or a loading state, and keeps the open day`() = runTest {
        val every = EffectivenessAnalysis(listOf(timelineDay()), emptyList())
        val chosen = EffectivenessAnalysis(listOf(timelineDay(shownSymptom = false)), emptyList())
        coEvery { useCase.load(any(), any(), any(), any()) } returns
            Result.Success(FilterableEffectiveness { if (it.everySymptom) every else chosen })
        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        advanceUntilIdle()
        viewModel.selectDay(timelineDay())
        val states = mutableListOf<EffectivenessTimelineUiState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.timelineState.collect { states += it } }

        viewModel.filter = OverlapFilter(symptomIds = setOf(3L))
        advanceUntilIdle()

        assertEquals(listOf(every, chosen).map { EffectivenessTimelineUiState.Success(it) }, states)
        assertEquals(chosen.timeline.single(), viewModel.selectedDay.value)

        viewModel.filter = OverlapFilter()
        advanceUntilIdle()
        assertEquals(EffectivenessTimelineUiState.Success(every), viewModel.timelineState.value)
        coVerify(exactly = 1) { useCase.load(any(), any(), any(), any()) }
    }

    @Test
    fun `a new load is calculated with the filter chosen before it`() = runTest {
        val used = mutableListOf<OverlapFilter>()
        coEvery { useCase.load(any(), any(), any(), any()) } answers {
            Result.Success(
                FilterableEffectiveness {
                    used += it
                    EffectivenessAnalysis(emptyList(), emptyList())
                }
            )
        }
        val filter = OverlapFilter(courseIds = setOf(7L))
        viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
        viewModel.filter = filter
        advanceUntilIdle()
        selectedContextFlow.value = selectedContextFlow.value.copy(station = PollenStation.TARTU)
        advanceUntilIdle()

        assertEquals(filter, used.last())
        coVerify(exactly = 2) { useCase.load(any(), any(), any(), any()) }
    }

    @Test
    fun `a calculation that fails shows the error state`() = runTest {
        stubAndroidLog()
        try {
            coEvery { useCase.load(any(), any(), any(), any()) } returns Result.Success(FilterableEffectiveness { error("broken") })
            viewModel = effectivenessTimelineViewModel(getEffectivenessTimelineUseCase = useCase, contextRepo = contextRepo)
            advanceUntilIdle()

            assertTrue(viewModel.timelineState.value is EffectivenessTimelineUiState.Error)
        } finally {
            unstubAndroidLog()
        }
    }

    private companion object {
        const val PERSON_TARGET_IDS = "ee.nano.ui.common.PersonTargetIdsKt"
    }

    private data class TimelineCall(val startDate: String, val endDate: String, val target: PersonTarget, val station: PollenStation)
}
