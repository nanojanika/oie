package ee.nano.ui.diary

import android.app.Application
import ee.nano.data.local.DiaryDao
import ee.nano.data.remote.OieRepository
import ee.nano.util.DateUtils
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModelTest {

    private val dao = mockk<DiaryDao>()
    private val oieRepo = mockk<OieRepository>(relaxed = true)
    private val application = mockk<Application>(relaxed = true)
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        
        every { dao.getAllSymptoms() } returns flowOf(emptyList())
        every { dao.getAllCustomIcons() } returns flowOf(emptyList())
        every { dao.getAllMedications(any()) } returns flowOf(emptyList())
        coEvery { dao.getMedicationTakenLogsForDate(any(), any()) } returns emptyList()
        coEvery { dao.syncMedicationStatuses(any()) } returns emptyList()
        
        coEvery { dao.getDatesWithEntries(any(), any()) } returns emptyList()
        coEvery { dao.getQuickMarksForMonth(any(), any()) } returns emptyList()
        coEvery { dao.getSymptomMarksInRange(any(), any(), any()) } returns emptyList()
        coEvery { dao.getEntriesInRange(any(), any(), any()) } returns emptyList()
        coEvery { dao.getAllSymptomsOnce() } returns emptyList()
        coEvery { dao.getDiarySymptomsInRange(any(), any(), any()) } returns emptyList()
        coEvery { dao.getMedicationEntriesForMonthOwn(any(), any()) } returns emptyList()
        coEvery { dao.getAllMedicationsOnce(any()) } returns emptyList()
        coEvery { dao.getActiveMedicationEntriesOwn() } returns emptyList()
        coEvery { dao.getAllMedicationEntriesOwn() } returns emptyList()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test(timeout = 30_000)
    fun `loadCalendar triggers medication status sync`() {
        val viewModel = CalendarViewModel(dao, oieRepo, application)

        testDispatcher.scheduler.runCurrent()

        coVerify { dao.syncMedicationStatuses(DateUtils.today()) }
    }
}
