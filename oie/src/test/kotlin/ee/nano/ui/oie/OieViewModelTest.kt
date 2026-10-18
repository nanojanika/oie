package ee.nano.ui.oie

import ee.nano.testsupport.FakeOieRepository
import kotlinx.coroutines.test.TestScope
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.daysAgo
import ee.nano.testsupport.today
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
import ee.nano.ui.common.ShownPeriod
import ee.nano.ui.common.errorStateMessageKey
import ee.nano.domain.model.RemoteFetchException
import ee.nano.domain.repository.IOieRepository
import ee.nano.util.DateUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ee.nano.testsupport.oieViewModel
import ee.nano.testsupport.selectedContextRepository
import ee.nano.domain.usecase.LoadMeasuredOieUseCase

@OptIn(ExperimentalCoroutinesApi::class)
class OieViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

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
        val context = selectedContextRepository(profile)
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
        selectedContextRepository(profile).apply {
            updateContext(selectedContext.value.copy(dateRangePreset = DateRangePreset.DAYS_7, useCustomRange = true, dateRange = DateRange.of(start, end)))
        }

    @Test
    fun `the period follows the shared context`() = runTest {
        val repository = RangeRecordingRepository({ emptyList() })
        val profile = FakeUserProfileRepository()
        val context = selectedContextRepository(profile)
        val viewModel = oieViewModel(repository = repository, profileStore = profile, contextRepo = context)
        advanceUntilIdle()
        assertEquals(1, repository.ranges.size)

        context.updateContext(context.selectedContext.value.copy(dateRangePreset = DateRangePreset.SEASON))
        advanceUntilIdle()
        assertEquals(DateRangePreset.SEASON, viewModel.selectedPreset.value)
        val seasonStart = checkNotNull(DateUtils.displayToIso(repository.ranges.last().substringBefore(','))) { "range start not dd.MM.yyyy" }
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

        assertEquals(setOf(LoadMeasuredOieUseCase.rangeOf(DateRangePreset.DAYS_7, null, DateUtils.today()), "01.08.2026,20.08.2026"), repository.ranges.toSet())
        assertEquals(2, repository.ranges.size)
        assertEquals(true, viewModel.useCustomRange.value)
        assertEquals(DateRangePreset.DAYS_7, viewModel.selectedPreset.value)
    }

    @Test
    fun `a custom end after today is loaded as today and stays stored`() = runTest {
        val today = "2026-10-16"
        val repository = RangeRecordingRepository({ emptyList() })
        val profile = FakeUserProfileRepository()
        val start = DateUtils.addDays(today, -5)
        val future = DateUtils.addDays(today, 4)
        val context = customContext(profile, start, future)
        val viewModel = oieViewModel(
            repository = repository, profileStore = profile, contextRepo = context,
            loadMeasured = LoadMeasuredOieUseCase(repository, today = { today })
        )
        advanceUntilIdle()

        val loaded = LoadMeasuredOieUseCase.rangeOf(DateRangePreset.DAYS_7, start to today, today)
        assertTrue("loads up to today, got ${repository.ranges}", loaded in repository.ranges)
        assertEquals(future, context.selectedContext.value.dateRange.endIso)
        assertEquals(ShownPeriod(DateRange(start, today), today), viewModel.refreshUiState().value.shownPeriod)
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
        val context = selectedContextRepository(profile)
        val viewModel = oieViewModel(repository = repository, profileStore = profile, contextRepo = context)
        advanceUntilIdle()

        context.updateContext(context.selectedContext.value.copy(useCustomRange = true, dateRange = DateRange.of("2026-08-01", "2026-08-20")))
        advanceUntilIdle()
        olderGate.complete(Unit)
        advanceUntilIdle()

        val state = viewModel.oieState.value as OieUiState.Success
        assertEquals(listOf("2026-08-10"), state.measurements.map { it.measured.take(10) })
        assertEquals("the city's latest day, not the custom range's", DateUtils.daysAgo(1), state.lastMeasuredDate)
    }

    @Test
    fun `a past custom range shows its rows but publishes the city's latest measured day`() = runTest {
        val yesterday = DateUtils.daysAgo(1)
        val repository = RangeRecordingRepository({ range ->
            val day = if (range == "01.05.2026,20.05.2026") "2026-05-10" else yesterday
            listOf(OieMeasurement(measured = "$day 01:00:00", value = "20", station = 23, indicator = 44))
        })
        val profile = FakeUserProfileRepository()
        val context = customContext(profile, "2026-05-01", "2026-05-20")
        val viewModel = oieViewModel(repository = repository, profileStore = profile, contextRepo = context)
        advanceUntilIdle()

        val state = viewModel.oieState.value as OieUiState.Success
        assertEquals(listOf("2026-05-10"), state.measurements.map { it.measured.take(10) })
        assertEquals(yesterday, state.lastMeasuredDate)
        assertEquals(yesterday, context.selectedContext.value.lastMeasuredDate)

        context.updateContext(context.selectedContext.value.copy(dateRange = DateRange.of("2026-04-01", "2026-04-20")))
        advanceUntilIdle()
        assertEquals(1, repository.ranges.count { it == LoadMeasuredOieUseCase.rangeOf(DateRangePreset.DAYS_7, null, DateUtils.today()) })
        assertEquals(yesterday, context.selectedContext.value.lastMeasuredDate)
    }

    @Test
    fun `a failed window load still shows the custom range and keeps the city's date`() = runTest {
        recordingAppLog { lines ->
            val window = LoadMeasuredOieUseCase.rangeOf(DateRangePreset.DAYS_7, null, DateUtils.today())
            val repository = RangeRecordingRepository({ range ->
                if (range == window) error("offline")
                listOf(OieMeasurement(measured = "2026-05-10 01:00:00", value = "20", station = 23, indicator = 44))
            })
            val profile = FakeUserProfileRepository()
            val context = customContext(profile, "2026-05-01", "2026-05-20").apply {
                updateContext(selectedContext.value.copy(lastMeasuredDate = DateUtils.daysAgo(2)))
            }
            val viewModel = oieViewModel(repository = repository, profileStore = profile, contextRepo = context)
            advanceUntilIdle()

            val state = viewModel.oieState.value as OieUiState.Success
            assertEquals(listOf("2026-05-10"), state.measurements.map { it.measured.take(10) })
            assertEquals(DateUtils.daysAgo(2), state.lastMeasuredDate)
            assertEquals(DateUtils.daysAgo(2), context.selectedContext.value.lastMeasuredDate)
            assertTrue(lines.any { it.message == "Latest measured day load failed" && it.error?.message == "offline" })
            assertEquals(false, state.latestKnown)
        }
    }

    @Test
    fun `refresh with a custom range asks the window afresh and a failed refresh uses its kept day`() = runTest {
        recordingAppLog {
            val yesterday = DateUtils.daysAgo(1)
            val window = LoadMeasuredOieUseCase.rangeOf(DateRangePreset.DAYS_7, null, DateUtils.today())
            var windowFails = false
            val repository = RangeRecordingRepository({ range ->
                if (range == window && windowFails) error("offline")
                val day = if (range == window) yesterday else "2026-05-10"
                listOf(OieMeasurement(measured = "$day 01:00:00", value = "20", station = 23, indicator = 44))
            })
            val profile = FakeUserProfileRepository()
            val context = customContext(profile, "2026-05-01", "2026-05-20")
            val viewModel = oieViewModel(repository = repository, profileStore = profile, contextRepo = context)
            advanceUntilIdle()

            viewModel.fetchOieData()
            advanceUntilIdle()
            assertEquals("Refresh asks the window again", 2, repository.ranges.count { it == window })

            windowFails = true
            viewModel.fetchOieData()
            advanceUntilIdle()
            val state = viewModel.oieState.value as OieUiState.Success
            assertEquals(yesterday, state.lastMeasuredDate)
            assertEquals(true, state.latestKnown)
            assertEquals(yesterday, context.selectedContext.value.lastMeasuredDate)
        }
    }

    @Test
    fun `a date published while the custom range loads is not overwritten after a failed window load`() = runTest {
        recordingAppLog {
            val window = LoadMeasuredOieUseCase.rangeOf(DateRangePreset.DAYS_7, null, DateUtils.today())
            val customGate = CompletableDeferred<Unit>()
            val repository = object : IOieRepository by RangeRecordingRepository({ emptyList() }) {
                override suspend fun getOieData(range: String, station: OieStation): List<OieMeasurement> {
                    if (range == window) error("offline")
                    customGate.await()
                    return listOf(OieMeasurement(measured = "2026-05-10 01:00:00", value = "20", station = 23, indicator = 44))
                }
            }
            val profile = FakeUserProfileRepository()
            val context = customContext(profile, "2026-05-01", "2026-05-20")
            val viewModel = oieViewModel(repository = repository, profileStore = profile, contextRepo = context)
            advanceUntilIdle()

            context.transformContext { it.copy(lastMeasuredDate = DateUtils.daysAgo(1)) }
            customGate.complete(Unit)
            advanceUntilIdle()

            assertEquals(false, (viewModel.oieState.value as OieUiState.Success).latestKnown)
            assertEquals(DateUtils.daysAgo(1), context.selectedContext.value.lastMeasuredDate)
        }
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

    private val lateEveningClock = TestClock("2026-05-14T21:30:00Z")

    private fun TestScope.presetWindowOn(clock: TestClock, value: String): OieUiState.Success {
        val rows = (0..20).map { offset ->
            OieMeasurement(measured = "${DateUtils.addDays("2026-05-20", -offset)} 01:00:00", value = value, station = 23, indicator = 44)
        }
        val repository = FakeOieRepository(rows)
        val viewModel = oieViewModel(
            repository = repository,
            profileStore = FakeUserProfileRepository(),
            contextRepo = selectedContextRepository(clock = clock),
            loadMeasured = LoadMeasuredOieUseCase(repository) { DateUtils.today(clock) },
        )
        viewModel.selectPreset(DateRangePreset.DAYS_7)
        advanceUntilIdle()
        return viewModel.oieState.value as OieUiState.Success
    }

    @Test
    fun `the 7-day preset window ends on the clock's Tallinn day`() = runTest {
        val state = presetWindowOn(lateEveningClock, "10")

        assertEquals("2026-05-15", state.lastMeasuredDate)
        assertEquals((0..6).map { DateUtils.addDays("2026-05-09", it) }, state.measurements.map { it.measured.take(10) }.distinct().sorted())
    }

    @Test
    fun `with no measured day the 7-day preset window is the clock's last seven days`() = runTest {
        val state = presetWindowOn(lateEveningClock, " ")

        assertEquals(null, state.lastMeasuredDate)
        assertEquals((0..6).map { DateUtils.addDays("2026-05-09", it) }, state.measurements.map { it.measured.take(10) }.distinct().sorted())
    }
}
