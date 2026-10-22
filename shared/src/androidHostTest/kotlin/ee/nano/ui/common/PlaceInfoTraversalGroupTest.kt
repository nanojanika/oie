package ee.nano.ui.common

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class PlaceInfoTraversalGroupTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `station chips and the explanation share one traversal group, with the date chips`() =
        assertGrouped(showDateRange = true)

    @Test
    fun `station chips and the explanation share one traversal group, place only`() =
        assertGrouped(showDateRange = false)

    private fun assertGrouped(showDateRange: Boolean) {
        val lang = AppLanguage.ET
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    SharedContextExpandedControls(
                        selectedContext = SelectedAppContext(),
                        profile = UserProfile(),
                        linkedChildren = emptyList(),
                        dependents = emptyList(),
                        onPersonTargetChanged = {},
                        onDateRangePresetChanged = {},
                        onSharedDateRangeChanged = { _, _, _ -> },
                        onSelectedStationChanged = {},
                        showDateRange = showDateRange,
                        showPerson = false
                    )
                }
            }
        }

        val info = AppStrings.get("context.place_info", lang)
        val groups = composeRule.onAllNodes(
            SemanticsMatcher.expectValue(SemanticsProperties.IsTraversalGroup, true),
            useUnmergedTree = true
        ).fetchSemanticsNodes()
        val holding = groups.filter { info in texts(it) }
        assertEquals("exactly one traversal group holds the explanation", 1, holding.size)

        val order = texts(holding.single())
        val stationPositions = PollenStation.entries.map { station ->
            order.indexOf(station.name(lang)).also { assertTrue("${station.name(lang)} is outside the group", it >= 0) }
        }
        assertEquals("the explanation follows the last station chip", stationPositions.max() + 1, order.indexOf(info))
        composeRule.onAllNodesWithText(info, useUnmergedTree = true).fetchSemanticsNodes().let {
            assertEquals(1, it.size)
        }
    }

    private fun texts(node: SemanticsNode): List<String> =
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            node.children.flatMap { texts(it) }
}
