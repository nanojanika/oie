package ee.nano.ui.pollen

import ee.nano.testsupport.FakePollenRepository
import kotlinx.coroutines.test.TestScope
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.daysAgo
import ee.nano.testsupport.today
import ee.nano.testsupport.recordingAppLog
import ee.nano.testsupport.FakeUserProfileRepository
import android.util.Log
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.DateRange
import kotlinx.coroutines.CompletableDeferred
import ee.nano.domain.enum.PollenTrend
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.ui.common.ShownPeriod
import ee.nano.ui.common.errorStateMessageKey
import ee.nano.domain.model.RemoteFetchException
import ee.nano.domain.repository.IPollenRepository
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
import ee.nano.testsupport.pollenViewModel
import ee.nano.testsupport.selectedContextRepository
import ee.nano.domain.usecase.LoadMeasuredPollenUseCase

@OptIn(ExperimentalCoroutinesApi::class)
class PollenViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `fetchPollenData includes placeholders for today or future`() = runTest {
        val today = DateUtils.today()
        val yesterday = DateUtils.daysAgo(1)
        val dayBefore = DateUtils.daysAgo(2)

        val rawData = listOf(
            PollenMeasurement(measured = "${dayBefore} 01:00:00", value = "10", station = 23, indicator = 44),
            PollenMeasurement(measured = "${yesterday} 01:00:00", value = "Ei tuvastatud", station = 23, indicator = 44),
            PollenMeasurement(measured = "${today} 01:00:00", value = "Ei tuvastatud", station = 23, indicator = 44)
        )

        val repository = FakePollenRepository(rawData)
        val viewModel = pollenViewModel(repository = repository, profileStore = FakeUserProfileRepository())

        viewModel.fetchPollenData()
        advanceUntilIdle()

        val state = viewModel.pollenState.value
        assertTrue(state is PollenUiState.Success)
        state as PollenUiState.Success

