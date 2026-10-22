package ee.nano.ui.navigation

import android.app.Application
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.test.junit4.v2.createComposeRule
import ee.nano.domain.enum.NavSection
import ee.nano.shared.generated.resources.Res
import ee.nano.shared.generated.resources.ic_air
import ee.nano.shared.generated.resources.ic_air_outlined
import ee.nano.shared.generated.resources.ic_auto_graph
import ee.nano.shared.generated.resources.ic_auto_graph_outlined
import ee.nano.shared.generated.resources.ic_calendar_month
import ee.nano.shared.generated.resources.ic_calendar_month_outlined
import ee.nano.shared.generated.resources.ic_local_florist
import ee.nano.shared.generated.resources.ic_local_florist_outlined
import ee.nano.testsupport.RobolectricSdk
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.vectorResource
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
        (NavSection.POLLEN to true) to Res.drawable.ic_local_florist,
        (NavSection.POLLEN to false) to Res.drawable.ic_local_florist_outlined,
        (NavSection.DIARY to true) to Res.drawable.ic_calendar_month,
        (NavSection.DIARY to false) to Res.drawable.ic_calendar_month_outlined,
        (NavSection.ANALYSIS to true) to Res.drawable.ic_auto_graph,
        (NavSection.ANALYSIS to false) to Res.drawable.ic_auto_graph_outlined,
        (NavSection.POLLEN_FORECAST to true) to Res.drawable.ic_air,
        (NavSection.POLLEN_FORECAST to false) to Res.drawable.ic_air_outlined,
        (NavSection.SETTINGS to true) to Icons.Filled.Settings,
        (NavSection.SETTINGS to false) to Icons.Outlined.Settings,
    )

    @Test
    fun `every section and state maps to its icon`() {
        val shown = mutableMapOf<Pair<NavSection, Boolean>, ImageVector>()
        val wanted = mutableMapOf<Pair<NavSection, Boolean>, ImageVector>()
        composeRule.setContent {
            NavSection.entries.forEach { section ->
                listOf(true, false).forEach { selected -> shown[section to selected] = section.icon(selected) }
            }
            expected.forEach { (key, icon) ->
                wanted[key] = if (icon is DrawableResource) vectorResource(icon) else icon as ImageVector
            }
        }
        composeRule.waitForIdle()

        assertEquals(expected.keys, shown.keys)
        wanted.forEach { (key, icon) ->
            assertEquals("$key", icon, shown.getValue(key))
        }
    }
}
