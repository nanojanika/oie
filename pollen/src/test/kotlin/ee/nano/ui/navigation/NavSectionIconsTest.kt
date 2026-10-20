package ee.nano.ui.navigation

import android.app.Application
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import ee.nano.R
import ee.nano.domain.enum.NavSection
import ee.nano.testsupport.RobolectricSdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class NavSectionIconsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val expected: Map<Pair<NavSection, Boolean>, Any> = mapOf(
        (NavSection.POLLEN to true) to R.drawable.ic_local_florist,
        (NavSection.POLLEN to false) to R.drawable.ic_local_florist_outlined,
        (NavSection.DIARY to true) to R.drawable.ic_calendar_month,
        (NavSection.DIARY to false) to R.drawable.ic_calendar_month_outlined,
        (NavSection.ANALYSIS to true) to R.drawable.ic_auto_graph,
        (NavSection.ANALYSIS to false) to R.drawable.ic_auto_graph_outlined,
        (NavSection.POLLEN_FORECAST to true) to R.drawable.ic_air,
        (NavSection.POLLEN_FORECAST to false) to R.drawable.ic_air_outlined,
        (NavSection.SETTINGS to true) to Icons.Filled.Settings,
        (NavSection.SETTINGS to false) to Icons.Outlined.Settings,
    )

    @Test
    fun `every section and state maps to its icon`() {
        val shown = mutableMapOf<Pair<NavSection, Boolean>, ImageVector>()
        composeRule.setContent {
            NavSection.entries.forEach { section ->
                listOf(true, false).forEach { selected -> shown[section to selected] = section.icon(selected) }
            }
        }
        composeRule.waitForIdle()

        val res = ApplicationProvider.getApplicationContext<Application>().resources
        assertEquals(expected.keys, shown.keys)
        expected.forEach { (key, icon) ->
            val want = if (icon is Int) ImageVector.vectorResource(null, res, icon) else icon
            assertEquals("$key", want, shown.getValue(key))
        }
    }
}