        assertEquals(yesterday, state.lastMeasuredDate)
    }

    @Test
    fun `fetchPollenData includes Ei tuvastatud for past dates`() = runTest {
        val yesterday = DateUtils.daysAgo(1)
        val dayBefore = DateUtils.daysAgo(2)
        
        val rawData = listOf(
            PollenMeasurement(measured = "${dayBefore} 01:00:00", value = "10", station = 23, indicator = 44),
            PollenMeasurement(measured = "${yesterday} 01:00:00", value = "Ei tuvastatud", station = 23, indicator = 44)
        )
        
        val repository = FakePollenRepository(rawData)
        val viewModel = pollenViewModel(repository = repository, profileStore = FakeUserProfileRepository())
        
        viewModel.fetchPollenData()
        advanceUntilIdle()
        
        val state = viewModel.pollenState.value as PollenUiState.Success
        
        assertEquals(yesterday, state.lastMeasuredDate)
    }

    @Test
    fun `a lost connection shows the offline error state and an http error the server one`() = runTest {
        RemoteErrorKind.entries.forEach { kind ->
            val failure = RemoteFetchException(kind, "failed")
            val repository = object : IPollenRepository {
                override suspend fun getPollenData(range: String, station: PollenStation): List<PollenMeasurement> = throw failure
                override suspend fun getPollenDataCustom(indicators: String, range: String, station: PollenStation): List<PollenMeasurement> = throw failure
                override suspend fun getPollenDataForMonth(year: Int, month: Int, station: PollenStation): List<PollenMeasurement> = throw failure
            }
            val viewModel = pollenViewModel(repository = repository, profileStore = FakeUserProfileRepository())

            viewModel.fetchPollenData()
            advanceUntilIdle()

            assertEquals(PollenUiState.Error(kind), viewModel.pollenState.value)
        }
        assertEquals("error.offline", errorStateMessageKey(RemoteErrorKind.OFFLINE))
        assertEquals("error.server", errorStateMessageKey(RemoteErrorKind.SERVER))
    }

    @Test
    fun `an ohuseire 5xx marks the error as the source being down and names it in the message`() = runTest {
        listOf(503 to true, 404 to false).forEach { (status, sourceDown) ->
            val failure = RemoteFetchException(
                RemoteErrorKind.SERVER, "Ohuseire fetch failed",
                RemoteFetchException(RemoteErrorKind.SERVER, "HTTP $status", httpStatus = status)
            )
            val repository = object : IPollenRepository {
                override suspend fun getPollenData(range: String, station: PollenStation): List<PollenMeasurement> = throw failure
                override suspend fun getPollenDataCustom(indicators: String, range: String, station: PollenStation): List<PollenMeasurement> = throw failure
                override suspend fun getPollenDataForMonth(year: Int, month: Int, station: PollenStation): List<PollenMeasurement> = throw failure
            }
            val viewModel = pollenViewModel(repository = repository, profileStore = FakeUserProfileRepository())

            viewModel.fetchPollenData()
            advanceUntilIdle()

            val error = PollenUiState.Error(RemoteErrorKind.SERVER, sourceServerFailure = sourceDown)
            assertEquals(error, viewModel.pollenState.value)
            assertEquals(if (sourceDown) "pollen.error.source_server" else "error.server", pollenErrorMessageKey(error))
        }
    }

    @Test
    fun `a failed load shows the error state and logs the cause instead of carrying it`() = runTest {
        val failure = IllegalStateException("socket closed at ohuseire")
        val repository = object : IPollenRepository {
            override suspend fun getPollenData(range: String, station: PollenStation): List<PollenMeasurement> = throw failure
            override suspend fun getPollenDataCustom(indicators: String, range: String, station: PollenStation): List<PollenMeasurement> = throw failure
            override suspend fun getPollenDataForMonth(year: Int, month: Int, station: PollenStation): List<PollenMeasurement> = throw failure
        }
        recordingAppLog { lines ->
            val viewModel = pollenViewModel(repository = repository, profileStore = FakeUserProfileRepository())

            viewModel.fetchPollenData()
            advanceUntilIdle()

            assertEquals(PollenUiState.Error(RemoteErrorKind.SERVER), viewModel.pollenState.value)
            assertTrue(lines.any { it.priority == Log.WARN && it.error === failure })
        }
    }

    @Test
    fun `fetchPollenData treats 0 as a measurement for identifying latest day`() = runTest {
        val yesterday = DateUtils.daysAgo(1)
        val dayBefore = DateUtils.daysAgo(2)
        
        val rawData = listOf(
            PollenMeasurement(measured = "${dayBefore} 01:00:00", value = "10", station = 23, indicator = 44),
            PollenMeasurement(measured = "${yesterday} 01:00:00", value = "0", station = 23, indicator = 44)
        )
        
        val repository = FakePollenRepository(rawData)
        val viewModel = pollenViewModel(repository = repository, profileStore = FakeUserProfileRepository())
        
        viewModel.fetchPollenData()
        advanceUntilIdle()
        
        val state = viewModel.pollenState.value as PollenUiState.Success
        
        assertEquals(yesterday, state.lastMeasuredDate)
    }

    @Test
    fun `fetchPollenData includes intermediate zero measurements`() = runTest {
        val today = DateUtils.today()
        val yesterday = DateUtils.daysAgo(1)
        val dayBefore = DateUtils.daysAgo(2)

        val rawData = listOf(
            PollenMeasurement(measured = "${dayBefore} 01:00:00", value = "10", station = 23, indicator = 44),
            PollenMeasurement(measured = "${yesterday} 01:00:00", value = "0", station = 23, indicator = 44),
            PollenMeasurement(measured = "${today} 01:00:00", value = "5", station = 23, indicator = 44)
        )

        val repository = FakePollenRepository(rawData)
        val viewModel = pollenViewModel(repository = repository, profileStore = FakeUserProfileRepository())

        viewModel.fetchPollenData()
        advanceUntilIdle()

        val state = viewModel.pollenState.value as PollenUiState.Success

        assertEquals(today, state.lastMeasuredDate)
        assertEquals(3, state.measurements.groupBy { it.measured.take(10) }.size)
    }

    @Test
    fun `fetchPollenData snaps to last measured date for 7 days preset`() = runTest {
        val today = DateUtils.today()
        val lastMeasured = DateUtils.addDays(today, -5)
        
        val rawData = (0..20).map { offset ->
            val date = DateUtils.addDays(today, -offset)
            val value = if (date <= lastMeasured) "10" else " "
            PollenMeasurement(measured = "${date} 01:00:00", value = value, station = 23, indicator = 44)
        }
        
        val repository = FakePollenRepository(rawData)
        val viewModel = pollenViewModel(repository = repository, profileStore = FakeUserProfileRepository())
        
        viewModel.selectPreset(ee.nano.domain.enum.DateRangePreset.DAYS_7)
        advanceUntilIdle()
        
        val state = viewModel.pollenState.value as PollenUiState.Success
        
        assertEquals(7, state.measurements.size)
        assertEquals(lastMeasured, state.measurements.maxOf { it.measured.take(10) })
        
        val expectedStart = DateUtils.addDays(lastMeasured, -6)
        assertEquals(expectedStart, state.measurements.minOf { it.measured.take(10) })
        assertEquals(lastMeasured, state.lastMeasuredDate)
    }

    @Test
    fun `toggleShowSymptoms to false clears symptomsByDate`() = runTest {
        val repository = FakePollenRepository(emptyList())
        val userProfileRepository = FakeUserProfileRepository()
        val viewModel = pollenViewModel(repository = repository, profileStore = userProfileRepository)

        assertTrue(viewModel.showSymptoms.value)

        viewModel.toggleShowSymptoms()
        advanceUntilIdle()

        assertEquals(false, viewModel.showSymptoms.value)
        assertTrue(viewModel.symptomMarkedDates.value.isEmpty())
        assertTrue(viewModel.symptomsByDate.value.isEmpty())
    }

    @Test
    fun `setStation updates selectedStation flow and triggers data fetch with correct station`() = runTest {
        val repository = FakePollenRepository(emptyList())
        val userProfileRepository = FakeUserProfileRepository()
        val viewModel = pollenViewModel(repository = repository, profileStore = userProfileRepository)

        assertEquals(PollenStation.TALLINN, viewModel.selectedStation.value)

        viewModel.setStation(PollenStation.TARTU)
        advanceUntilIdle()

        assertEquals(PollenStation.TARTU, viewModel.selectedStation.value)
        assertEquals(PollenStation.TARTU, repository.lastStation)
    }


    @Test
    fun `the city follows the shared context and a load publishes its last measured date there`() = runTest {
        val yesterday = DateUtils.daysAgo(1)
        val repository = FakePollenRepository(
            listOf(PollenMeasurement(measured = "$yesterday 01:00:00", value = "20", station = 23, indicator = 44, isForecast = false))
        )
        val profile = FakeUserProfileRepository()
        val context = selectedContextRepository(profile)
        val viewModel = pollenViewModel(repository = repository, profileStore = profile, contextRepo = context)
        advanceUntilIdle()
        assertEquals(yesterday, context.selectedContext.value.lastMeasuredDate)

        context.updateContext(context.selectedContext.value.copy(station = PollenStation.TARTU, lastMeasuredDate = null))
        advanceUntilIdle()

        assertEquals(PollenStation.TARTU, viewModel.selectedStation.value)
        assertEquals(PollenStation.TARTU, repository.lastStation)
        assertEquals("the new city's load publishes for that city", yesterday, context.selectedContext.value.lastMeasuredDate)
    }

    private class RangeRecordingRepository(
        private val data: (String) -> List<PollenMeasurement>,
        private val gates: Map<Int, CompletableDeferred<Unit>> = emptyMap()
    ) : IPollenRepository {
        val ranges = mutableListOf<String>()
        override suspend fun getPollenData(range: String, station: PollenStation): List<PollenMeasurement> {
            val call = ranges.size
            ranges += range
            gates[call]?.await()
            return data(range)
        }
        override suspend fun getPollenDataCustom(indicators: String, range: String, station: PollenStation) = data(range)
        override suspend fun getPollenDataForMonth(year: Int, month: Int, station: PollenStation) = data("")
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
        val viewModel = pollenViewModel(repository = repository, profileStore = profile, contextRepo = context)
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
        val viewModel = pollenViewModel(repository = repository, profileStore = profile, contextRepo = customContext(profile, "2026-08-01", "2026-08-20"))
        advanceUntilIdle()

        assertEquals(setOf(LoadMeasuredPollenUseCase.rangeOf(DateRangePreset.DAYS_7, null, DateUtils.today()), "01.08.2026,20.08.2026"), repository.ranges.toSet())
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
        val viewModel = pollenViewModel(
            repository = repository, profileStore = profile, contextRepo = context,
            loadMeasured = LoadMeasuredPollenUseCase(repository, today = { today })
        )
        advanceUntilIdle()

        val loaded = LoadMeasuredPollenUseCase.rangeOf(DateRangePreset.DAYS_7, start to today, today)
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
                listOf(PollenMeasurement(measured = "$day 01:00:00", value = "20", station = 23, indicator = 44))
            },
            gates = mapOf(0 to olderGate)
        )
        val profile = FakeUserProfileRepository()
        val context = selectedContextRepository(profile)
        val viewModel = pollenViewModel(repository = repository, profileStore = profile, contextRepo = context)
        advanceUntilIdle()

        context.updateContext(context.selectedContext.value.copy(useCustomRange = true, dateRange = DateRange.of("2026-08-01", "2026-08-20")))
        advanceUntilIdle()
        olderGate.complete(Unit)
        advanceUntilIdle()

        val state = viewModel.pollenState.value as PollenUiState.Success
        assertEquals(listOf("2026-08-10"), state.measurements.map { it.measured.take(10) })
        assertEquals("the city's latest day, not the custom range's", DateUtils.daysAgo(1), state.lastMeasuredDate)
    }

    @Test
    fun `a past custom range shows its rows but publishes the city's latest measured day`() = runTest {
        val yesterday = DateUtils.daysAgo(1)
        val repository = RangeRecordingRepository({ range ->
            val day = if (range == "01.05.2026,20.05.2026") "2026-05-10" else yesterday
            listOf(PollenMeasurement(measured = "$day 01:00:00", value = "20", station = 23, indicator = 44))
        })
        val profile = FakeUserProfileRepository()
        val context = customContext(profile, "2026-05-01", "2026-05-20")
        val viewModel = pollenViewModel(repository = repository, profileStore = profile, contextRepo = context)
        advanceUntilIdle()

        val state = viewModel.pollenState.value as PollenUiState.Success
        assertEquals(listOf("2026-05-10"), state.measurements.map { it.measured.take(10) })
        assertEquals(yesterday, state.lastMeasuredDate)
        assertEquals(yesterday, context.selectedContext.value.lastMeasuredDate)

        context.updateContext(context.selectedContext.value.copy(dateRange = DateRange.of("2026-04-01", "2026-04-20")))
        advanceUntilIdle()
        assertEquals(1, repository.ranges.count { it == LoadMeasuredPollenUseCase.rangeOf(DateRangePreset.DAYS_7, null, DateUtils.today()) })
        assertEquals(yesterday, context.selectedContext.value.lastMeasuredDate)
    }

    @Test
    fun `a failed window load still shows the custom range and keeps the city's date`() = runTest {
        recordingAppLog { lines ->
            val window = LoadMeasuredPollenUseCase.rangeOf(DateRangePreset.DAYS_7, null, DateUtils.today())
            val repository = RangeRecordingRepository({ range ->
                if (range == window) error("offline")
                listOf(PollenMeasurement(measured = "2026-05-10 01:00:00", value = "20", station = 23, indicator = 44))
            })
            val profile = FakeUserProfileRepository()
            val context = customContext(profile, "2026-05-01", "2026-05-20").apply {
                updateContext(selectedContext.value.copy(lastMeasuredDate = DateUtils.daysAgo(2)))
            }
            val viewModel = pollenViewModel(repository = repository, profileStore = profile, contextRepo = context)
            advanceUntilIdle()

            val state = viewModel.pollenState.value as PollenUiState.Success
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
            val window = LoadMeasuredPollenUseCase.rangeOf(DateRangePreset.DAYS_7, null, DateUtils.today())
            var windowFails = false
            val repository = RangeRecordingRepository({ range ->
                if (range == window && windowFails) error("offline")
                val day = if (range == window) yesterday else "2026-05-10"
                listOf(PollenMeasurement(measured = "$day 01:00:00", value = "20", station = 23, indicator = 44))
            })
            val profile = FakeUserProfileRepository()
            val context = customContext(profile, "2026-05-01", "2026-05-20")
            val viewModel = pollenViewModel(repository = repository, profileStore = profile, contextRepo = context)
            advanceUntilIdle()

            viewModel.fetchPollenData()
            advanceUntilIdle()
            assertEquals("Refresh asks the window again", 2, repository.ranges.count { it == window })

            windowFails = true
            viewModel.fetchPollenData()
            advanceUntilIdle()
            val state = viewModel.pollenState.value as PollenUiState.Success
            assertEquals(yesterday, state.lastMeasuredDate)
            assertEquals(true, state.latestKnown)
            assertEquals(yesterday, context.selectedContext.value.lastMeasuredDate)
        }
    }

    @Test
    fun `a date published while the custom range loads is not overwritten after a failed window load`() = runTest {
        recordingAppLog {
            val window = LoadMeasuredPollenUseCase.rangeOf(DateRangePreset.DAYS_7, null, DateUtils.today())
            val customGate = CompletableDeferred<Unit>()
            val repository = object : IPollenRepository by RangeRecordingRepository({ emptyList() }) {
                override suspend fun getPollenData(range: String, station: PollenStation): List<PollenMeasurement> {
                    if (range == window) error("offline")
                    customGate.await()
                    return listOf(PollenMeasurement(measured = "2026-05-10 01:00:00", value = "20", station = 23, indicator = 44))
                }
            }
            val profile = FakeUserProfileRepository()
            val context = customContext(profile, "2026-05-01", "2026-05-20")
            val viewModel = pollenViewModel(repository = repository, profileStore = profile, contextRepo = context)
            advanceUntilIdle()

            context.transformContext { it.copy(lastMeasuredDate = DateUtils.daysAgo(1)) }
            customGate.complete(Unit)
            advanceUntilIdle()

            assertEquals(false, (viewModel.pollenState.value as PollenUiState.Success).latestKnown)
            assertEquals(DateUtils.daysAgo(1), context.selectedContext.value.lastMeasuredDate)
        }
    }

    @Test
    fun `oietolm exposes no forecast row even when the repository hands it one`() = runTest {
        val yesterday = DateUtils.daysAgo(1)
        val dayBefore = DateUtils.daysAgo(2)

        val blended = listOf(
            PollenMeasurement(measured = "$dayBefore 01:00:00", value = "10", station = 23, indicator = 44, isForecast = false),
            PollenMeasurement(measured = "$yesterday 01:00:00", value = "20", station = 23, indicator = 44, isForecast = false),
            PollenMeasurement(measured = "$yesterday 02:00:00", value = "99", station = 23, indicator = 45, isForecast = true)
        )

        val viewModel = pollenViewModel(repository = FakePollenRepository(blended), profileStore = FakeUserProfileRepository())
        viewModel.fetchPollenData()
        advanceUntilIdle()

        val state = viewModel.pollenState.value
        assertTrue(state is PollenUiState.Success)
        state as PollenUiState.Success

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

        val viewModel = pollenViewModel(
            repository = FakePollenRepository(
                listOf(
                    PollenMeasurement(measured = "$yesterday 01:00:00", value = "10", station = 23, indicator = 44, isForecast = false),
                    PollenMeasurement(measured = "$yesterday 02:00:00", value = "500", station = 23, indicator = 44, isForecast = true)
                )
            ),
            profileStore = FakeUserProfileRepository()
        )
        viewModel.fetchPollenData()
        advanceUntilIdle()

        val state = viewModel.pollenState.value as PollenUiState.Success
        val birch = state.stats[44]
        assertTrue("indicator 44 stats missing - the assertion would be vacuous", birch != null)
        assertEquals(10f, birch!!.maxValue, 0.001f)
    }

    @Test
    fun `a species with a single reading has no trend`() = runTest {
        val yesterday = DateUtils.daysAgo(1)
        val viewModel = pollenViewModel(
            repository = FakePollenRepository(
                listOf(PollenMeasurement(measured = "$yesterday 01:00:00", value = "10", station = 23, indicator = 44))
            ),
            profileStore = FakeUserProfileRepository()
        )
        viewModel.fetchPollenData()
        advanceUntilIdle()

        val birch = (viewModel.pollenState.value as PollenUiState.Success).stats[44]
        assertTrue("indicator 44 stats missing - the assertion would be vacuous", birch != null)
        assertEquals(PollenTrend.STABLE, birch!!.trend)
    }

    private val lateEveningClock = TestClock("2026-05-14T21:30:00Z")

    private fun TestScope.presetWindowOn(clock: TestClock, value: String): PollenUiState.Success {
        val rows = (0..20).map { offset ->
            PollenMeasurement(measured = "${DateUtils.addDays("2026-05-20", -offset)} 01:00:00", value = value, station = 23, indicator = 44)
        }
        val repository = FakePollenRepository(rows)
        val viewModel = pollenViewModel(
            repository = repository,
            profileStore = FakeUserProfileRepository(),
            contextRepo = selectedContextRepository(clock = clock),
            loadMeasured = LoadMeasuredPollenUseCase(repository) { DateUtils.today(clock) },
        )
        viewModel.selectPreset(DateRangePreset.DAYS_7)
        advanceUntilIdle()
        return viewModel.pollenState.value as PollenUiState.Success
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
