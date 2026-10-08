package ee.nano.sync

import ee.nano.data.repository.SelectedContextRepositoryImpl
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.usecase.LoadMeasuredOieUseCase
import ee.nano.testsupport.FakePersonCacheRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.recordingAppLog
import ee.nano.testsupport.syncViewModel
import ee.nano.util.DateUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SyncViewModelMeasuredDateTest {

    private val dispatcher = StandardTestDispatcher()
    private val profiles = FakeUserProfileRepository()
    private val context = SelectedContextRepositoryImpl(profiles)

    init {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private class StationRepository(private val failing: Set<OieStation> = emptySet()) : IOieRepository {
        val asked = mutableListOf<OieStation>()
        val ranges = mutableListOf<String>()
        override suspend fun getOieData(range: String, station: OieStation): List<OieMeasurement> {
            asked += station
            ranges += range
            if (station in failing) error("offline")
            val day = if (station == OieStation.TARTU) DateUtils.daysAgo(3) else DateUtils.daysAgo(1)
            return listOf(OieMeasurement(measured = "$day 01:00:00", value = "12", station = station.id, indicator = 44))
        }
        override suspend fun getOieDataCustom(indicators: String, range: String, station: OieStation) = getOieData(range, station)
        override suspend fun getOieDataForMonth(year: Int, month: Int, station: OieStation) = getOieData("", station)
    }

    private fun viewModel(repository: IOieRepository) = syncViewModel(
        profileStore = profiles,
        personCache = FakePersonCacheRepository(),
        contextRepo = context,
        sync = FakeSyncRoles(),
        oieRepository = repository
    )

    @Test
    fun `the selected place's last measured date reaches the context from start-up and follows a city switch`() {
        val repository = StationRepository()
        viewModel(repository)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(DateUtils.daysAgo(1), context.selectedContext.value.lastMeasuredDate)

        context.transformContext { it.copy(station = OieStation.TARTU, lastMeasuredDate = null) }
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(DateUtils.daysAgo(3), context.selectedContext.value.lastMeasuredDate)
        assertEquals(listOf(OieStation.TALLINN, OieStation.TARTU), repository.asked)
    }

    @Test
    fun `a past custom range publishes the city's latest day and a custom change does not reload`() {
        val repository = StationRepository()
        context.transformContext {
            it.copy(dateRangePreset = DateRangePreset.DAYS_7, useCustomRange = true, dateRange = DateRange.of("2026-05-01", "2026-05-20"))
        }
        viewModel(repository)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(DateUtils.daysAgo(1), context.selectedContext.value.lastMeasuredDate)
        assertEquals(DateUtils.today(), context.selectedContext.value.forecastDateRange.startIso)

        context.transformContext { it.copy(dateRange = DateRange.of("2026-04-01", "2026-04-20")) }
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(listOf(LoadMeasuredOieUseCase.rangeOf(DateRangePreset.DAYS_7, null)), repository.ranges)
        assertEquals(DateUtils.daysAgo(1), context.selectedContext.value.lastMeasuredDate)
    }

    @Test
    fun `a failed load is logged, leaves the date as it is and is tried again later`() = recordingAppLog { lines ->
        val failing = mutableSetOf(OieStation.TALLINN)
        val repository = object : IOieRepository by StationRepository() {
            var calls = 0
            override suspend fun getOieData(range: String, station: OieStation): List<OieMeasurement> {
                calls++
                if (station in failing) error("offline")
                return StationRepository().getOieData(range, station)
            }
        }
        viewModel(repository)
        dispatcher.scheduler.runCurrent()

        assertNull(context.selectedContext.value.lastMeasuredDate)
        assertTrue(lines.any { it.message == "Last measured date load failed" && it.error?.message == "offline" })

        failing.clear()
        dispatcher.scheduler.advanceTimeBy(SyncViewModel.MEASURED_DATE_RETRY_DELAYS_MS.first() + 1)
        dispatcher.scheduler.runCurrent()
        assertEquals(DateUtils.daysAgo(1), context.selectedContext.value.lastMeasuredDate)
        assertEquals(2, repository.calls)
    }

    @Test
    fun `retries stop after the last wait`() = recordingAppLog {
        val repository = StationRepository(failing = setOf(OieStation.TALLINN))
        viewModel(repository)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1 + SyncViewModel.MEASURED_DATE_RETRY_DELAYS_MS.size, repository.asked.size)
        assertNull(context.selectedContext.value.lastMeasuredDate)
    }
}
