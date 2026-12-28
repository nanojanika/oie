package ee.nano.ui.common

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.diary.SymptomCalendarLegend
import ee.nano.ui.diary.SymptomPicker
import ee.nano.ui.pollen.PollenCard
import ee.nano.ui.pollen.PollenLevelLegendRow
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class InfoPlacesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.ET

    private fun show(width: Int = 380, fontScale: Float = 1f, content: @Composable () -> Unit) = composeRule.setContent {
        CompositionLocalProvider(
            LocalAppLanguage provides lang,
            LocalDensity provides Density(LocalDensity.current.density, fontScale)
        ) {
            MaterialTheme { Box(Modifier.width(width.dp).verticalScroll(rememberScrollState()).testTag(ROOT)) { content() } }
        }
    }

    @Composable
    private fun Card(indicator: PollenIndicator = PollenIndicator.BIRCH) = PollenCard(
        PollenMeasurement(measured = "2026-05-04 00:00:00", value = "420", station = 23, indicator = indicator.id)
    )

    @Composable
    private fun Strength() = SymptomPicker(
        allSymptoms = listOf(SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧")),
        selectedSymptoms = mapOf(1L to 3),
        onToggle = { _, _ -> },
        onAddCustom = { _, _ -> },
        onEditCustom = {},
        onDeleteCustom = {}
    )

    private fun aboutBirch(indicator: PollenIndicator = PollenIndicator.BIRCH) =
        AppStrings.get("pollen.info_about", lang).replace("{name}", indicator.displayName(lang))

    private fun assertInfoButton(description: String) = composeRule.onNodeWithContentDescription(description)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        .assertTouchTarget()

    private fun assertState(description: String, key: String) = composeRule.onNodeWithContentDescription(description)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, AppStrings.get(key, lang)))

    @Test
    fun `a tap on the species name opens and closes its description`() {
        show { Card() }
        val text = PollenIndicator.BIRCH.description(lang)
        assertInfoButton(aboutBirch())
        assertState(aboutBirch(), "a11y.collapsed")
        composeRule.onNodeWithText(PollenIndicator.BIRCH.displayName(lang)).performClick()
        composeRule.onNodeWithText(text).assertIsDisplayed()
        assertState(aboutBirch(), "a11y.expanded")
        composeRule.onNodeWithContentDescription(aboutBirch()).performClick()
        composeRule.onAllNodesWithText(text).assertCountEquals(0)
    }

    @Test
    fun `a tap on the strength heading opens and closes the scale's explanation`() {
        show { Strength() }
        val description = AppStrings.get("allergen.level_info_button", lang)
        val text = AppStrings.get("allergen.level_info", lang)
        assertInfoButton(description)
        assertState(description, "a11y.collapsed")
        composeRule.onNodeWithText(AppStrings.get("symptom.strength_heading", lang)).performClick()
        composeRule.onNodeWithText(text).assertIsDisplayed()
        assertState(description, "a11y.expanded")
        composeRule.onNodeWithContentDescription(description).performClick()
        composeRule.onAllNodesWithText(text).assertCountEquals(0)
    }

    @Test
    fun `a tap on the day mark legend item opens and closes its explanation under the legend`() {
        show { SymptomCalendarLegend() }
        val description = AppStrings.get("symmark.info_button", lang)
        val text = AppStrings.get("symmark.info_body", lang)
        assertInfoButton(description)
        assertState(description, "a11y.collapsed")
        composeRule.onNodeWithText(AppStrings.get("calendar.legend.symptom", lang)).performClick()
        composeRule.onNodeWithText(text).assertIsDisplayed()
        composeRule.onAllNodes(isDialog()).assertCountEquals(0)
        assertState(description, "a11y.expanded")
        composeRule.onNodeWithContentDescription(description).performClick()
        composeRule.onAllNodesWithText(text).assertCountEquals(0)
    }

    @Test
    fun `the level legend's button sits right after the last level and opens the thresholds`() {
        show { PollenLevelLegendRow(indicator = null, spacing = 12.dp) }
        val description = AppStrings.get("severity.thresholds.info_cd", lang)
        assertInfoButton(description)
        val high = composeRule.onNodeWithText(PollenSeverity.HIGH.label(lang)).getBoundsInRoot()
        val button = composeRule.onNodeWithContentDescription(description).getBoundsInRoot()
        assertTrue("the button at ${button.left} is away from the text ending at ${high.right}", button.left - high.right <= 8.dp)
        composeRule.onNodeWithContentDescription(description).performClick()
        composeRule.onNodeWithText(AppStrings.get("severity.thresholds.title", lang)).assertExists()
    }

    @Test
    fun `the button stays on the last level's line when the legend wraps`() {
        show(width = 288, fontScale = 2f) { PollenLevelLegendRow(indicator = null, spacing = 12.dp) }
        val moderate = composeRule.onNodeWithText(PollenSeverity.MODERATE.label(lang)).getBoundsInRoot()
        val high = composeRule.onNodeWithText(PollenSeverity.HIGH.label(lang)).getBoundsInRoot()
        val button = composeRule.onNodeWithContentDescription(AppStrings.get("severity.thresholds.info_cd", lang)).getBoundsInRoot()
        assertTrue("the legend must wrap", high.top >= moderate.bottom)
        val offset = (button.top + button.bottom) / 2 - (high.top + high.bottom) / 2
        assertTrue("the button is $offset off the last level's line", offset in (-1).dp..1.dp)
        assertTrue(button.left - high.right in 0.dp..8.dp)
    }

    @Test
    fun `the button says the words that are shown beside it`() {
        AppLanguage.entries.forEach { language ->
            listOf("symmark.info_button" to "calendar.legend.symptom", "allergen.level_info_button" to "symptom.strength_heading").forEach { (button, label) ->
                assertTrue("$button/$language", AppStrings.get(button, language).contains(AppStrings.get(label, language), ignoreCase = true))
            }
        }
    }

    @Test
    fun `the buttons stay inside a narrow screen at font scale 2`() {
        show(width = 288, fontScale = 2f) { Card(PollenIndicator.MUGWORT) }
        val root = composeRule.onNodeWithTag(ROOT).getBoundsInRoot()
        val button = composeRule.onNodeWithContentDescription(aboutBirch(PollenIndicator.MUGWORT)).getBoundsInRoot()
        assertTrue("$button leaves $root", button.left >= root.left && button.right <= root.right)
    }

    private companion object {
        const val ROOT = "root"
    }
}
