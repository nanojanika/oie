package ee.nano.ui

import androidx.lifecycle.SavedStateHandle
import ee.nano.domain.enum.ActiveTab
import ee.nano.testsupport.FakeForecastRepository
import ee.nano.testsupport.FakePollenRepository
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.pollenForecastViewModel
import ee.nano.testsupport.pollenViewModel
import ee.nano.ui.forecast.PollenForecastViewModel
import ee.nano.ui.pollen.PollenViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SectionTabSavedStateTest {

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private fun pollen(handle: SavedStateHandle) =
        pollenViewModel(repository = FakePollenRepository(emptyList()), profileStore = FakeUserProfileRepository(), savedState = handle)

    private fun forecast(handle: SavedStateHandle) =
        pollenForecastViewModel(repository = FakeForecastRepository(), profileRepository = FakeUserProfileRepository(), savedState = handle)

    @Test
    fun `the pollen tab is saved and a rebuilt view model shows it`() {
        val handle = SavedStateHandle()
        pollen(handle).setTab(ActiveTab.HISTORY)
        assertEquals("HISTORY", handle[PollenViewModel.KEY_ACTIVE_TAB])

        assertEquals(ActiveTab.HISTORY, pollen(SavedStateHandle(mapOf(PollenViewModel.KEY_ACTIVE_TAB to "HISTORY"))).activeTab.value)
    }

    @Test
    fun `the forecast tab is saved and a rebuilt view model shows it`() {
        val handle = SavedStateHandle()
        forecast(handle).setTab(ActiveTab.HISTORY)
        assertEquals("HISTORY", handle[PollenForecastViewModel.KEY_ACTIVE_TAB])

        val restored = forecast(SavedStateHandle(mapOf(PollenForecastViewModel.KEY_ACTIVE_TAB to "HISTORY")))
        assertEquals(ActiveTab.HISTORY, restored.activeTab.value)
    }

    @Test
    fun `nothing or an unknown saved name starts on Trendid`() {
        assertEquals(ActiveTab.CURRENT, pollen(SavedStateHandle()).activeTab.value)
        assertEquals(ActiveTab.CURRENT, forecast(SavedStateHandle(mapOf(PollenForecastViewModel.KEY_ACTIVE_TAB to "GONE"))).activeTab.value)
    }
}
