package ee.nano.ui.analysis

import android.util.Log
import ee.nano.data.local.DiaryDao
import ee.nano.data.local.UserProfileStore
import ee.nano.data.remote.OieRepository
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.model.OieForecastSpecies
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import org.junit.Assert.assertFalse
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.usecase.GetMergedOieDataUseCase
import ee.nano.domain.usecase.MultiStationOie
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import io.mockk.slot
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

@OptIn(ExperimentalCoroutinesApi::class)
class CorrelationViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val dao = mockk<DiaryDao>()
    private val oieRepository = mockk<OieRepository>()
    private val profileStore = mockk<UserProfileStore>()
    private val getMergedOieData = mockk<GetMergedOieDataUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
        every { Log.w(any(), any<String>(), any()) } returns 0
        every { profileStore.getSelectedStation() } returns OieStation.DEFAULT
        coEvery { getMergedOieData(any(), any(), any(), any()) } returns emptyList()
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns
            MultiStationOie(emptyMap(), emptySet())
        coEvery { oieRepository.getOieData(any(), any()) } returns emptyList()
        coEvery { dao.getEntriesInRange(any(), any(), null) } returns emptyList()
        coEvery { dao.getAllSymptomsOnce() } returns emptyList()
        coEvery { dao.getDiarySymptomsInRange(any(), any(), null) } returns emptyList()
        coEvery { dao.getAllergensInRange(any(), any(), null) } returns emptyList()
        coEvery { dao.getMedicationEntriesInRange(any(), any(), null) } returns emptyList()
        coEvery { dao.getAllMedicationsOnce(null) } returns emptyList()
        coEvery { dao.getSymptomMarksInRange(any(), any(), null) } returns emptyList()
        coEvery { dao.getQuickMarksInRange(any(), any(), null) } returns emptyList()
        coEvery { dao.hasAnyDiaryData(null) } returns false
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkStatic(Log::class)
    }

    @Test
    fun `local marked day-only evidence in queried range is ready`() = runTest {
        val start = "2026-08-30"
        val end = "2026-09-01"
        coEvery { dao.getSymptomMarksInRange(any(), any(), null) } coAnswers {
            listOf(symptomMark(date = firstArg(), stationId = OieStation.TARTU.id))
        }

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
        viewModel.setDateRange(start, end)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is CorrelationUiState.Ready)
        assertEquals(1, (state as CorrelationUiState.Ready).result.markedDayCount)
        assertEquals(setOf(start), viewModel.symptomMarkedDates.value)
        coVerify(atLeast = 1) { dao.getSymptomMarksInRange(start, end, null) }
    }

    @Test
    fun `local marked day query failure is recoverable error`() = runTest {
        val failure = IllegalStateException("mark query failed")
        coEvery { dao.getSymptomMarksInRange(any(), any(), null) } throws failure

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
        advanceUntilIdle()

        assertEquals(CorrelationUiState.Error, viewModel.uiState.value)
        verify { Log.w(any(), any<String>(), failure) }
    }

    @Test
    fun `station set is derived from the records not from the selected station`() = runTest {
        val start = "2026-08-30"
        val end = "2026-09-01"
        every { profileStore.getSelectedStation() } returns OieStation.KURESSAARE
        coEvery { dao.getSymptomMarksInRange(any(), any(), null) } coAnswers {
            listOf(symptomMark(date = firstArg(), stationId = OieStation.TARTU.id))
        }

        val stations = slot<Collection<OieStation>>()
        coEvery {
            getMergedOieData.forStations(any(), any(), any(), capture(stations))
        } returns MultiStationOie(mapOf(OieStation.TARTU to emptyList()), emptySet())

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
        viewModel.setDateRange(start, end)
        advanceUntilIdle()

        assertEquals(setOf(OieStation.TARTU), stations.captured.toSet())
        assertTrue(
            "the preselected station must not be fetched when no record was made there",
            OieStation.KURESSAARE !in stations.captured
        )
    }

    @Test
    fun `records spanning three cities are all retrieved`() = runTest {
        val start = "2026-08-30"
        val end = "2026-09-01"
        every { profileStore.getSelectedStation() } returns OieStation.KURESSAARE
        coEvery { dao.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = start, stationId = OieStation.TALLINN.id),
            symptomMark(date = "2026-08-31", stationId = OieStation.TARTU.id),
            symptomMark(date = end, stationId = OieStation.PARNU.id)
        )

        val stations = slot<Collection<OieStation>>()
        coEvery {
            getMergedOieData.forStations(any(), any(), any(), capture(stations))
        } returns MultiStationOie(emptyMap(), emptySet())

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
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
        coEvery { dao.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = start, stationId = OieStation.TARTU.id),
            symptomMark(date = "2026-08-31", stationId = OieStation.TARTU.id),
            symptomMark(date = end, stationId = OieStation.TARTU.id)
        )

        val stations = slot<Collection<OieStation>>()
        coEvery {
            getMergedOieData.forStations(any(), any(), any(), capture(stations))
        } returns MultiStationOie(mapOf(OieStation.TARTU to emptyList()), emptySet())

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
        viewModel.setDateRange(start, end)
        advanceUntilIdle()

        assertEquals(1, stations.captured.toSet().size)
        assertEquals(setOf(OieStation.TARTU), stations.captured.toSet())
    }

    @Test
    fun `the single-station entry point is no longer used for the overlaps`() = runTest {
        coEvery { dao.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = "2026-08-30", stationId = OieStation.TARTU.id)
        )

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
        viewModel.setDateRange("2026-08-30", "2026-09-01")
        advanceUntilIdle()

        coVerify(exactly = 0) { getMergedOieData(any(), any(), any(), any()) }
        coVerify(atLeast = 1) { getMergedOieData.forStations(any(), any(), any(), any()) }
    }


    @Test
    fun `the station-keyed pollen map reaches the analyzer intact`() = runTest {
        val day = "2026-08-30"
        every { profileStore.getSelectedStation() } returns OieStation.TALLINN
        coEvery { dao.getSymptomMarksInRange(any(), any(), null) } returns listOf(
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

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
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
        coEvery { dao.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TALLINN.id),
            symptomMark(date = day, stationId = OieStation.TARTU.id)
        )
        coEvery { dao.getEntriesInRange(any(), any(), null) } returns listOf(
            DiaryEntry(id = 7, date = day, overallSeverity = 8, stationId = OieStation.TARTU.id)
        )
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns
            MultiStationOie(
                perStation = mapOf(OieStation.TALLINN to listOf(birchAt(OieStation.TALLINN, day, "80"))),
                failedStations = setOf(OieStation.TARTU)
            )

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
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
        coEvery { dao.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TALLINN.id),
            tartuMark
        )
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns
            MultiStationOie(
                perStation = mapOf(OieStation.TALLINN to listOf(birchAt(OieStation.TALLINN, day, "80"))),
                failedStations = setOf(OieStation.TARTU)
            )

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
        viewModel.setDateRange(day, day)
        viewModel.setOwnRemoteData(listOf(tartuMark), emptyList(), emptyList(), emptyMap(), emptyMap())
        advanceUntilIdle()

        val state = viewModel.uiState.value as CorrelationUiState.Ready
        assertEquals(1, state.excludedRecordCount)
    }

    @Test
    fun `an emoji quick mark neither adds a city to fetch nor counts as excluded`() = runTest {
        val day = "2026-08-30"
        coEvery { dao.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TALLINN.id)
        )
        val requested = slot<Collection<OieStation>>()
        coEvery { getMergedOieData.forStations(any(), any(), any(), capture(requested)) } returns
            MultiStationOie(
                perStation = mapOf(OieStation.TALLINN to listOf(birchAt(OieStation.TALLINN, day, "80"))),
                failedStations = emptySet()
            )

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
        viewModel.setDateRange(day, day)
        advanceUntilIdle()

        assertEquals(setOf(OieStation.TALLINN), requested.captured.toSet())
        coVerify(exactly = 0) { dao.getQuickMarksInRange(any(), any(), any()) }
    }

    @Test
    fun `when every city fails the screen shows the error state, not an empty answer`() = runTest {
        val day = "2026-08-30"
        coEvery { dao.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TARTU.id)
        )
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns
            MultiStationOie(perStation = emptyMap(), failedStations = setOf(OieStation.TARTU))

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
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
        coEvery { dao.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TALLINN.id)
        )
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns
            MultiStationOie(
                perStation = mapOf(OieStation.TALLINN to listOf(birchAt(OieStation.TALLINN, day, "80"))),
                failedStations = emptySet()
            )

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
        viewModel.setDateRange(day, day)
        advanceUntilIdle()

        val state = viewModel.uiState.value as CorrelationUiState.Ready
        assertTrue(state.unavailableStations.isEmpty())
        assertEquals(0, state.excludedRecordCount)
    }

    @Test
    fun `excluded count ignores the records of cities that succeeded`() = runTest {
        val day = "2026-08-30"
        coEvery { dao.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TALLINN.id),
            symptomMark(date = day, stationId = OieStation.TALLINN.id),
            symptomMark(date = day, stationId = OieStation.PARNU.id)
        )
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns
            MultiStationOie(
                perStation = mapOf(OieStation.TALLINN to listOf(birchAt(OieStation.TALLINN, day, "80"))),
                failedStations = setOf(OieStation.PARNU)
            )

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
        viewModel.setDateRange(day, day)
        advanceUntilIdle()

        val state = viewModel.uiState.value as CorrelationUiState.Ready
        assertEquals(1, state.excludedRecordCount)
    }

    @Test
    fun `a failed city contributes no overlap even when its forecast would have covered the day`() = runTest {
        val day = "2026-08-30"
        coEvery { dao.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TARTU.id),
            symptomMark(date = day, stationId = OieStation.TALLINN.id)
        )

        val realUseCase = GetMergedOieDataUseCase(
            FailingForTartuRepository(day),
            TartuForecastRepository(day)
        )
        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, realUseCase)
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
        coEvery { dao.getSymptomMarksInRange(any(), any(), null) } returns listOf(
            symptomMark(date = day, stationId = OieStation.TALLINN.id),
            symptomMark(date = day, stationId = OieStation.TARTU.id),
            symptomMark(date = day, stationId = OieStation.PARNU.id)
        )
        coEvery { getMergedOieData.forStations(any(), any(), any(), any()) } returns
            MultiStationOie(
                perStation = mapOf(OieStation.TALLINN to listOf(birchAt(OieStation.TALLINN, day, "80"))),
                failedStations = setOf(OieStation.TARTU, OieStation.PARNU)
            )

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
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
        coEvery { dao.getEntriesInRange(any(), any(), null) } returns listOf(
            DiaryEntry(id = 1, date = allergenDay, overallSeverity = 5, stationId = OieStation.TALLINN.id)
        )
        coEvery { dao.getAllergensInRange(any(), any(), null) } returns listOf(
            AllergenEntry(id = 10, diaryEntryId = 1, name = "Kass", category = AllergenCategory.ANIMAL)
        )
        coEvery { dao.getEntriesInRange(any(), any(), dependentUid) } returns listOf(
            DiaryEntry(id = 2, date = allergenDay, overallSeverity = 5, stationId = OieStation.TALLINN.id, targetUid = dependentUid)
        )
        coEvery { dao.getAllergensInRange(any(), any(), dependentUid) } returns listOf(
            AllergenEntry(id = 20, diaryEntryId = 2, name = "Maapähkel", category = AllergenCategory.FOOD)
        )
        coEvery { dao.getSymptomMarksInRange(any(), any(), dependentUid) } returns emptyList()
        coEvery { dao.getDiarySymptomsInRange(any(), any(), dependentUid) } returns emptyList()
        coEvery { dao.getMedicationEntriesInRange(any(), any(), dependentUid) } returns emptyList()
        coEvery { dao.getAllMedicationsOnce(dependentUid) } returns emptyList()
    }

    private fun allergenNames(viewModel: CorrelationViewModel): List<String> {
        val state = viewModel.uiState.value
        assertTrue("expected Ready, got $state", state is CorrelationUiState.Ready)
        return (state as CorrelationUiState.Ready).result.allergenFrequency.map { it.first }
    }

    @Test
    fun `viewing the owner counts only the owner's allergens`() = runTest {
        stubOwnerAndDependentAllergens()

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
        viewModel.setDateRange(allergenDay, allergenDay)
        advanceUntilIdle()

        assertEquals(listOf("Kass"), allergenNames(viewModel))
        coVerify(exactly = 0) { dao.getAllergensInRange(any(), any(), dependentUid) }
    }

    @Test
    fun `viewing a dependent counts only that dependent's allergens`() = runTest {
        stubOwnerAndDependentAllergens()

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
        viewModel.setDateRange(allergenDay, allergenDay)
        viewModel.setActiveTargetUid(dependentUid)
        advanceUntilIdle()

        assertEquals(listOf("Maapähkel"), allergenNames(viewModel))
        coVerify(atLeast = 1) { dao.getAllergensInRange(allergenDay, allergenDay, dependentUid) }
    }

    @Test
    fun `own data hidden loads no local allergens`() = runTest {
        stubOwnerAndDependentAllergens()

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
        viewModel.setDateRange(allergenDay, allergenDay)
        viewModel.setShowOwnData(false)
        viewModel.setOwnRemoteData(
            listOf(symptomMark(date = allergenDay, stationId = OieStation.TALLINN.id)),
            emptyList(), emptyList(), emptyMap(), emptyMap()
        )
        advanceUntilIdle()

        assertTrue(allergenNames(viewModel).isEmpty())
        coVerify(exactly = 0) { dao.getAllergensInRange(any(), any(), any()) }
    }

    @Test
    fun `own data hidden loads no local diary symptoms`() = runTest {
        stubOwnerAndDependentAllergens()
        coEvery { dao.getAllSymptomsOnce() } returns listOf(SymptomRecord(id = 5, nameEt = "Nohu", icon = "🤧"))
        coEvery { dao.getDiarySymptomsInRange(any(), any(), null) } returns listOf(
            DiarySymptom(diaryEntryId = 1, symptomId = 5)
        )

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
        viewModel.setDateRange(allergenDay, allergenDay)
        viewModel.setShowOwnData(false)
        viewModel.setOwnRemoteData(
            listOf(symptomMark(date = allergenDay, stationId = OieStation.TALLINN.id)),
            emptyList(), emptyList(), emptyMap(), emptyMap()
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value as CorrelationUiState.Ready
        assertTrue(state.result.symptomFrequency.isEmpty())
        coVerify(exactly = 0) { dao.getDiarySymptomsInRange(any(), any(), any()) }
    }

    @Test
    fun `viewing a linked child counts the child's synced allergens and none of the owner's`() = runTest {
        stubOwnerAndDependentAllergens()
        coEvery { dao.getEntriesInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { dao.getAllergensInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { dao.getSymptomMarksInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { dao.getDiarySymptomsInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { dao.getMedicationEntriesInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { dao.getAllMedicationsOnce(linkedChildUid) } returns emptyList()

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
        viewModel.setDateRange(allergenDay, allergenDay)
        viewModel.setExternalSymptomData(
            marks = emptyList(),
            entries = listOf(
                DiaryEntry(id = 3, date = allergenDay, overallSeverity = 5, stationId = OieStation.TALLINN.id, targetUid = linkedChildUid)
            ),
            allergensByDate = mapOf(allergenDay to listOf(AllergenEvent("Tolmulest", 3, AllergenCategory.DUST))),
            symptomIdsByDate = emptyMap()
        )
        viewModel.setActiveTargetUid(linkedChildUid)
        advanceUntilIdle()

        assertEquals(listOf("Tolmulest"), allergenNames(viewModel))
        coVerify(exactly = 0) { dao.getAllergensInRange(any(), any(), null) }
        coVerify(atLeast = 1) { dao.getAllergensInRange(allergenDay, allergenDay, linkedChildUid) }
    }

    @Test
    fun `a linked child's synced marks and entries decide the cities to fetch`() = runTest {
        every { profileStore.getSelectedStation() } returns OieStation.KURESSAARE
        coEvery { dao.getEntriesInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { dao.getAllergensInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { dao.getSymptomMarksInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { dao.getDiarySymptomsInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { dao.getMedicationEntriesInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { dao.getAllMedicationsOnce(linkedChildUid) } returns emptyList()
        coEvery { dao.getQuickMarksInRange(any(), any(), linkedChildUid) } returns emptyList()
        coEvery { dao.hasAnyDiaryData(linkedChildUid) } returns false
        val stations = mutableListOf<Collection<OieStation>>()
        coEvery { getMergedOieData.forStations(any(), any(), any(), capture(stations)) } returns
            MultiStationOie(emptyMap(), emptySet())

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
        viewModel.setDateRange(allergenDay, allergenDay)
        viewModel.setExternalSymptomData(
            marks = listOf(SymptomMark(date = allergenDay, targetUid = linkedChildUid, stationId = OieStation.PARNU.id)),
            entries = listOf(
                DiaryEntry(id = 3, date = allergenDay, overallSeverity = 5, stationId = OieStation.JOHVI.id, targetUid = linkedChildUid)
            ),
            allergensByDate = emptyMap(),
            symptomIdsByDate = emptyMap()
        )
        viewModel.setActiveTargetUid(linkedChildUid)
        advanceUntilIdle()

        assertEquals(setOf(OieStation.PARNU, OieStation.JOHVI), stations.last().toSet())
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
                                disposition = "available", visibility = "visible",
                                forecastLabel = "forecast"
                            )
                        )
                    )
                )
            )
        }
    }

    private fun symptomMark(date: String, stationId: Int) =
        SymptomMark(date = date, targetUid = null, stationId = stationId)
}
