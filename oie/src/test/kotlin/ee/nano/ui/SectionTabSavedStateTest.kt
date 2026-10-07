package ee.nano.ui

import androidx.lifecycle.SavedStateHandle
import ee.nano.domain.enum.ActiveTab
import ee.nano.testsupport.FakeForecastRepository
import ee.nano.testsupport.FakeOieRepository
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.oieForecastViewModel
import ee.nano.testsupport.oieViewModel
import ee.nano.ui.forecast.OieForecastViewModel
import ee.nano.ui.oie.OieViewModel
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

    private fun oie(handle: SavedStateHandle) =
        oieViewModel(repository = FakeOieRepository(emptyList()), profileStore = FakeUserProfileRepository(), savedState = handle)

    private fun forecast(handle: SavedStateHandle) =
        oieForecastViewModel(repository = FakeForecastRepository(), profileRepository = FakeUserProfileRepository(), savedState = handle)

    @Test
    fun `the pollen tab is saved and a rebuilt view model shows it`() {
        val handle = SavedStateHandle()
        oie(handle).setTab(ActiveTab.HISTORY)
        assertEquals("HISTORY", handle[OieViewModel.KEY_ACTIVE_TAB])

        assertEquals(ActiveTab.HISTORY, oie(SavedStateHandle(mapOf(OieViewModel.KEY_ACTIVE_TAB to "HISTORY"))).activeTab.value)
    }

    @Test
    fun `the forecast tab is saved and a rebuilt view model shows it`() {
        val handle = SavedStateHandle()
        forecast(handle).setTab(ActiveTab.HISTORY)
        assertEquals("HISTORY", handle[OieForecastViewModel.KEY_ACTIVE_TAB])

        val restored = forecast(SavedStateHandle(mapOf(OieForecastViewModel.KEY_ACTIVE_TAB to "HISTORY")))
        assertEquals(ActiveTab.HISTORY, restored.activeTab.value)
    }

    @Test
    fun `nothing or an unknown saved name starts on Trendid`() {
        assertEquals(ActiveTab.CURRENT, oie(SavedStateHandle()).activeTab.value)
        assertEquals(ActiveTab.CURRENT, forecast(SavedStateHandle(mapOf(OieForecastViewModel.KEY_ACTIVE_TAB to "GONE"))).activeTab.value)
    }
}
