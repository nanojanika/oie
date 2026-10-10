package ee.nano.ui.oie

import ee.nano.testsupport.FakeOieRepository
import ee.nano.testsupport.recordingAppLog
import ee.nano.testsupport.FakeUserProfileRepository
import android.util.Log
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.DateRange
import kotlinx.coroutines.CompletableDeferred
import ee.nano.domain.enum.OieTrend
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.ui.common.errorStateMessageKey
import ee.nano.domain.model.RemoteFetchException
import ee.nano.domain.repository.IOieRepository
import ee.nano.util.DateUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ee.nano.testsupport.oieViewModel
import ee.nano.data.repository.SelectedContextRepositoryImpl

@OptIn(ExperimentalCoroutinesApi::class)
class OieViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @Test
    fun `fetchOieData includes placeholders for today or future`() = runTest {
        val today = DateUtils.today()
        val yesterday = DateUtils.daysAgo(1)
        val dayBefore = DateUtils.daysAgo(2)

        val rawData = listOf(
            OieMeasurement(measured = "${dayBefore} 01:00:00", value = "10", station = 23, indicator = 44),
            OieMeasurement(measured = "${yesterday} 01:00:00", value = "Ei tuvastatud", station = 23, indicator = 44),
            OieMeasurement(measured = "${today} 01:00:00", value = "Ei tuvastatud", station = 23, indicator = 44)
        )

        val repository = FakeOieRepository(rawData)
        val viewModel = oieViewModel(repository = repository, profileStore = FakeUserProfileRepository())

        viewModel.fetchOieData()
        advanceUntilIdle()

        val state = viewModel.oieState.value
        assertTrue(state is OieUiState.Success)
        state as OieUiState.Success

        assertEquals(yesterday, state.lastMeasuredDate)
    }

    @Test
    fun `fetchOieData includes Ei tuvastatud for past dates`() = runTest {
        val yesterday = DateUtils.daysAgo(1)
        val dayBefore = DateUtils.daysAgo(2)
        
        val rawData = listOf(
            OieMeasurement(measured = "${dayBefore} 01:00:00", value = "10", station = 23, indicator = 44),
            OieMeasurement(measured = "${yesterday} 01:00:00", value = "Ei tuvastatud", station = 23, indicator = 44)
        )
        
        val repository = FakeOieRepository(rawData)
        val viewModel = oieViewModel(repository = repository, profileStore = FakeUserProfileRepository())
        
        viewModel.fetchOieData()
        advanceUntilIdle()
        
        val state = viewModel.oieState.value as OieUiState.Success
        
        assertEquals(yesterday, state.lastMeasuredDate)
    }

    @Test
    fun `a lost connection shows the offline error state and an http error the server one`() = runTest {
        RemoteErrorKind.entries.forEach { kind ->
            val failure = RemoteFetchException(kind, "failed")
            val repository = object : IOieRepository {
                override suspend fun getOieData(range: String, station: OieStation): List<OieMeasurement> = throw failure
                override suspend fun getOieDataCustom(indicators: String, range: String, station: OieStation): List<OieMeasurement> = throw failure
                override suspend fun getOieDataForMonth(year: Int, month: Int, station: OieStation): List<OieMeasurement> = throw failure
            }
            val viewModel = oieViewModel(repository = repository, profileStore = FakeUserProfileRepository())

            viewModel.fetchOieData()
            advanceUntilIdle()

            assertEquals(OieUiState.Error(kind), viewModel.oieState.value)
        }
        assertEquals("error.offline", errorStateMessageKey(RemoteErrorKind.OFFLINE))
        assertEquals("error.server", errorStateMessageKey(RemoteErrorKind.SERVER))
    }

    @Test
    fun `a failed load shows the error state and logs the cause instead of carrying it`() = runTest {
        val failure = IllegalStateException("socket closed at ohuseire")
        val repository = object : IOieRepository {
            override suspend fun getOieData(range: String, station: OieStation): List<OieMeasurement> = throw failure
            override suspend fun getOieDataCustom(indicators: String, range: String, station: OieStation): List<OieMeasurement> = throw failure
            override suspend fun getOieDataForMonth(year: Int, month: Int, station: OieStation): List<OieMeasurement> = throw failure
        }
        recordingAppLog { lines ->
            val viewModel = oieViewModel(repository = repository, profileStore = FakeUserProfileRepository())

            viewModel.fetchOieData()
            advanceUntilIdle()

            assertEquals(OieUiState.Error(RemoteErrorKind.SERVER), viewModel.oieState.value)
            assertTrue(lines.any { it.priority == Log.WARN && it.error === failure })
        }
    }

    @Test
    fun `fetchOieData treats 0 as a measurement for identifying latest day`() = runTest {
        val yesterday = DateUtils.daysAgo(1)
        val dayBefore = DateUtils.daysAgo(2)
        
        val rawData = listOf(
            OieMeasurement(measured = "${dayBefore} 01:00:00", value = "10", station = 23, indicator = 44),
            OieMeasurement(measured = "${yesterday} 01:00:00", value = "0", station = 23, indicator = 44)
        )
        
        val repository = FakeOieRepository(rawData)
        val viewModel = oieViewModel(repository = repository, profileStore = FakeUserProfileRepository())
        
        viewModel.fetchOieData()
        advanceUntilIdle()
        
        val state = viewModel.oieState.value as OieUiState.Success
        
        assertEquals(yesterday, state.lastMeasuredDate)
    }

    @Test
    fun `fetchOieData includes intermediate zero measurements`() = runTest {
        val today = DateUtils.today()
        val yesterday = DateUtils.daysAgo(1)
        val dayBefore = DateUtils.daysAgo(2)

        val rawData = listOf(
            OieMeasurement(measured = "${dayBefore} 01:00:00", value = "10", station = 23, indicator = 44),
            OieMeasurement(measured = "${yesterday} 01:00:00", value = "0", station = 23, indicator = 44),
            OieMeasurement(measured = "${today} 01:00:00", value = "5", station = 23, indicator = 44)
        )

        val repository = FakeOieRepository(rawData)
        val viewModel = oieViewModel(repository = repository, profileStore = FakeUserProfileRepository())

        viewModel.fetchOieData()
        advanceUntilIdle()

        val state = viewModel.oieState.value as OieUiState.Success

        assertEquals(today, state.lastMeasuredDate)
        assertEquals(3, state.measurements.groupBy { it.measured.take(10) }.size)
    }

    @Test
    fun `fetchOieData snaps to last measured date for 7 days preset`() = runTest {
        val today = DateUtils.today()
        val lastMeasured = DateUtils.addDays(today, -5)
        
        val rawData = (0..20).map { offset ->
            val date = DateUtils.addDays(today, -offset)
            val value = if (date <= lastMeasured) "10" else " "
            OieMeasurement(measured = "${date} 01:00:00", value = value, station = 23, indicator = 44)
        }
        
        val repository = FakeOieRepository(rawData)
        val viewModel = oieViewModel(repository = repository, profileStore = FakeUserProfileRepository())
        
        viewModel.selectPreset(ee.nano.domain.enum.DateRangePreset.DAYS_7)
        advanceUntilIdle()
        
        val state = viewModel.oieState.value as OieUiState.Success
        
        assertEquals(7, state.measurements.size)
        assertEquals(lastMeasured, state.measurements.maxOf { it.measured.take(10) })
        
        val expectedStart = DateUtils.addDays(lastMeasured, -6)
        assertEquals(expectedStart, state.measurements.minOf { it.measured.take(10) })
        assertEquals(lastMeasured, state.lastMeasuredDate)
    }

    @Test
    fun `toggleShowSymptoms to false clears symptomsByDate`() = runTest {
        val repository = FakeOieRepository(emptyList())
        val userProfileRepository = FakeUserProfileRepository()
        val viewModel = oieViewModel(repository = repository, profileStore = userProfileRepository)

        assertTrue(viewModel.showSymptoms.value)

        viewModel.toggleShowSymptoms()
        advanceUntilIdle()

        assertEquals(false, viewModel.showSymptoms.value)
        assertTrue(viewModel.symptomMarkedDates.value.isEmpty())
        assertTrue(viewModel.symptomsByDate.value.isEmpty())
    }

    @Test
    fun `setStation updates selectedStation flow and triggers data fetch with correct station`() = runTest {
        val repository = FakeOieRepository(emptyList())
        val userProfileRepository = FakeUserProfileRepository()
        val viewModel = oieViewModel(repository = repository, profileStore = userProfileRepository)

        assertEquals(OieStation.TALLINN, viewModel.selectedStation.value)

        viewModel.setStation(OieStation.TARTU)
        advanceUntilIdle()

        assertEquals(OieStation.TARTU, viewModel.selectedStation.value)
        assertEquals(OieStation.TARTU, repository.lastStation)
    }


    @Test
    fun `the city follows the shared context and a load publishes its last measured date there`() = runTest {
        val yesterday = DateUtils.daysAgo(1)
        val repository = FakeOieRepository(
            listOf(OieMeasurement(measured = "$yesterday 01:00:00", value = "20", station = 23, indicator = 44, isForecast = false))
        )
        val profile = FakeUserProfileRepository()
        val context = SelectedContextRepositoryImpl(profile)
        val viewModel = oieViewModel(repository = repository, profileStore = profile, contextRepo = context)
        advanceUntilIdle()
        assertEquals(yesterday, context.selectedContext.value.lastMeasuredDate)

        context.updateContext(context.selectedContext.value.copy(station = OieStation.TARTU, lastMeasuredDate = null))
        advanceUntilIdle()

        assertEquals(OieStation.TARTU, viewModel.selectedStation.value)
        assertEquals(OieStation.TARTU, repository.lastStation)
        assertEquals("the new city's load publishes for that city", yesterday, context.selectedContext.value.lastMeasuredDate)
    }

    private class RangeRecordingRepository(
        private val data: (String) -> List<OieMeasurement>,
        private val gates: Map<Int, CompletableDeferred<Unit>> = emptyMap()
    ) : IOieRepository {
        val ranges = mutableListOf<String>()
        override suspend fun getOieData(range: String, station: OieStation): List<OieMeasurement> {
            val call = ranges.size
            ranges += range
            gates[call]?.await()
            return data(range)
        }
        override suspend fun getOieDataCustom(indicators: String, range: String, station: OieStation) = data(range)
        override suspend fun getOieDataForMonth(year: Int, month: Int, station: OieStation) = data("")
    }

    private fun customContext(profile: FakeUserProfileRepository, start: String, end: String) =
        SelectedContextRepositoryImpl(profile).apply {
            updateContext(selectedContext.value.copy(dateRangePreset = DateRangePreset.DAYS_7, useCustomRange = true, dateRange = DateRange.of(start, end)))
        }

    @Test
    fun `the period follows the shared context`() = runTest {
        val repository = RangeRecordingRepository({ emptyList() })
        val profile = FakeUserProfileRepository()
        val context = SelectedContextRepositoryImpl(profile)
        val viewModel = oieViewModel(repository = repository, profileStore = profile, contextRepo = context)
        advanceUntilIdle()
        assertEquals(1, repository.ranges.size)

        context.updateContext(context.selectedContext.value.copy(dateRangePreset = DateRangePreset.SEASON))
        advanceUntilIdle()
        assertEquals(DateRangePreset.SEASON, viewModel.selectedPreset.value)
        val seasonStart = DateUtils.apiToIso(repository.ranges.last().substringBefore(','))
        assertTrue("3 kuud reaches back 90 days, got $seasonStart", DateUtils.daysBetween(seasonStart, DateUtils.today()) >= 89)

        context.updateContext(context.selectedContext.value.copy(useCustomRange = true, dateRange = DateRange.of("2026-08-01", "2026-08-20")))
        advanceUntilIdle()
        assertEquals(true, viewModel.useCustomRange.value)
        assertEquals("2026-08-01" to "2026-08-20", viewModel.customStartDate.value to viewModel.customEndDate.value)
        assertEquals("01.08.2026,20.08.2026", repository.ranges.last())
        assertEquals(3, repository.ranges.size)
    }

    @Test
    fun `a view model built on a restored custom range fetches it first and only once`() = runTest {
        val repository = RangeRecordingRepository({ emptyList() })
        val profile = FakeUserProfileRepository()
        val viewModel = oieViewModel(repository = repository, profileStore = profile, contextRepo = customContext(profile, "2026-08-01", "2026-08-20"))
        advanceUntilIdle()

        assertEquals(listOf("01.08.2026,20.08.2026"), repository.ranges)
        assertEquals(true, viewModel.useCustomRange.value)
        assertEquals(DateRangePreset.DAYS_7, viewModel.selectedPreset.value)
    }

    @Test
    fun `an older fetch still running cannot overwrite the newer period`() = runTest {
        val olderGate = CompletableDeferred<Unit>()
        val repository = RangeRecordingRepository(
            data = { range ->
                val day = if (range == "01.08.2026,20.08.2026") "2026-08-10" else DateUtils.daysAgo(1)
                listOf(OieMeasurement(measured = "$day 01:00:00", value = "20", station = 23, indicator = 44))
            },
            gates = mapOf(0 to olderGate)
        )
        val profile = FakeUserProfileRepository()
        val context = SelectedContextRepositoryImpl(profile)
        val viewModel = oieViewModel(repository = repository, profileStore = profile, contextRepo = context)
        advanceUntilIdle()

        context.updateContext(context.selectedContext.value.copy(useCustomRange = true, dateRange = DateRange.of("2026-08-01", "2026-08-20")))
        advanceUntilIdle()
        olderGate.complete(Unit)
        advanceUntilIdle()

        val state = viewModel.oieState.value as OieUiState.Success
        assertEquals("2026-08-10", state.lastMeasuredDate)
    }

    @Test
    fun `oietolm exposes no forecast row even when the repository hands it one`() = runTest {
        val yesterday = DateUtils.daysAgo(1)
        val dayBefore = DateUtils.daysAgo(2)

        val blended = listOf(
            OieMeasurement(measured = "$dayBefore 01:00:00", value = "10", station = 23, indicator = 44, isForecast = false),
            OieMeasurement(measured = "$yesterday 01:00:00", value = "20", station = 23, indicator = 44, isForecast = false),
            OieMeasurement(measured = "$yesterday 02:00:00", value = "99", station = 23, indicator = 45, isForecast = true)
        )

        val viewModel = oieViewModel(repository = FakeOieRepository(blended), profileStore = FakeUserProfileRepository())
        viewModel.fetchOieData()
        advanceUntilIdle()

        val state = viewModel.oieState.value
        assertTrue(state is OieUiState.Success)
        state as OieUiState.Success

        assertTrue(
            "no measurements reached the state - the assertion would be vacuous",
            state.measurements.isNotEmpty()
        )
        assertTrue(
            "Oietolm must expose no forecast row: " + state.measurements.filter { it.isForecast },
            state.measurements.none { it.isForecast }
        )
        assertTrue(
            "the forecast value must not reach the state under any flag",
            state.measurements.none { it.value == "99" }
        )
        assertTrue("the measured rows it was given must still show", state.measurements.any { it.value == "20" })
    }

    @Test
    fun `oietolm statistics are computed from measured rows only`() = runTest {
        val yesterday = DateUtils.daysAgo(1)

        val viewModel = oieViewModel(
            repository = FakeOieRepository(
                listOf(
                    OieMeasurement(measured = "$yesterday 01:00:00", value = "10", station = 23, indicator = 44, isForecast = false),
                    OieMeasurement(measured = "$yesterday 02:00:00", value = "500", station = 23, indicator = 44, isForecast = true)
                )
            ),
            profileStore = FakeUserProfileRepository()
        )
        viewModel.fetchOieData()
        advanceUntilIdle()

        val state = viewModel.oieState.value as OieUiState.Success
        val birch = state.stats[44]
        assertTrue("indicator 44 stats missing - the assertion would be vacuous", birch != null)
        assertEquals(10f, birch!!.maxValue, 0.001f)
    }

    @Test
    fun `a species with a single reading has no trend`() = runTest {
        val yesterday = DateUtils.daysAgo(1)
        val viewModel = oieViewModel(
            repository = FakeOieRepository(
                listOf(OieMeasurement(measured = "$yesterday 01:00:00", value = "10", station = 23, indicator = 44))
            ),
            profileStore = FakeUserProfileRepository()
        )
        viewModel.fetchOieData()
        advanceUntilIdle()

        val birch = (viewModel.oieState.value as OieUiState.Success).stats[44]
        assertTrue("indicator 44 stats missing - the assertion would be vacuous", birch != null)
        assertEquals(OieTrend.STABLE, birch!!.trend)
    }
}
