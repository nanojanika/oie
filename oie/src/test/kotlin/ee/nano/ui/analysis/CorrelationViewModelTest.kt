package ee.nano.ui.analysis

import ee.nano.data.local.DiaryDao
import ee.nano.data.local.UserProfileStore
import ee.nano.data.remote.OieRepository
import ee.nano.domain.enum.OieStation
import ee.nano.domain.usecase.GetMergedOieDataUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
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
        every { profileStore.getSelectedStation() } returns OieStation.DEFAULT
        coEvery { getMergedOieData(any(), any(), any(), any()) } returns emptyList()
        coEvery { oieRepository.getOieData(any(), any()) } returns emptyList()
        coEvery { dao.getEntriesInRange(any(), any(), null) } returns emptyList()
        coEvery { dao.getAllSymptomsOnce() } returns emptyList()
        coEvery { dao.getDiarySymptomsInRange(any(), any(), null) } returns emptyList()
        coEvery { dao.getAllergensInRange(any(), any()) } returns emptyList()
        coEvery { dao.getMedicationEntriesInRange(any(), any(), null) } returns emptyList()
        coEvery { dao.getAllMedicationsOnce(null) } returns emptyList()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `local Enesetunne-only evidence in queried range is ready`() = runTest {
        val start = "2026-08-30"
        val end = "2026-09-01"
        coEvery { dao.getMarkedDatesInRange(any(), any(), null) } coAnswers {
            listOf(firstArg())
        }

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
        viewModel.setDateRange(start, end)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is CorrelationUiState.Ready)
        assertEquals(1, (state as CorrelationUiState.Ready).result.wellbeingCount)
        assertEquals(setOf(start), viewModel.symptomMarkedDates.value)
        coVerify(atLeast = 1) { dao.getMarkedDatesInRange(start, end, null) }
    }

    @Test
    fun `local Enesetunne query failure is recoverable error`() = runTest {
        coEvery { dao.getMarkedDatesInRange(any(), any(), null) } throws
            IllegalStateException("mark query failed")

        val viewModel = CorrelationViewModel(dao, oieRepository, profileStore, getMergedOieData)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is CorrelationUiState.Error)
        assertTrue((state as CorrelationUiState.Error).message.contains("mark query failed"))
    }
}
