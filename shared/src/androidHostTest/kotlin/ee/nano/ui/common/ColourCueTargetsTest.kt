package ee.nano.ui.common

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.NavSection
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.PollenForecastDay
import ee.nano.domain.model.PollenForecastSpecies
import ee.nano.domain.model.PollenMeasurement
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.analysis.AnalysisDataTable
import ee.nano.ui.analysis.AnalysisDataUiState
import ee.nano.ui.analysis.INDICATOR_SELECTOR_TAG
import ee.nano.ui.analysis.IndicatorSelector
import ee.nano.ui.analysis.TABLE_FEELING_TAG
import ee.nano.ui.analysis.resetLoggedFeelingsForTests
import ee.nano.ui.diary.DiaryTabRow
import ee.nano.ui.forecast.ForecastDayValueCard
import ee.nano.ui.forecast.ForecastTabs
import ee.nano.ui.forecast.forecastChipValue
import ee.nano.ui.navigation.AppBottomBar
import ee.nano.ui.pollen.PollenHistoryView
import ee.nano.ui.pollen.PollenTabRow
import ee.nano.ui.pollen.SPECIES_CHIP_LEVEL_TAG
import ee.nano.ui.pollen.SPECIES_CHIP_NAME_TAG
import ee.nano.ui.pollen.SPECIES_CHIP_VALUE_TAG
import ee.nano.ui.pollen.SpeciesLevelChip
import ee.nano.ui.theme.PollenTheme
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
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w800dp-h400dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ColourCueTargetsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `a Tabel day with feeling 4 shows the digit and reads its date and feeling`() {
        show(AppLanguage.ET) { Table(tableState()) }

        composeRule.onNodeWithTag("$TABLE_FEELING_TAG-4", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(hasContentDescription("15. mai 2026, sümptomi tunne 4/5")).assertExists()
    }

    @Test
    fun `a Tabel day without a feeling shows no digit, and English reads the symptom feeling`() {
        show(AppLanguage.EN) { Table(tableState()) }

        (1..5).forEach { feeling ->
            composeRule.onAllNodesWithTag("$TABLE_FEELING_TAG-$feeling", useUnmergedTree = true)
                .assertCountEquals(if (feeling == 4) 1 else 0)
        }
        composeRule.onNode(hasContentDescription("15 May 2026, symptom feeling 4/5")).assertExists()
        composeRule.onNode(hasContentDescription("14 May 2026", substring = true)).assertDoesNotExist()
    }

    @Test
    fun `a forecast Tabel row reads prognoositud between the date and the feeling`() {
        val forecast = PollenMeasurement(measured = "2026-05-15 00:00:00", value = "12", station = 23, indicator = PollenIndicator.BIRCH.id, isForecast = true)
        show(AppLanguage.ET) { Table(tableState().copy(measurements = listOf(forecast))) }

        val forecasted = AppStrings.get("forecast.label.forecasted", AppLanguage.ET)
        composeRule.onNode(hasContentDescription("15. mai 2026, $forecasted, sümptomi tunne 4/5")).assertExists()
    }

    @Test
    fun `a feeling outside 1 to 5 gets no digit and no description`() {
        resetLoggedFeelingsForTests()
        show(AppLanguage.ET) { Table(tableState().copy(symptomSeverityByDate = mapOf("2026-05-15" to 7))) }

        (0..9).forEach { composeRule.onAllNodesWithTag("$TABLE_FEELING_TAG-$it", useUnmergedTree = true).assertCountEquals(0) }
        composeRule.onNode(hasContentDescription("sümptomi tunne", substring = true)).assertDoesNotExist()
    }

    @Test
    fun `an Oietolm species chip shows its level word and reads as one sentence`() {
        show(AppLanguage.ET) { PollenHistoryView(measurements = listOf(reading("120", PollenIndicator.BIRCH))) }

        composeRule.onNodeWithContentDescription("Kask 120, Kõrge").assertExists()
        composeRule.onNodeWithTag(SPECIES_CHIP_LEVEL_TAG, useUnmergedTree = true).assertTextEquals("Kõrge")
    }

    @Test
    fun `an Oietolm chip for an unknown species id is named in words, not by the number`() {
        show(
            AppLanguage.ET
        ) { PollenHistoryView(measurements = listOf(PollenMeasurement(measured = "2026-05-11 01:00:00", value = "50", station = 23, indicator = 999))) }

        composeRule.onNodeWithTag(SPECIES_CHIP_NAME_TAG, useUnmergedTree = true)
            .assertTextEquals(AppStrings.get("timeline.pollen.unknown", AppLanguage.ET))
        composeRule.onNodeWithText("999", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `a Prognoos species chip shows its level word, and Estonian speech reads a decimal comma`() {
        show(AppLanguage.ET) { ForecastDayValueCard(day = forecastDay(species("BIRCH", 120.0), species("ALDER", 0.0))) }

        composeRule.onNodeWithContentDescription("Kask 120,0, Kõrge").assertExists()
        composeRule.onAllNodesWithTag(SPECIES_CHIP_LEVEL_TAG, useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNodeWithTag(SPECIES_CHIP_VALUE_TAG, useUnmergedTree = true).assertTextEquals("120.0")
    }

    @Test
    fun `a Prognoos value that rounds to 0,0 shows below 0,1, and a missing one is no chip`() {
        show(AppLanguage.EN) { ForecastDayValueCard(day = forecastDay(species("GRASS", 0.04), species("BIRCH", null))) }

        composeRule.onNodeWithTag(SPECIES_CHIP_VALUE_TAG, useUnmergedTree = true).assertTextEquals("<0.1")
        composeRule.onNodeWithText("0.0", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNode(hasContentDescription(" under 0.1, ", substring = true)).assertExists()
        composeRule.onAllNodesWithTag(SPECIES_CHIP_NAME_TAG, useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNode(hasContentDescription("Birch", substring = true)).assertDoesNotExist()
        assertEquals("0.1", forecastChipValue(0.05))
        assertEquals("<0.1", forecastChipValue(0.049))
    }

    @Test
    fun `at font scale 2 the value and Moodukas stay whole in a 200 dp chip`() {
        show(AppLanguage.ET, fontScale = 2f) {
            Box(Modifier.width(200.dp)) {
                SpeciesLevelChip(icon = "🌳", name = "Kask", value = "245.3", severity = PollenSeverity.MODERATE)
            }
        }

        assertWhole(SPECIES_CHIP_VALUE_TAG, "245.3")
        assertWhole(SPECIES_CHIP_LEVEL_TAG, "Mõõdukas")
    }

    @Test
    fun `at font scale 2 the longest species name gives way to the value and Moderate`() {
        val longest = PollenIndicator.entries.flatMap { listOf(it.displayNameEt, it.displayNameEn) }.maxBy { it.length }
        show(AppLanguage.EN, fontScale = 2f) {
            Box(Modifier.width(200.dp)) {
                SpeciesLevelChip(icon = "🌿", name = longest, value = "245.3", severity = PollenSeverity.MODERATE)
            }
        }

        assertWhole(SPECIES_CHIP_VALUE_TAG, "245.3")
        assertWhole(SPECIES_CHIP_LEVEL_TAG, "Moderate")
        composeRule.onNodeWithTag(SPECIES_CHIP_NAME_TAG, useUnmergedTree = true).assertTextEquals(longest)
    }

    @Test
    fun `a window under 480 dp tall takes the compact path, and the tabs hold 48 dp there`() {
        var compact = false
        show(AppLanguage.ET) {
            compact = rememberIsCompactHeight()
            Column {
                PollenTabRow(ActiveTab.CURRENT, onEvent = {})
                ForecastTabs(ActiveTab.CURRENT, onEvent = {})
                DiaryTabRow(DiarySubTab.entries.first(), onSubTabChanged = {})
            }
        }

        assertTrue("an 800 × 400 dp window is compact height", compact)
        val tabs = composeRule.onAllNodes(hasRole(Role.Tab)).fetchSemanticsNodes()
        assertEquals(ActiveTab.entries.size * 2 + DiarySubTab.entries.size, tabs.size)
        tabs.forEach { assertAtLeastTarget(it.boundsInRoot.height, "tab height") }
    }

    @Test
    fun `at font scale 2 a half-width tab grows with its wrapped label instead of clipping it`() {
        val label = AppStrings.get("forecast.daily_forecast", AppLanguage.ET)
        show(AppLanguage.ET, fontScale = 2f) { Box(Modifier.width(240.dp)) { ForecastTabs(ActiveTab.CURRENT, onEvent = {}) } }

        val text = composeRule.onNodeWithText(label, useUnmergedTree = true)
        val layout = textLayout(text)
        assertTrue("the label wraps at font scale 2 in a 120 dp tab", layout.lineCount > 1)
        assertTrue("the wrapped label is clipped", !layout.didOverflowHeight)
        val tab = composeRule.onAllNodes(hasRole(Role.Tab)).fetchSemanticsNodes().maxBy { it.boundsInRoot.height }
        assertTrue("the tab is shorter than its label", tab.boundsInRoot.height >= layout.size.height)
        assertAtLeastTarget(tab.boundsInRoot.height, "tab height")
    }

    @Test
    fun `the icon-only bar keeps a 48 dp target for every item`() {
        show(AppLanguage.ET) { AppBottomBar(NavSection.POLLEN, iconOnly = true, onSelect = {}) }

        val items = composeRule.onAllNodes(isSelectable()).fetchSemanticsNodes()
        assertEquals(NavSection.entries.size, items.size)
        items.forEach {
            assertAtLeastTarget(it.boundsInRoot.height, "bar item height")
            assertAtLeastTarget(it.boundsInRoot.width, "bar item width")
        }
    }

    @Test
    fun `the Analuus species chip keeps a 48 dp target round its 40 dp chip`() {
        show(AppLanguage.ET) { IndicatorSelector(selectedIds = setOf(PollenIndicator.BIRCH.id), onToggle = {}) }

        val chip = composeRule.onNodeWithTag(INDICATOR_SELECTOR_TAG).fetchSemanticsNode()
        assertAtLeastTarget(chip.touchBoundsInRoot.height, "species chip touch height")
        assertAtLeastTarget(chip.touchBoundsInRoot.width, "species chip touch width")
    }

    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    private fun assertAtLeastTarget(px: Float, what: String) {
        val min = with(composeRule.density) { MIN_TOUCH_TARGET.toPx() }
        assertTrue("$what: $px px < $min px", px >= min - 0.5f)
    }

    private fun assertWhole(tag: String, text: String) {
        val node = composeRule.onNodeWithTag(tag, useUnmergedTree = true)
        node.assertIsDisplayed().assertTextEquals(text)
        val layout = textLayout(node)
        val needed = layout.multiParagraph.intrinsics.maxIntrinsicWidth
        assertEquals("$text wrapped", 1, layout.lineCount)
        assertTrue("$text is cut: ${layout.size.width} px < $needed px", layout.size.width >= needed - 0.5f)
    }

    private fun textLayout(node: SemanticsNodeInteraction): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        val _ = node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        return layouts.single()
    }

    @Composable
    private fun Table(state: AnalysisDataUiState) =
        AnalysisDataTable(state, monitoredSymptomIds = emptySet(), allSymptoms = emptyList())

    private fun show(lang: AppLanguage, fontScale: Float = 1f, content: @Composable () -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalAppLanguage provides lang,
                LocalDensity provides Density(density.density, fontScale)
            ) {
                PollenTheme { content() }
            }
        }
    }

    private fun tableState() = AnalysisDataUiState(
        startDate = "2026-05-14",
        endDate = "2026-05-15",
        symptomMarkedDates = setOf("2026-05-15"),
        symptomSeverityByDate = mapOf("2026-05-15" to 4),
        showMedications = false
    )

    private fun reading(value: String, indicator: PollenIndicator) =
        PollenMeasurement(measured = "2026-05-11 01:00:00", value = value, station = 23, indicator = indicator.id)

    private fun forecastDay(vararg species: PollenForecastSpecies) =
        PollenForecastDay(date = "2026-05-11", validFrom = null, validTo = null, species = species.toList())

    private fun species(key: String, value: Double?): PollenForecastSpecies {
        val indicator = requireNotNull(PollenIndicator.fromSpeciesKey(key))
        return PollenForecastSpecies(
            speciesKey = key,
            labelEt = indicator.displayNameEt,
            labelEn = indicator.displayNameEn,
            value = value,
            unit = "grains/m3",
            trend = null,
            quality = null,
            isAvailable = value != null,
            disposition = null,
            visibility = "visible",
            forecastLabel = null
        )
    }
}
