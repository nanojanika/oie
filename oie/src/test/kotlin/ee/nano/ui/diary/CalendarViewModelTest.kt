package ee.nano.ui.diary

import android.app.Application
import ee.nano.data.local.DiaryDao
import ee.nano.data.remote.OieRepository
import ee.nano.util.DateUtils
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModelTest {

    private val dao = mockk<DiaryDao>(relaxed = true)
    private val oieRepo = mockk<OieRepository>(relaxed = true)
    private val application = mockk<Application>(relaxed = true)
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loadCalendar triggers medication status sync`() {
        coEvery { dao.syncMedicationStatuses(any()) } returns emptyList()
        val viewModel = CalendarViewModel(dao, oieRepo, application)

        testDispatcher.scheduler.advanceUntilIdle()

        coVerify { dao.syncMedicationStatuses(DateUtils.today()) }
    }
}
