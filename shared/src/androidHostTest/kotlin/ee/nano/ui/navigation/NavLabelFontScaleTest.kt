package ee.nano.ui.navigation

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemColors
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItemColors
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import ee.nano.domain.enum.NavSection
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavLabelFontScaleTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var measurer: TextMeasurer
    private lateinit var typography: Typography
    private lateinit var barColors: NavigationBarItemColors
    private lateinit var railColors: NavigationRailItemColors
    private var onSurface = Color.Unspecified
    private val language = mutableStateOf(AppLanguage.ET)
    private var shown = false

    @Test
    @Config(fontScale = 2f)
    fun `at font scale 2 on a 411 dp phone every Estonian label shows in full`() = assertBarAt411(AppLanguage.ET)

    @Test
    @Config(fontScale = 2f)
    fun `at font scale 2 on a 411 dp phone every English label shows in full`() = assertBarAt411(AppLanguage.EN)

    @Test
    @Config(qualifiers = "w360dp-h800dp", fontScale = 2f)
    fun `at font scale 2 on a 360 dp phone a label fits or ends in an ellipsis only at 8 sp`() {
        AppLanguage.entries.forEach { lang ->
            show(lang) { AppBottomBar(NavSection.POLLEN, iconOnly = false, onSelect = {}) }
            labels(lang).forEach(::assertFitsOrEllipsizedAtFloor)
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp", fontScale = 2f)
    fun `at font scale 2 on a 320 dp phone a word too wide at 8 sp ends in an ellipsis`() {
        show(AppLanguage.ET) { AppBottomBar(NavSection.POLLEN, iconOnly = false, onSelect = {}) }

        labels(AppLanguage.ET).forEach(::assertFitsOrEllipsizedAtFloor)
        assertTrue("no label reached the ellipsis fallback", labels(AppLanguage.ET).any { layoutOf(it).isLineEllipsized(0) })
    }

    @Test
    fun `at font scale 1 the labels keep their 10 sp tracked look`() {
        show(AppLanguage.ET) { AppBottomBar(NavSection.POLLEN, iconOnly = false, onSelect = {}) }

        labels(AppLanguage.ET).forEach { label ->
            assertEquals(label, natural(label, MAX, tracked = true), layoutOf(label).size.width.toFloat(), 1f)
        }
    }

    @Test
    @Config(fontScale = 2f)
    fun `the label colour follows the selection`() {
        show(AppLanguage.ET) { AppBottomBar(NavSection.DIARY, iconOnly = false, onSelect = {}) }

        NavSection.entries.forEach { section ->
            val expected = if (section == NavSection.DIARY) onSurface else barColors.unselectedTextColor
            assertEquals(section.name, expected, layoutOf(section.label(AppLanguage.ET)).layoutInput.style.color)
        }
    }

    @Test
    fun `the rail's selected label is onSurface too`() {
        show(AppLanguage.ET) { AppNavigationRail(NavSection.DIARY, iconOnly = false, onSelect = {}) }

        assertEquals(onSurface, layoutOf(NavSection.DIARY.label(AppLanguage.ET)).layoutInput.style.color)
        assertEquals(railColors.unselectedTextColor, layoutOf(NavSection.POLLEN.label(AppLanguage.ET)).layoutInput.style.color)
    }

    @Test
    @Config(fontScale = 2f)
    fun `a labelled item names itself once, by its label`() {
        show(AppLanguage.ET) { AppBottomBar(NavSection.POLLEN, iconOnly = false, onSelect = {}) }

        labels(AppLanguage.ET).forEach { label ->
            val icon = composeRule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().parent!!.children
                .firstOrNull { SemanticsProperties.ContentDescription in it.config }
            assertNull("$label is also an icon description", icon)
        }
    }

    @Test
    @Config(fontScale = 2f)
    fun `the icon-only bar shows no labels`() {
        show(AppLanguage.ET) { AppBottomBar(NavSection.POLLEN, iconOnly = true, onSelect = {}) }

        labels(AppLanguage.ET).forEach {
            assertEquals(0, composeRule.onAllNodesWithText(it, useUnmergedTree = true).fetchSemanticsNodes().size)
        }
    }

    @Test
    @Config(fontScale = 2f)
    fun `at font scale 2 every rail label fits or ends in an ellipsis only at 8 sp`() {
        AppLanguage.entries.forEach { lang ->
            show(lang) { AppNavigationRail(NavSection.POLLEN, iconOnly = false, onSelect = {}) }
            labels(lang).forEach(::assertFitsOrEllipsizedAtFloor)
        }
    }

    private fun assertBarAt411(lang: AppLanguage) {
        show(lang) { AppBottomBar(NavSection.POLLEN, iconOnly = false, onSelect = {}) }

        labels(lang).forEach { label ->
            val layout = layoutOf(label)
            assertFalse("$label must not be ellipsized", layout.isLineEllipsized(0))
            assertFitsOrEllipsizedAtFloor(label)
        }
        val shrunk = labels(lang).filter { natural(it, MAX, tracked = false) > itemWidth(it) }
        assertTrue("no ${lang.name} label needed the shrink", shrunk.isNotEmpty())
        shrunk.forEach { assertTrue("$it was not drawn smaller", layoutOf(it).size.width < natural(it, MAX, tracked = false)) }
    }

    private fun assertFitsOrEllipsizedAtFloor(label: String) {
        val layout = layoutOf(label)
        val itemWidth = itemWidth(label)
        val atFloor = natural(label, MIN, tracked = false)
        assertEquals("$label must be one line", 1, layout.lineCount)
        if (layout.isLineEllipsized(0)) {
            assertTrue("$label ellipsized although it fits at 8 sp ($atFloor px)", atFloor > itemWidth)
        } else {
            assertFalse("$label must not overflow its $itemWidth px item", layout.hasVisualOverflow)
            assertTrue("$label is smaller than 8 sp", layout.size.width >= atFloor - 1f)
        }
    }

    private fun itemWidth(label: String): Int = layoutOf(label).layoutInput.constraints.maxWidth

    private fun labels(lang: AppLanguage): List<String> = NavSection.entries.map { it.label(lang) }

    private fun natural(label: String, size: TextUnit, tracked: Boolean): Float {
        val style = typography.labelSmall.copy(fontSize = size, lineHeight = 13.sp)
        return measurer.measure(label, if (tracked) style else style.copy(letterSpacing = 0.sp), softWrap = false, maxLines = 1)
            .size.width.toFloat()
    }

    private fun show(lang: AppLanguage, content: @Composable () -> Unit) {
        if (shown) {
            composeRule.runOnIdle { language.value = lang }
        } else {
            language.value = lang
            shown = true
            composeRule.setContent {
                CompositionLocalProvider(LocalAppLanguage provides language.value) {
                    MaterialTheme {
                        measurer = rememberTextMeasurer()
                        typography = MaterialTheme.typography
                        barColors = NavigationBarItemDefaults.colors()
                        railColors = NavigationRailItemDefaults.colors()
                        onSurface = MaterialTheme.colorScheme.onSurface
                        Box(Modifier.fillMaxWidth()) { content() }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun layoutOf(label: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        val _ = composeRule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        return layouts.single()
    }

    private companion object {
        val MAX = 10.sp
        val MIN = 8.sp
    }
}
