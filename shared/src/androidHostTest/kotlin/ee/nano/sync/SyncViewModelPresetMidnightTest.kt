package ee.nano.sync

import androidx.lifecycle.SavedStateHandle
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.customRangeOrNull
import ee.nano.testsupport.FakePersonCacheRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.syncViewModel
import ee.nano.testsupport.selectedContextRepository
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SyncViewModelPresetMidnightTest {

    private val dispatcher = StandardTestDispatcher()
    private val profileStore = FakeUserProfileRepository()
    private val sync = FakeSyncRoles().apply { currentUid.value = "parent" }

    private val clock = TestClock("2026-10-15T20:30:00Z")
    private val contextRepo = selectedContextRepository(profileStore, clock)
    private val originalZone: TimeZone = TimeZone.getDefault()

    init {
        Dispatchers.setMain(dispatcher)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(originalZone)
        Dispatchers.resetMain()
    }

    private fun viewModel(savedState: SavedStateHandle = SavedStateHandle()) = syncViewModel(
        profileStore = profileStore,
        personCache = FakePersonCacheRepository(profileStore),
        contextRepo = contextRepo,
        sync = sync,
        clock = clock,
        savedState = savedState,
    ).also { dispatcher.scheduler.runCurrent() }

    private fun pastMidnight() {
        clock.now = Instant.parse("2026-10-15T21:30:00Z")
    }

    @Test
    fun `a preset picked before midnight ends on the new day after it`() {
        val vm = viewModel()
        vm.setDateRangePreset(DateRangePreset.DAYS_30)
        assertEquals(DateRange("2026-09-16", "2026-10-15"), contextRepo.selectedContext.value.dateRange)
        assertFalse("the same day moves nothing", vm.followTodayInPresetPeriod())

        pastMidnight()

        assertTrue(vm.followTodayInPresetPeriod())
        dispatcher.scheduler.runCurrent()
        val context = contextRepo.selectedContext.value
        assertEquals(DateRange("2026-09-17", "2026-10-16"), context.dateRange)
        assertEquals(DateRangePreset.DAYS_30, context.dateRangePreset)
        assertFalse(context.useCustomRange)
        assertNull(context.customRangeOrNull())
        assertEquals("2026-09-17", vm.sharedStartDate.value)
        assertEquals("2026-10-16", vm.sharedEndDate.value)
        assertFalse("once per day", vm.followTodayInPresetPeriod())
    }

    @Test
    fun `a custom range stays as chosen past midnight`() {
        val vm = viewModel()
        vm.setSharedDateRange("2026-10-01", "2026-10-15")
        pastMidnight()

        assertFalse(vm.followTodayInPresetPeriod())
        assertEquals(DateRange("2026-10-01", "2026-10-15"), contextRepo.selectedContext.value.dateRange)
        assertTrue(contextRepo.selectedContext.value.useCustomRange)
        assertEquals("2026-10-15", vm.sharedEndDate.value)
    }

    @Test
    fun `a preset period left from an earlier day, as the start-up seed can be, moves to the clock's day`() {
        val vm = viewModel()
        contextRepo.transformContext {
            it.copy(dateRangePreset = DateRangePreset.DAYS_30, useCustomRange = false, dateRange = DateRange("2026-09-16", "2026-10-15"))
        }
        pastMidnight()

        assertTrue(vm.followTodayInPresetPeriod())

        assertEquals(DateRange("2026-09-17", "2026-10-16"), contextRepo.selectedContext.value.dateRange)
    }

    @Test
    fun `the account deletion's empty reset stays empty, and a failed deletion puts the custom range back`() {
        val vm = viewModel()
        vm.setSharedDateRange("2026-10-01", "2026-10-15")
        val before = contextRepo.selectedContext.value
        val reset = SelectedAppContext(dateRange = DateRange(), dateRangePreset = DateRangePreset.DAYS_30, useCustomRange = false)
        contextRepo.updateContext(reset)
        pastMidnight()

        assertFalse("a tick during the deletion", vm.followTodayInPresetPeriod())
        assertEquals(DateRange(), contextRepo.selectedContext.value.dateRange)

        contextRepo.transformContext { restored(it, reset, before) }
        assertEquals(DateRange("2026-10-01", "2026-10-15"), contextRepo.selectedContext.value.dateRange)
        assertTrue(contextRepo.selectedContext.value.useCustomRange)
        assertFalse(vm.followTodayInPresetPeriod())
    }

    @Test
    fun `a restored preset ends on the clock's day`() {
        pastMidnight()
        val handle = SavedStateHandle()
        SavedPeriod(DateRangePreset.DAYS_7, custom = null).write(handle)

        viewModel(handle)

        assertEquals(DateRange("2026-10-10", "2026-10-16"), contextRepo.selectedContext.value.dateRange)
    }

    @Test
    fun `followToday checks at once and again after each interval until cancelled`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.setDateRangePreset(DateRangePreset.DAYS_7)
        val job = backgroundScope.launch { vm.followToday(interval = 1.seconds) }
        runCurrent()
        assertEquals("2026-10-15", contextRepo.selectedContext.value.dateRange.endIso)

        pastMidnight()
        advanceTimeBy(999.milliseconds)
        assertEquals("not before the next check", "2026-10-15", contextRepo.selectedContext.value.dateRange.endIso)
        advanceTimeBy(2.milliseconds)
        assertEquals(DateRange("2026-10-10", "2026-10-16"), contextRepo.selectedContext.value.dateRange)

        job.cancel()
        clock.now = Instant.parse("2026-10-16T21:30:00Z")
        advanceTimeBy(5.seconds)
        assertEquals("cancelled: no more checks", "2026-10-16", contextRepo.selectedContext.value.dateRange.endIso)
    }
}
