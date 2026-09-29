package ee.nano.ui.analysis

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.UserProfile
import ee.nano.sync.SyncViewModel
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.compose.KoinContext
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w411dp-h891dp")
open class KattuvusedLocationControlsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.ET
    private val station = OieStation.TARTU
    private val headerExpanded = MutableStateFlow(false)
    private val tabs = listOf("analysis.overlaps_tab", "analysis.table_tab", "analysis.trends_tab")
        .map { AppStrings.get(it, lang) }

    private lateinit var koin: Koin

    @Before
    fun setUp() {
        stopKoin()
        koin = startKoin {
            modules(module { viewModel { mockk<EffectivenessTimelineViewModel>(relaxed = true) } })
        }.koin
    }

    @After
    fun tearDown() = stopKoin()

    @Test
    fun `the expanded control row shows every location button on every tab, above the tab row`() {
        headerExpanded.value = true
        render()

        val placeInfo = AppStrings.get("context.place_info", lang)
        tabs.forEach { tab ->
            val tabTop = selectTab(tab).boundsInRoot.top

            val rowNodes = OieStation.entries.map { s ->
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
        val sync = syncViewModel()
        composeRule.setContent {
            KoinContext(context = koin) {
                CompositionLocalProvider(LocalAppLanguage provides lang) {
                    MaterialTheme {
                        CorrelationSectionContent(
                            syncViewModel = sync,
                            onLanguageChanged = {},
                            onOpenDiary = {}
                        )
                    }
                }
            }
        }
    }

    private fun syncViewModel(): SyncViewModel = mockk<SyncViewModel>(relaxed = true).also { vm ->
        every { vm.selectedContext } returns MutableStateFlow(SelectedAppContext(station = station))
        every { vm.profile } returns MutableStateFlow(UserProfile())
        every { vm.linkedChildren } returns MutableStateFlow(emptyList())
        every { vm.dependents } returns MutableStateFlow(emptyList())
        every { vm.analysisHeaderExpanded } returns headerExpanded
        every { vm.setAnalysisHeaderExpanded(any()) } answers { headerExpanded.value = firstArg() }
        every { vm.selectedChildUids } returns MutableStateFlow(emptySet())
        every { vm.selectedDependentIds } returns MutableStateFlow(emptySet())
        every { vm.showOwnData } returns MutableStateFlow(true)
        every { vm.hasLinkedParents } returns MutableStateFlow(false)
        every { vm.childrenSymptomMarks } returns MutableStateFlow(emptyMap())
        every { vm.childrenDiaryEntries } returns MutableStateFlow(emptyMap())
        every { vm.childrenDiaryDetails } returns MutableStateFlow(emptyMap())
        every { vm.childrenMedicationEntries } returns MutableStateFlow(emptyMap())
        every { vm.childrenMedicationRecords } returns MutableStateFlow(emptyMap())
        every { vm.dependentSymptomMarks } returns MutableStateFlow(emptyMap())
        every { vm.dependentMedicationEntries } returns MutableStateFlow(emptyMap())
        every { vm.dependentMedicationRecords } returns MutableStateFlow(emptyMap())
        every { vm.remoteOwnSymptomMarks } returns MutableStateFlow(emptyList())
        every { vm.remoteOwnMedicationEntries } returns MutableStateFlow(emptyList())
        every { vm.remoteOwnMedicationRecords } returns MutableStateFlow(emptyList())
        every { vm.remoteOwnDiaryEntries } returns MutableStateFlow(emptyList())
        every { vm.remoteOwnDiaryDetails } returns MutableStateFlow(emptyList())
        every { vm.allSymptoms } returns MutableStateFlow(emptyList())
        every { vm.monitoredSymptomIds } returns MutableStateFlow(emptySet())
        every { vm.sharedStartDate } returns MutableStateFlow(null)
        every { vm.sharedEndDate } returns MutableStateFlow(null)
    }

    private companion object {
        const val KEEP = "The location buttons stay on Analüüs on purpose, " +
            "Kattuvused included: they still decide the pollen of days without records there. " +
            "Removing them would break the overview and the timeline."
    }
}

@Config(qualifiers = "w891dp-h411dp-land")
class KattuvusedLocationControlsLandscapeTest : KattuvusedLocationControlsTest()
