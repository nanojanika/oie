package ee.nano.ui.analysis

import android.util.Log
import ee.nano.domain.enum.ForecastDisposition
import ee.nano.domain.repository.IAnalysisRunner
import ee.nano.testsupport.recordingAppLog
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.model.OieForecastSpecies
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import org.junit.Assert.assertFalse
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.usecase.GetMergedOieDataUseCase
import ee.nano.domain.usecase.MultiStationOie
import io.mockk.coEvery
import io.mockk.clearMocks
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.slot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.correlationViewModel

@OptIn(ExperimentalCoroutinesApi::class)
class CorrelationViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val diaryEntries = mockk<IDiaryEntryRepository>()
    private val medications = FakeMedicationRepository()
    private val symptomCatalog = mockk<ISymptomCatalogRepository>()
    private val dayMarks = mockk<IDayMarkRepository>()
    private val getMergedOieData = mockk<GetMergedOieDataUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
        every { Log.w(any(), any<String>(), any()) } returns 0
        coEvery { getMergedOieData(any(), any(), any(), any()) } returns emptyList()
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns
            MultiStationOie(emptyMap(), emptySet())
        coEvery { diaryEntries.getEntriesInRange(any(), any(), null) } returns emptyList()
        coEvery { symptomCatalog.getAllSymptomsOnce() } returns emptyList()
        coEvery { diaryEntries.getDiarySymptomsInRange(any(), any(), null) } returns emptyList()
        coEvery { diaryEntries.getAllergensInRange(any(), any(), null) } returns emptyList()
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } returns emptyList()
        coEvery { dayMarks.getQuickMarksInRange(any(), any(), null) } returns emptyList()
        coEvery { diaryEntries.hasAnyDiaryData(null) } returns false
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkStatic(Log::class)
    }

    private class CountingRunner : IAnalysisRunner {
        var runs = 0
        override suspend fun <T> compute(block: suspend () -> T): T = block().also { runs++ }
    }

    @Test
    fun `the analysis runs through the analysis runner, off Main`() = runTest {
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } coAnswers {
            listOf(symptomMark(date = firstArg(), stationId = OieStation.TARTU.id))
        }
        val analysis = CountingRunner()
        val viewModel = correlationViewModel(
            diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications,
            getMergedOieData = getMergedOieData, analysisRunner = analysis,
        )
        advanceUntilIdle()
        val before = analysis.runs

        viewModel.setDateRange("2026-08-30", "2026-09-01")
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value is CorrelationUiState.Ready)
        assertEquals("the load's analysis went through the runner", before + 1, analysis.runs)
    }

    @Test
    fun `a period over a year shows the range message and reads nothing for it`() = runTest {
        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)

        viewModel.setDateRange("2025-01-01", "2026-01-03")
        advanceUntilIdle()

        assertEquals(CorrelationUiState.RangeTooLong, viewModel.uiState.value)
        coVerify(exactly = 0) { diaryEntries.getEntriesInRange("2025-01-01", any(), any()) }
    }

    @Test
    fun `local marked day-only evidence in queried range is ready`() = runTest {
        val start = "2026-08-30"
        val end = "2026-09-01"
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } coAnswers {
            listOf(symptomMark(date = firstArg(), stationId = OieStation.TARTU.id))
        }

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(start, end)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is CorrelationUiState.Ready)
        assertEquals(1, (state as CorrelationUiState.Ready).result.markedDayCount)
        assertEquals(setOf(start), viewModel.symptomMarkedDates.value)
        coVerify(atLeast = 1) { dayMarks.getSymptomMarksInRange(start, end, null) }
    }

    @Test
    fun `local marked day query failure is recoverable error`() = runTest {
        val failure = IllegalStateException("mark query failed")
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } throws failure

        recordingAppLog { lines ->
            val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
            advanceUntilIdle()

            assertEquals(CorrelationUiState.Error, viewModel.uiState.value)
            assertTrue(lines.any { it.priority == Log.WARN && it.error === failure })
        }
    }

    @Test
    fun `station set is derived from the records not from the selected station`() = runTest {
        val start = "2026-08-30"
        val end = "2026-09-01"
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } coAnswers {
            listOf(symptomMark(date = firstArg(), stationId = OieStation.TARTU.id))
        }

        val stations = slot<Collection<OieStation>>()
        coEvery {
            getMergedOieData.forStations(any(), any(), any(), capture(stations))
        } returns MultiStationOie(mapOf(OieStation.TARTU to emptyList()), emptySet())

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(start, end)
        advanceUntilIdle()

        assertEquals(setOf(OieStation.TARTU), stations.captured.toSet())
        assertTrue(
            "a city with no record must not be fetched",
            OieStation.KURESSAARE !in stations.captured
        )
    }

    @Test
    fun `records spanning three cities are all retrieved`() = runTest {
        val start = "2026-08-30"
        val end = "2026-09-01"
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = start, stationId = OieStation.TALLINN.id),
            symptomMark(date = "2026-08-31", stationId = OieStation.TARTU.id),
            symptomMark(date = end, stationId = OieStation.PARNU.id)
        )

        val stations = slot<Collection<OieStation>>()
        coEvery {
            getMergedOieData.forStations(any(), any(), any(), capture(stations))
        } returns MultiStationOie(emptyMap(), emptySet())

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(start, end)
        advanceUntilIdle()

        assertEquals(
            setOf(OieStation.TALLINN, OieStation.TARTU, OieStation.PARNU),
            stations.captured.toSet()
        )
    }

    @Test
    fun `several records in one city ask for that city once`() = runTest {
        val start = "2026-08-30"
        val end = "2026-09-01"
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = start, stationId = OieStation.TARTU.id),
            symptomMark(date = "2026-08-31", stationId = OieStation.TARTU.id),
            symptomMark(date = end, stationId = OieStation.TARTU.id)
        )

        val stations = slot<Collection<OieStation>>()
        coEvery {
            getMergedOieData.forStations(any(), any(), any(), capture(stations))
        } returns MultiStationOie(mapOf(OieStation.TARTU to emptyList()), emptySet())

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(start, end)
        advanceUntilIdle()

        assertEquals(1, stations.captured.toSet().size)
        assertEquals(setOf(OieStation.TARTU), stations.captured.toSet())
    }

    @Test
    fun `the single-station entry point is no longer used for the overlaps`() = runTest {
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = "2026-08-30", stationId = OieStation.TARTU.id)
        )

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange("2026-08-30", "2026-09-01")
        advanceUntilIdle()

        coVerify(exactly = 0) { getMergedOieData(any(), any(), any(), any()) }
        coVerify(atLeast = 1) { getMergedOieData.forStations(any(), any(), any(), any()) }
    }


    @Test
    fun `the station-keyed pollen map reaches the analyzer intact`() = runTest {
        val day = "2026-08-30"
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TARTU.id)
        )
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns
            MultiStationOie(
                perStation = mapOf(
                    OieStation.TARTU to listOf(
                        OieMeasurement(
                            measured = "$day 10:00:00",
                            value = "80",
                            station = OieStation.TARTU.id,
                            indicator = OieIndicator.BIRCH.id
                        )
                    ),
                    OieStation.TALLINN to listOf(
                        OieMeasurement(
                            measured = "$day 10:00:00",
                            value = "0",
                            station = OieStation.TALLINN.id,
                            indicator = OieIndicator.BIRCH.id
                        )
                    )
                ),
                failedStations = emptySet()
            )

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(day, day)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is CorrelationUiState.Ready)
        val result = (state as CorrelationUiState.Ready).result

        val birch = result.markedDayCorrelations.single { it.indicatorId == OieIndicator.BIRCH.id }
        assertEquals("the Tartu mark must be scored against Tartu's air", 1, birch.overlapCount)
        assertEquals(80f, birch.markedDayAvg, 0.001f)
    }


    private fun birchAt(station: OieStation, date: String, value: String) =
        OieMeasurement(
            measured = "$date 10:00:00",
            value = value,
            station = station.id,
            indicator = OieIndicator.BIRCH.id
        )

    @Test
    fun `a failed city is named and its records are reported as excluded`() = runTest {
        val day = "2026-08-30"
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TALLINN.id),
            symptomMark(date = day, stationId = OieStation.TARTU.id)
        )
        coEvery { diaryEntries.getEntriesInRange(any(), any(), null) } returns listOf(
            DiaryEntry(id = 7, date = day, overallSeverity = 8, stationId = OieStation.TARTU.id)
        )
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns
            MultiStationOie(
                perStation = mapOf(OieStation.TALLINN to listOf(birchAt(OieStation.TALLINN, day, "80"))),
                failedStations = setOf(OieStation.TARTU)
            )

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(day, day)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue("a partial answer is still an answer", state is CorrelationUiState.Ready)
        state as CorrelationUiState.Ready

        assertEquals(setOf(OieStation.TARTU), state.unavailableStations)
        assertEquals(2, state.excludedRecordCount)
        assertEquals(1, state.result.markedDayCount)
        assertEquals(0, state.result.totalEntries)

        val birch = state.result.markedDayCorrelations.single { it.indicatorId == OieIndicator.BIRCH.id }
        assertEquals(1, birch.overlapCount)
        assertEquals(80f, birch.markedDayAvg, 0.001f)
    }

    @Test
    fun `a mark held both locally and in the remote copy is excluded once`() = runTest {
        val day = "2026-08-30"
        val tartuMark = symptomMark(date = day, stationId = OieStation.TARTU.id)
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TALLINN.id),
            tartuMark
        )
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns
            MultiStationOie(
                perStation = mapOf(OieStation.TALLINN to listOf(birchAt(OieStation.TALLINN, day, "80"))),
                failedStations = setOf(OieStation.TARTU)
            )

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(day, day)
        viewModel.setOwnRemoteData(listOf(tartuMark), emptyList(), emptyList(), emptyList())
        advanceUntilIdle()

        val state = viewModel.uiState.value as CorrelationUiState.Ready
        assertEquals(1, state.excludedRecordCount)
    }

    @Test
    fun `an emoji quick mark neither adds a city to fetch nor counts as excluded`() = runTest {
        val day = "2026-08-30"
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TALLINN.id)
        )
        val requested = slot<Collection<OieStation>>()
        coEvery { getMergedOieData.forStations(any(), any(), any(), capture(requested)) } returns
            MultiStationOie(
                perStation = mapOf(OieStation.TALLINN to listOf(birchAt(OieStation.TALLINN, day, "80"))),
                failedStations = emptySet()
            )

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(day, day)
        advanceUntilIdle()

        assertEquals(setOf(OieStation.TALLINN), requested.captured.toSet())
        coVerify(exactly = 0) { dayMarks.getQuickMarksInRange(any(), any(), any()) }
    }

    @Test
    fun `when every city fails the screen shows the error state, not an empty answer`() = runTest {
        val day = "2026-08-30"
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TARTU.id)
        )
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns
            MultiStationOie(perStation = emptyMap(), failedStations = setOf(OieStation.TARTU))

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(day, day)
        advanceUntilIdle()

        assertTrue(
            "expected Error, got ${viewModel.uiState.value}",
            viewModel.uiState.value is CorrelationUiState.Error
        )
    }

    @Test
    fun `when no city fails the state carries no caveat at all`() = runTest {
        val day = "2026-08-30"
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TALLINN.id)
        )
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns
            MultiStationOie(
                perStation = mapOf(OieStation.TALLINN to listOf(birchAt(OieStation.TALLINN, day, "80"))),
                failedStations = emptySet()
            )

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(day, day)
        advanceUntilIdle()

        val state = viewModel.uiState.value as CorrelationUiState.Ready
        assertTrue(state.unavailableStations.isEmpty())
        assertEquals(0, state.excludedRecordCount)
    }

    @Test
    fun `excluded count ignores the records of cities that succeeded`() = runTest {
        val day = "2026-08-30"
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TALLINN.id),
            symptomMark(date = day, stationId = OieStation.TALLINN.id),
            symptomMark(date = day, stationId = OieStation.PARNU.id)
        )
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns
            MultiStationOie(
                perStation = mapOf(OieStation.TALLINN to listOf(birchAt(OieStation.TALLINN, day, "80"))),
                failedStations = setOf(OieStation.PARNU)
            )

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(day, day)
        advanceUntilIdle()

        val state = viewModel.uiState.value as CorrelationUiState.Ready
        assertEquals(1, state.excludedRecordCount)
    }

    @Test
    fun `a failed city contributes no overlap even when its forecast would have covered the day`() = runTest {
        val day = "2026-08-30"
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TARTU.id),
            symptomMark(date = day, stationId = OieStation.TALLINN.id)
        )

        val realUseCase = GetMergedOieDataUseCase(
            FailingForTartuRepository(day),
            TartuForecastRepository(day)
        )
        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = realUseCase)
        viewModel.setDateRange(day, day)
        advanceUntilIdle()

        val state = viewModel.uiState.value as CorrelationUiState.Ready
        assertEquals(setOf(OieStation.TARTU), state.unavailableStations)
        assertEquals(1, state.excludedRecordCount)

        val birch = state.result.markedDayCorrelations.single { it.indicatorId == OieIndicator.BIRCH.id }
        assertEquals(1, birch.overlapCount)
        assertEquals(30f, birch.markedDayAvg, 0.001f)
    }

    @Test
    fun `the unavailable message is grammatical at a count of one`() {
        val single = String.format(
            AppStrings.get("analysis.overlaps_location_unavailable", AppLanguage.ET),
            OieStation.TARTU.name(AppLanguage.ET),
            1
        )
        assertTrue("the city must be named: $single", single.contains("Tartu"))
        assertTrue("the count must be stated: $single", single.endsWith("Välja jäi kirjeid: 1."))
        assertTrue(
            "the message must say the figures are partial: $single",
            single.contains("osalised")
        )
        assertFalse("ungrammatical numeral agreement: $single", single.contains("1 kirjet"))

        val plural = String.format(
            AppStrings.get("analysis.overlaps_location_unavailable", AppLanguage.ET),
            OieStation.TARTU.name(AppLanguage.ET),
            21
        )
        assertEquals(
            single.replace("Välja jäi kirjeid: 1", ""),
            plural.replace("Välja jäi kirjeid: 21", "")
        )
    }

    @Test
    fun `several failed cities are all named`() = runTest {
        val day = "2026-08-30"
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TALLINN.id),
            symptomMark(date = day, stationId = OieStation.TARTU.id),
            symptomMark(date = day, stationId = OieStation.PARNU.id)
        )
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns
            MultiStationOie(
                perStation = mapOf(OieStation.TALLINN to listOf(birchAt(OieStation.TALLINN, day, "80"))),
                failedStations = setOf(OieStation.TARTU, OieStation.PARNU)
            )

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(day, day)
        advanceUntilIdle()

        val state = viewModel.uiState.value as CorrelationUiState.Ready
        assertEquals(setOf(OieStation.TARTU, OieStation.PARNU), state.unavailableStations)
        assertEquals(2, state.excludedRecordCount)
    }

    private val allergenDay = "2026-08-30"
    private val dependentUid = "dependent-uid"
    private val linkedChildUid = "linked-child-uid"

    private fun stubOwnerAndDependentAllergens() {
        coEvery { diaryEntries.getEntriesInRange(any(), any(), null) } returns listOf(
            DiaryEntry(id = 1, date = allergenDay, overallSeverity = 5, stationId = OieStation.TALLINN.id)
        )
        coEvery { diaryEntries.getAllergensInRange(any(), any(), null) } returns listOf(
            AllergenEntry(id = 10, diaryEntryId = 1, name = "Kass", category = AllergenCategory.ANIMAL)
        )
        coEvery { diaryEntries.getEntriesInRange(any(), any(), dependentUid) } returns listOf(
            DiaryEntry(id = 2, date = allergenDay, overallSeverity = 5, stationId = OieStation.TALLINN.id, targetUid = dependentUid)
        )
        coEvery { diaryEntries.getAllergensInRange(any(), any(), dependentUid) } returns listOf(
            AllergenEntry(id = 20, diaryEntryId = 2, name = "Maapähkel", category = AllergenCategory.FOOD)
        )
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), dependentUid) } returns emptyList()
        coEvery { diaryEntries.getDiarySymptomsInRange(any(), any(), dependentUid) } returns emptyList()
    }

    private fun allergenNames(viewModel: CorrelationViewModel): List<String> {
        val state = viewModel.uiState.value
        assertTrue("expected Ready, got $state", state is CorrelationUiState.Ready)
        return (state as CorrelationUiState.Ready).result.allergenFrequency.map { it.first }
    }

    @Test
    fun `viewing the owner counts only the owner's allergens`() = runTest {
        stubOwnerAndDependentAllergens()

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(allergenDay, allergenDay)
        advanceUntilIdle()

        assertEquals(listOf("Kass"), allergenNames(viewModel))
        coVerify(exactly = 0) { diaryEntries.getAllergensInRange(any(), any(), dependentUid) }
    }

    @Test
    fun `viewing a dependent counts only that dependent's allergens`() = runTest {
        stubOwnerAndDependentAllergens()

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(allergenDay, allergenDay)
        viewModel.setActiveTargetUid(dependentUid)
        advanceUntilIdle()

        assertEquals(listOf("Maapähkel"), allergenNames(viewModel))
        coVerify(atLeast = 1) { diaryEntries.getAllergensInRange(allergenDay, allergenDay, dependentUid) }
    }

    @Test
    fun `own data hidden loads no local allergens`() = runTest {
        stubOwnerAndDependentAllergens()

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(allergenDay, allergenDay)
        viewModel.setShowOwnData(false)
        viewModel.setExternalSymptomData(
            listOf(symptomMark(date = allergenDay, stationId = OieStation.TALLINN.id)),
            emptyMap()
        )
        advanceUntilIdle()

        assertTrue(allergenNames(viewModel).isEmpty())
        coVerify(exactly = 0) { diaryEntries.getAllergensInRange(any(), any(), any()) }
    }

    @Test
    fun `own data hidden loads no local diary symptoms`() = runTest {
        stubOwnerAndDependentAllergens()
        coEvery { symptomCatalog.getAllSymptomsOnce() } returns listOf(SymptomRecord(id = 5, nameEt = "Nohu", icon = "🤧"))
        coEvery { diaryEntries.getDiarySymptomsInRange(any(), any(), null) } returns listOf(
            DiarySymptom(diaryEntryId = 1, symptomId = 5)
        )

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(allergenDay, allergenDay)
        viewModel.setShowOwnData(false)
        viewModel.setExternalSymptomData(
            listOf(symptomMark(date = allergenDay, stationId = OieStation.TALLINN.id)),
            emptyMap()
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value as CorrelationUiState.Ready
        assertTrue(state.result.symptomFrequency.isEmpty())
        coVerify(exactly = 0) { diaryEntries.getDiarySymptomsInRange(any(), any(), any()) }
    }

    @Test
    fun `viewing a linked child counts the child's synced allergens and none of the owner's`() = runTest {
        stubOwnerAndDependentAllergens()
        coEvery { diaryEntries.getEntriesInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { diaryEntries.getAllergensInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { diaryEntries.getDiarySymptomsInRange(any(), any(), linkedChildUid) } returns emptyList()

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(allergenDay, allergenDay)
        viewModel.setExternalSymptomData(
            marks = emptyList(),
            diaryDetailsByPerson = mapOf(
                linkedChildUid to listOf(
                    childDetail(
                        DiaryEntry(id = 3, date = allergenDay, overallSeverity = 5, stationId = OieStation.TALLINN.id),
                        allergens = listOf(AllergenEntry(diaryEntryId = 3, name = "Tolmulest", category = AllergenCategory.DUST))
                    )
                )
            )
        )
        viewModel.setActiveTargetUid(linkedChildUid)
        advanceUntilIdle()

        assertEquals(listOf("Tolmulest"), allergenNames(viewModel))
        coVerify(exactly = 0) { diaryEntries.getAllergensInRange(any(), any(), null) }
        coVerify(atLeast = 1) { diaryEntries.getAllergensInRange(allergenDay, allergenDay, linkedChildUid) }
    }

    @Test
    fun `a linked child's synced marks and entries decide the cities to fetch`() = runTest {
        coEvery { diaryEntries.getEntriesInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { diaryEntries.getAllergensInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { diaryEntries.getDiarySymptomsInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { dayMarks.getQuickMarksInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { diaryEntries.hasAnyDiaryData(linkedChildUid) } returns false
        val stations = mutableListOf<Collection<OieStation>>()
        coEvery { getMergedOieData.forStations(any(), any(), any(), capture(stations)) } returns
            MultiStationOie(emptyMap(), emptySet())

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(allergenDay, allergenDay)
        viewModel.setExternalSymptomData(
            marks = listOf(SymptomMark(date = allergenDay, targetUid = linkedChildUid, stationId = OieStation.PARNU.id)),
            diaryDetailsByPerson = mapOf(
                linkedChildUid to listOf(
                    childDetail(DiaryEntry(id = 3, date = allergenDay, overallSeverity = 5, stationId = OieStation.JOHVI.id))
                )
            )
        )
        viewModel.setActiveTargetUid(linkedChildUid)
        advanceUntilIdle()

        assertEquals(setOf(OieStation.PARNU, OieStation.JOHVI), stations.last().toSet())
    }

    private fun allergenCounts(viewModel: CorrelationViewModel): Map<String, Int> {
        val state = viewModel.uiState.value
        assertTrue("expected Ready, got $state", state is CorrelationUiState.Ready)
        return (state as CorrelationUiState.Ready).result.allergenFrequency.associate { it.first to it.third }
    }

    private fun stubLinkedChildLocalRows(
        entries: List<DiaryEntry> = emptyList(),
        allergens: List<AllergenEntry> = emptyList()
    ) {
        coEvery { diaryEntries.getEntriesInRange(any(), any(), linkedChildUid) } returns entries
        coEvery { diaryEntries.getAllergensInRange(any(), any(), linkedChildUid) } returns allergens
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { diaryEntries.getDiarySymptomsInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { diaryEntries.hasAnyDiaryData(linkedChildUid) } returns false
    }

    private fun tallinnOkTartuFailed(day: String) =
        MultiStationOie(
            perStation = mapOf(OieStation.TALLINN to listOf(birchAt(OieStation.TALLINN, day, "80"))),
            failedStations = setOf(OieStation.TARTU)
        )

    @Test
    fun `a superseded load cannot overwrite the newer answer`() = runTest {
        val day = "2026-08-30"
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TALLINN.id)
        )
        val olderRunReleased = CompletableDeferred<Unit>()
        var calls = 0
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } coAnswers {
            calls++
            if (calls == 1) {
                olderRunReleased.await()
                MultiStationOie(emptyMap(), setOf(OieStation.TALLINN))
            } else {
                MultiStationOie(
                    mapOf(OieStation.TALLINN to listOf(birchAt(OieStation.TALLINN, day, "80"))),
                    emptySet()
                )
            }
        }

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(day, day)
        advanceUntilIdle()
        assertEquals("the older run is still waiting", CorrelationUiState.Loading, viewModel.uiState.value)

        viewModel.loadCorrelation()
        advanceUntilIdle()
        olderRunReleased.complete(Unit)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue("the newer Ready must survive, got $state", state is CorrelationUiState.Ready)
        assertEquals(2, calls)
    }

    @Test
    fun `own remote data is hidden when Minu is off`() = runTest {
        val day = "2026-08-30"
        val stations = mutableListOf<Collection<OieStation>>()
        coEvery { getMergedOieData.forStations(any(), any(), any(), capture(stations)) } returns
            MultiStationOie(emptyMap(), emptySet())

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(day, day)
        viewModel.setShowOwnData(false)
        viewModel.setOwnRemoteData(
            marks = listOf(symptomMark(date = day, stationId = OieStation.TARTU.id)),
            medicationEntries = emptyList(),
            medicationRecords = emptyList(),
            diaryDetails = listOf(
                childDetail(DiaryEntry(id = 5, date = day, overallSeverity = 5, stationId = OieStation.PARNU.id))
            )
        )
        advanceUntilIdle()

        assertEquals(CorrelationUiState.Empty(false), viewModel.uiState.value)
        assertTrue(viewModel.symptomMarkedDates.value.isEmpty())
        assertTrue("no city is fetched for hidden records", stations.isEmpty())
    }

    @Test
    fun `clearing the own remote data drops it from Kattuvused`() = runTest {
        val day = "2026-08-30"
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns
            MultiStationOie(emptyMap(), emptySet())

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(day, day)
        viewModel.setOwnRemoteData(
            marks = listOf(symptomMark(date = day, stationId = OieStation.TALLINN.id)),
            medicationEntries = listOf(MedicationEntry(id = 70, medicationId = 7, startDate = day)),
            medicationRecords = listOf(MedicationRecord(id = 7, name = "Ninasprei")),
            diaryDetails = emptyList()
        )
        advanceUntilIdle()
        assertEquals(1, (viewModel.uiState.value as CorrelationUiState.Ready).result.markedDayCount)

        viewModel.clearOwnRemoteData()
        advanceUntilIdle()
        assertTrue(viewModel.symptomMarkedDates.value.isEmpty())
        assertEquals(CorrelationUiState.Empty(false), viewModel.uiState.value)

        clearMocks(diaryEntries, dayMarks, answers = false)
        viewModel.clearOwnRemoteData()
        advanceUntilIdle()
        coVerify(exactly = 0) { dayMarks.getSymptomMarksInRange(any(), any(), any()) }
    }

    @Test
    fun `own remote data counts for the owner and not while another person is viewed`() = runTest {
        val day = "2026-08-30"
        stubOwnerAndDependentAllergens()
        val stations = mutableListOf<Collection<OieStation>>()
        coEvery { getMergedOieData.forStations(any(), any(), any(), capture(stations)) } returns
            MultiStationOie(emptyMap(), emptySet())

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(day, day)
        viewModel.setOwnRemoteData(
            marks = listOf(symptomMark(date = day, stationId = OieStation.TARTU.id)),
            medicationEntries = listOf(MedicationEntry(id = 70, medicationId = 7, startDate = day)),
            medicationRecords = listOf(MedicationRecord(id = 7, name = "Ninasprei")),
            diaryDetails = emptyList()
        )
        advanceUntilIdle()
        assertTrue(OieStation.TARTU in stations.last())
        val owner = (viewModel.uiState.value as CorrelationUiState.Ready).result
        assertEquals(1, owner.markedDayCount)
        assertEquals(listOf("Ninasprei"), owner.medicationPeriods.map { it.medicationName })

        viewModel.setActiveTargetUid(dependentUid)
        advanceUntilIdle()
        assertEquals(setOf(OieStation.TALLINN), stations.last().toSet())
        val dependent = (viewModel.uiState.value as CorrelationUiState.Ready).result
        assertEquals(0, dependent.markedDayCount)
        assertTrue("the owner's remote medication is not the dependent's", dependent.medicationPeriods.isEmpty())
    }

    @Test
    fun `a parent-written child entry held locally and synced is counted once`() = runTest {
        val day = allergenDay
        val written = DiaryEntry(
            id = 3, date = day, overallSeverity = 5, stationId = OieStation.TALLINN.id,
            createdAt = 1_000L, targetUid = linkedChildUid
        )
        stubLinkedChildLocalRows(
            entries = listOf(written),
            allergens = listOf(AllergenEntry(id = 30, diaryEntryId = 3, name = "Kass", category = AllergenCategory.ANIMAL))
        )

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(day, day)
        viewModel.setExternalSymptomData(
            marks = emptyList(),
            diaryDetailsByPerson = mapOf(
                linkedChildUid to listOf(
                    childDetail(
                        written.copy(targetUid = null),
                        allergens = listOf(AllergenEntry(diaryEntryId = 3, name = "Kass", category = AllergenCategory.ANIMAL))
                    ),
                    childDetail(
                        DiaryEntry(id = 4, date = day, overallSeverity = 5, stationId = OieStation.TALLINN.id, createdAt = 2_000L),
                        allergens = listOf(AllergenEntry(diaryEntryId = 4, name = "Kask", category = AllergenCategory.OTHER))
                    )
                )
            )
        )
        viewModel.setActiveTargetUid(linkedChildUid)
        advanceUntilIdle()

        val state = viewModel.uiState.value as CorrelationUiState.Ready
        assertEquals(2, state.result.totalEntries)
        assertEquals(mapOf("Kass" to 1, "Kask" to 1), allergenCounts(viewModel))
    }

    @Test
    fun `synced allergens of an entry in a failed city are excluded with it`() = runTest {
        val day = allergenDay
        stubLinkedChildLocalRows()
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), linkedChildUid) } returns listOf(
            SymptomMark(date = day, targetUid = linkedChildUid, stationId = OieStation.TALLINN.id)
        )
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns tallinnOkTartuFailed(day)

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(day, day)
        viewModel.setExternalSymptomData(
            marks = emptyList(),
            diaryDetailsByPerson = mapOf(
                linkedChildUid to listOf(
                    childDetail(
                        DiaryEntry(id = 3, date = day, overallSeverity = 5, stationId = OieStation.TARTU.id),
                        allergens = listOf(AllergenEntry(diaryEntryId = 3, name = "Tolmulest", category = AllergenCategory.DUST))
                    )
                )
            )
        )
        viewModel.setActiveTargetUid(linkedChildUid)
        advanceUntilIdle()

        val state = viewModel.uiState.value as CorrelationUiState.Ready
        assertEquals(1, state.excludedRecordCount)
        assertEquals(0, state.result.totalEntries)
        assertTrue("an excluded entry's allergen must not be counted", allergenCounts(viewModel).isEmpty())
    }

    @Test
    fun `a synced entry sharing an id with someone else's entry keeps its own allergens`() = runTest {
        val day = allergenDay
        coEvery { diaryEntries.getEntriesInRange(any(), any(), null) } returns listOf(
            DiaryEntry(id = 1, date = day, overallSeverity = 5, stationId = OieStation.TALLINN.id, createdAt = 1_000L)
        )
        coEvery { diaryEntries.getAllergensInRange(any(), any(), null) } returns listOf(
            AllergenEntry(id = 10, diaryEntryId = 1, name = "Kass", category = AllergenCategory.ANIMAL)
        )
        coEvery { symptomCatalog.getAllSymptomsOnce() } returns listOf(SymptomRecord(id = 5, nameEt = "Nohu", icon = "🤧"))
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns tallinnOkTartuFailed(day)

        val viewModel = correlationViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, getMergedOieData = getMergedOieData)
        viewModel.setDateRange(day, day)
        viewModel.setExternalSymptomData(
            marks = emptyList(),
            diaryDetailsByPerson = mapOf(
                linkedChildUid to listOf(
                    childDetail(
                        DiaryEntry(id = 1, date = day, overallSeverity = 5, stationId = OieStation.TARTU.id, createdAt = 1_000L),
                        symptoms = listOf(DiarySymptom(diaryEntryId = 1, symptomId = 5)),
                        allergens = listOf(AllergenEntry(diaryEntryId = 1, name = "Tolmulest", category = AllergenCategory.DUST))
                    )
                )
            )
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value as CorrelationUiState.Ready
        assertEquals(1, state.excludedRecordCount)
        assertEquals(1, state.result.totalEntries)
        assertEquals(mapOf("Kass" to 1), allergenCounts(viewModel))
        assertTrue("the child's symptom left with the child's entry", state.result.symptomFrequency.isEmpty())
    }

    @Test
    fun `merge re-keys a colliding synced entry and drops the local duplicate`() {
        val local = DiaryEntry(id = 1, date = "2026-08-30", createdAt = 1_000L)
        val sameRecordEdited = DiaryEntry(id = 1, date = "2026-08-31", createdAt = 1_000L)
        val otherPhone = DiaryEntry(id = 1, date = "2026-08-29", createdAt = 5_000L)
        val merged = mergeSyncedDiary(
            localEntries = listOf(local),
            localSymptoms = emptyList(),
            localAllergens = emptyList(),
            localCatalogue = emptyList(),
            synced = listOf(
                SyncedDiaryGroup(listOf(childDetail(sameRecordEdited)), sharesLocalRows = true),
                SyncedDiaryGroup(
                    listOf(childDetail(otherPhone, symptoms = listOf(DiarySymptom(diaryEntryId = 1, symptomId = 7)))),
                    sharesLocalRows = false
                )
            )
        )
        assertEquals(listOf(1L, -2L), merged.entries.map { it.id })
        assertEquals(listOf(DiarySymptom(diaryEntryId = -2L, symptomId = 7)), merged.symptoms)
    }

    @Test
    fun `merge keeps a same-day entry from another phone that only shares the id`() {
        val local = DiaryEntry(id = 1, date = "2026-08-30", createdAt = 1_000L)
        val otherPhoneSameDay = DiaryEntry(id = 1, date = "2026-08-30", createdAt = 9_000L)
        val merged = mergeSyncedDiary(
            localEntries = listOf(local),
            localSymptoms = emptyList(),
            localAllergens = listOf(AllergenEntry(id = 10, diaryEntryId = 1, name = "Kass", category = AllergenCategory.ANIMAL)),
            localCatalogue = emptyList(),
            synced = listOf(
                SyncedDiaryGroup(
                    listOf(
                        childDetail(
                            otherPhoneSameDay,
                            allergens = listOf(AllergenEntry(diaryEntryId = 1, name = "Kask", category = AllergenCategory.OTHER))
                        )
                    ),
                    sharesLocalRows = true
                )
            )
        )
        assertEquals(listOf(1L, -2L), merged.entries.map { it.id })
        assertEquals(listOf(1L to "Kass", -2L to "Kask"), merged.allergens.map { it.diaryEntryId to it.name })
    }

    @Test
    fun `merge resolves a synced symptom by name, not by the other phone's id`() {
        val localCatalogue = listOf(
            SymptomRecord(id = 2, nameEt = "Sügelus", icon = "🫳"),
            SymptomRecord(id = 5, nameEt = "Nohu", icon = "🤧"),
            SymptomRecord(id = 40, nameEt = "Minu oma", icon = "⭐", isCustom = true)
        )
        val detail = DiaryEntryWithDetails(
            entry = DiaryEntry(id = 3, date = "2026-08-30", createdAt = 1_000L),
            symptoms = listOf(
                DiarySymptom(diaryEntryId = 3, symptomId = 12),
                DiarySymptom(diaryEntryId = 3, symptomId = 40),
                DiarySymptom(diaryEntryId = 3, symptomId = 2)
            ),
            allergens = emptyList(),
            symptomRecords = listOf(
                SymptomRecord(id = 12, nameEt = "Nohu", icon = "🤧"),
                SymptomRecord(id = 40, nameEt = "Lapse oma", icon = "🐸", isCustom = true)
            )
        )
        val merged = mergeSyncedDiary(
            emptyList(), emptyList(), emptyList(), localCatalogue,
            listOf(SyncedDiaryGroup(listOf(detail), sharesLocalRows = false))
        )
        assertEquals(listOf(5L, -2L, 2L), merged.symptoms.map { it.symptomId })
        assertEquals("Lapse oma", merged.symptomCatalogue.single { it.id == -2L }.nameEt)
        assertEquals(4, merged.symptomCatalogue.size)
        assertTrue(merged.symptomCatalogue.none { it.id == MARKED_DAY_SYMPTOM_ID })
        assertTrue(merged.symptoms.none { it.symptomId == MARKED_DAY_SYMPTOM_ID })
    }

    private class FailingForTartuRepository(private val day: String) : IOieRepository {
        private fun serve(station: OieStation): List<OieMeasurement> {
            if (station == OieStation.TARTU) throw IllegalStateException("network down")
            return listOf(
                OieMeasurement(
                    measured = "$day 10:00:00",
                    value = "30",
                    station = station.id,
                    indicator = OieIndicator.BIRCH.id
                )
            )
        }
        override suspend fun getOieData(range: String, station: OieStation) = serve(station)
        override suspend fun getOieDataCustom(indicators: String, range: String, station: OieStation) = serve(station)
        override suspend fun getOieDataForMonth(year: Int, month: Int, station: OieStation) = serve(station)
    }

    private class TartuForecastRepository(private val day: String) : IOieForecastRepository {
        override suspend fun getLatestForecast(locationId: String): OieForecastSnapshot? {
            if (locationId != "tartu") return null
            return OieForecastSnapshot(
                locationId = "tartu", locationName = "Tartu", source = "Open-Meteo", runId = "1",
                modelRunAt = day,
                validFrom = day, validTo = day, aggregationMethod = "max",
                thresholdVersion = "1", disclaimerEt = "", disclaimerEn = "", coverageStatus = "",
                partial = false, speciesDispositions = emptyMap(), missingSpecies = emptyList(),
                failedSpecies = emptyList(), failedLocations = emptyList(),
                days = listOf(
                    OieForecastDay(
                        date = day, validFrom = null, validTo = null,
                        species = listOf(
                            OieForecastSpecies(
                                speciesKey = "BIRCH", labelEt = "", labelEn = "", value = 500.0,
                                unit = "grains/m3",
                                trend = null, quality = null, isAvailable = true,
                                disposition = ForecastDisposition.AVAILABLE, visibility = "visible",
                                forecastLabel = "forecast"
                            )
                        )
                    )
                )
            )
        }
    }

    private fun childDetail(
        entry: DiaryEntry,
        symptoms: List<DiarySymptom> = emptyList(),
        allergens: List<AllergenEntry> = emptyList()
    ) = DiaryEntryWithDetails(entry, symptoms, allergens)

    private fun symptomMark(date: String, stationId: Int) =
        SymptomMark(date = date, targetUid = null, stationId = stationId)
}
