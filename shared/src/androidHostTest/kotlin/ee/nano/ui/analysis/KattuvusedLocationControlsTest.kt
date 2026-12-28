package ee.nano.ui.analysis

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.SelectedAppContext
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
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp")
open class KattuvusedLocationControlsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.ET
    private val station = PollenStation.TARTU
    private var headerExpanded = false
    private val tabs = listOf("analysis.overlaps_tab", "analysis.table_tab", "analysis.trends_tab")
        .map { AppStrings.get(it, lang) }

    @Test
    fun `the expanded control row shows every location button on every tab, above the tab row`() {
        headerExpanded = true
        render()

        val placeInfo = AppStrings.get("context.place_info", lang)
        tabs.forEach { tab ->
            val tabTop = selectTab(tab).boundsInRoot.top

            val rowNodes = PollenStation.entries.map { s ->
                val chips = composeRule.onAllNodes(hasText(s.name(lang)) and isSelectable()).fetchSemanticsNodes()
                assertEquals("$tab: the ${s.name(lang)} location button must be shown once. $KEEP", 1, chips.size)
                s.name(lang) to chips.single()
            } + composeRule.onAllNodesWithText(placeInfo).fetchSemanticsNodes().let { info ->
                assertEquals("$tab: the location explanation must be shown once. $KEEP", 1, info.size)
                listOf("context.place_info" to info.single())
            }
            rowNodes.forEach { (name, node) ->
                assertTrue(
                    "$tab: $name must sit above the tab row, in the one row shared by all three " +
                        "tabs, not inside one tab's content",
                    node.boundsInRoot.bottom <= tabTop
                )
            }
        }
    }

    @Test
    fun `the collapsed summary names the location on every tab`() {
        render()

        val placeLabel = "${AppStrings.get("context.place", lang)} ${station.name(lang)}"
        val summary = SemanticsMatcher("summary announcing $placeLabel") { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { placeLabel in it }
        }
        tabs.forEach { tab ->
            selectTab(tab)

            assertTrue(
                "$tab: the header must be collapsed here",
                composeRule.onAllNodesWithText(AppStrings.get("context.place_info", lang))
                    .fetchSemanticsNodes().isEmpty()
            )
            assertEquals(
                "$tab: the collapsed summary must keep its location chip. $KEEP",
                1,
                composeRule.onAllNodes(summary).fetchSemanticsNodes().size
            )
        }
    }

    private fun selectTab(tab: String): SemanticsNode {
        val node = composeRule.onNode(hasText(tab) and isSelectable())
        node.performClick()
        composeRule.waitForIdle()
        node.assertIsSelected()
        return node.fetchSemanticsNode()
    }

    private fun render() {
        composeRule.setContent {
            var state by remember {
                mutableStateOf(
                    AnalysisScreenState(
                        data = AnalysisDataUiState(startDate = "2026-06-01", endDate = "2026-06-07"),
                        selectedContext = SelectedAppContext(station = station),
                        headerExpanded = headerExpanded
                    )
                )
            }
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    AnalysisScreen(state = state) { event ->
                        when (event) {
                            is AnalysisEvent.TabSelected -> state = state.copy(selectedTab = event.index)
                            is AnalysisEvent.HeaderExpanded -> state = state.copy(headerExpanded = event.expanded)
                            else -> Unit
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val KEEP = "The location buttons stay on Analüüs, " +
            "Kattuvused included: they still decide the pollen of days without records there. " +
            "Do not remove them."
    }
}

@Config(qualifiers = "w891dp-h411dp-land")
class KattuvusedLocationControlsLandscapeTest : KattuvusedLocationControlsTest()
