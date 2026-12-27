package ee.nano.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import ee.nano.domain.enum.NavSection
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun labelledBarShowsFiveEstonianItemsInOrderAndForwardsTaps() =
        assertLabelledBar(AppLanguage.ET)

    @Test
    fun labelledBarShowsFiveEnglishItemsInOrderAndForwardsTaps() =
        assertLabelledBar(AppLanguage.EN)

    @Test
    fun tappingPrognoosMovesTheSelection() {
        composeRule.setContent {
            var active by remember { mutableStateOf(NavSection.POLLEN) }
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    AppBottomBar(activeSection = active, iconOnly = false, onSelect = { active = it })
                }
            }
        }

        val pollen = composeRule.onNodeWithText(label(NavSection.POLLEN, AppLanguage.ET))
        val forecast = composeRule.onNodeWithText("Prognoos")
        pollen.assertIsSelected()
        forecast.assertIsNotSelected()

        forecast.performClick()

        forecast.assertIsSelected()
        pollen.assertIsNotSelected()
    }

    @Test
    fun iconOnlyBarIs48dpWithIconsThatKeepTheirDescriptions() {
        val selected = mutableListOf<NavSection>()
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    Box(Modifier.testTag(BAR).consumeWindowInsets(WindowInsets.systemBars)) {
                        AppBottomBar(activeSection = NavSection.POLLEN, iconOnly = true, onSelect = { selected += it })
                    }
                }
            }
        }

        composeRule.onNodeWithTag(BAR).assertHeightIsEqualTo(48.dp)
        val items = itemsLeftToRight()
        assertEquals(NavSection.values().size, items.size)
        items.forEach { assertEquals("an icon-only item has no label", null, it.config.getOrNull(SemanticsProperties.Text)) }
        assertEquals(
            NavSection.values().map { label(it, AppLanguage.ET) },
            items.map { it.config[SemanticsProperties.ContentDescription].joinToString() }
        )

        NavSection.values().forEach { section ->
            composeRule.onNodeWithText(label(section, AppLanguage.ET)).assertDoesNotExist()
            composeRule.onNodeWithContentDescription(label(section, AppLanguage.ET)).performClick()
        }
        composeRule.runOnIdle { assertEquals(NavSection.values().toList(), selected) }
    }

    @Test
    fun estonianLabelledRailShowsFiveLabelledItemsAndForwardsTaps() = assertRail(AppLanguage.ET)

    @Test
    fun englishLabelledRailShowsFiveLabelledItemsAndForwardsTaps() = assertRail(AppLanguage.EN)

    private fun assertLabelledBar(lang: AppLanguage) {
        val selected = mutableListOf<NavSection>()
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    Box(Modifier.testTag(BAR).consumeWindowInsets(WindowInsets.systemBars)) {
                        AppBottomBar(activeSection = NavSection.POLLEN, iconOnly = false, onSelect = { selected += it })
                    }
                }
            }
        }

        composeRule.onNodeWithTag(BAR).assertHeightIsEqualTo(80.dp)
        assertEquals(
            NavSection.values().map { label(it, lang) },
            itemsLeftToRight().map { it.config[SemanticsProperties.Text].joinToString() }
        )

        NavSection.values().forEach { section ->
            val item = composeRule.onNodeWithText(label(section, lang))
            item.assertIsDisplayed()
            if (section == NavSection.POLLEN) item.assertIsSelected() else item.assertIsNotSelected()
            item.performClick()
        }
        composeRule.onNodeWithText(label(NavSection.POLLEN, lang)).assertIsSelected()
        composeRule.runOnIdle { assertEquals(NavSection.values().toList(), selected) }
    }

    private fun assertRail(lang: AppLanguage) {
        val selected = mutableListOf<NavSection>()
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    Box(Modifier.testTag(RAIL)) {
                        AppNavigationRail(activeSection = NavSection.SETTINGS, iconOnly = false, onSelect = { selected += it })
                    }
                }
            }
        }

        composeRule.onNodeWithTag(RAIL).assertWidthIsEqualTo(104.dp)
        val items = composeRule.onAllNodesSorted { it.boundsInRoot.top }
        assertEquals(
            NavSection.values().map { label(it, lang) },
            items.map { it.config[SemanticsProperties.Text].joinToString() }
        )

        NavSection.values().forEach { section ->
            val item = composeRule.onNodeWithText(label(section, lang))
            item.assertIsDisplayed().assertHeightIsAtLeast(64.dp)
            if (section == NavSection.SETTINGS) item.assertIsSelected() else item.assertIsNotSelected()
            item.performClick()
        }
        composeRule.runOnIdle { assertEquals(NavSection.values().toList(), selected) }
    }

    private fun itemsLeftToRight() = composeRule.onAllNodesSorted { it.boundsInRoot.left }

    private fun ComposeContentTestRule.onAllNodesSorted(
        position: (SemanticsNode) -> Float
    ) = onAllNodes(isSelectable()).fetchSemanticsNodes().sortedBy(position)

    private fun label(section: NavSection, lang: AppLanguage) = AppStrings.get(section.labelKey, lang)

    private companion object {
        const val BAR = "bar"
        const val RAIL = "rail"
    }
}
