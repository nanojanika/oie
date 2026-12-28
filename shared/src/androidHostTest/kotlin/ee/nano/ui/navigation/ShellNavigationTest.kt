package ee.nano.ui.navigation

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.computeWindowSizeClass
import ee.nano.domain.enum.NavSection
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.common.isCompactHeight
import ee.nano.ui.common.isLargeWindow
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.ui.common.rememberIsLargeWindow
import ee.nano.ui.common.rememberIsWiderThanTall
import ee.nano.ui.common.rememberWindowSizeClass
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ShellNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sizeClass(widthDp: Int, heightDp: Int): WindowSizeClass =
        WindowSizeClass.BREAKPOINTS_V2.computeWindowSizeClass(widthDp.toFloat(), heightDp.toFloat())

    @Test
    fun `each window gets its navigation by width and height class`() {
        val expected = mapOf(
            (411 to 891) to ShellNavigation.BAR,
            (891 to 411) to ShellNavigation.ICON_RAIL,
            (800 to 1280) to ShellNavigation.RAIL,
            (1280 to 800) to ShellNavigation.RAIL,
            (411 to 430) to ShellNavigation.ICON_BAR,
            (640 to 800) to ShellNavigation.RAIL,
            (599 to 480) to ShellNavigation.BAR,
            (600 to 479) to ShellNavigation.ICON_RAIL,
            (1200 to 800) to ShellNavigation.RAIL,
            (1600 to 1000) to ShellNavigation.RAIL,
            (1600 to 479) to ShellNavigation.ICON_RAIL
        )
        expected.forEach { (window, navigation) ->
            assertEquals("${window.first} × ${window.second} dp", navigation, shellNavigation(sizeClass(window.first, window.second)))
        }
    }

    @Test
    fun `compact height starts below 480 dp and a large window needs 600 by 480 dp`() {
        assertTrue(sizeClass(891, 479).isCompactHeight)
        assertFalse(sizeClass(891, 480).isCompactHeight)
        assertTrue(sizeClass(600, 480).isLargeWindow)
        assertFalse(sizeClass(599, 1280).isLargeWindow)
        assertFalse(sizeClass(891, 411).isLargeWindow)
        assertTrue(sizeClass(1200, 800).isLargeWindow)
        assertTrue(sizeClass(1600, 1000).isLargeWindow)
        assertFalse(sizeClass(1600, 479).isLargeWindow)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port")
    fun `a portrait phone window gets the labelled bar`() =
        assertWindow(ShellNavigation.BAR, compactHeight = false, largeWindow = false, widerThanTall = false)

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun `a landscape phone window gets the icon-only rail and the compact density`() =
        assertWindow(ShellNavigation.ICON_RAIL, compactHeight = true, largeWindow = false, widerThanTall = true)

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port")
    fun `a portrait tablet window gets the labelled rail`() =
        assertWindow(ShellNavigation.RAIL, compactHeight = false, largeWindow = true, widerThanTall = false)

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun `a landscape tablet window gets the labelled rail at the regular density`() =
        assertWindow(ShellNavigation.RAIL, compactHeight = false, largeWindow = true, widerThanTall = true)

    @Test
    @Config(qualifiers = "w411dp-h430dp")
    fun `half a phone split screen gets the icon-only bar`() =
        assertWindow(ShellNavigation.ICON_BAR, compactHeight = true, largeWindow = false, widerThanTall = false)

    @Test
    @Config(qualifiers = "w640dp-h800dp")
    fun `half a tablet split screen gets the labelled rail`() =
        assertWindow(ShellNavigation.RAIL, compactHeight = false, largeWindow = true, widerThanTall = false)

    @Test
    @Config(qualifiers = "w900dp-h240dp-land")
    fun `in a window too short for five items the rail scrolls to the last one`() {
        val selected = mutableListOf<NavSection>()
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme { AppNavigationRail(NavSection.POLLEN, iconOnly = true, onSelect = { selected += it }) }
            }
        }

        val last = NavSection.entries.last()
        composeRule.onNodeWithContentDescription(last.label(AppLanguage.ET)).performScrollTo().assertIsDisplayed().performClick()
        assertEquals(listOf(last), selected)
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun `the icon-only rail is 80 dp and names each item by its description`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    Box(Modifier.testTag(RAIL)) { AppNavigationRail(NavSection.POLLEN, iconOnly = true, onSelect = {}) }
                }
            }
        }

        val density = composeRule.density.density
        assertEquals(80.dp.value * density, composeRule.onNodeWithTag(RAIL).fetchSemanticsNode().boundsInRoot.width, 1f)
        val items = composeRule.onAllNodes(isSelectable()).fetchSemanticsNodes().sortedBy { it.boundsInRoot.top }
        assertEquals(NavSection.entries.map { it.label(AppLanguage.ET) }, items.map { it.config[SemanticsProperties.ContentDescription].joinToString() })
        items.forEach { assertEquals("an icon-only item has no label", null, it.config.getOrNull(SemanticsProperties.Text)) }
    }

    private fun assertWindow(navigation: ShellNavigation, compactHeight: Boolean, largeWindow: Boolean, widerThanTall: Boolean) {
        lateinit var direct: List<Any>
        lateinit var provided: List<Any>

        @Composable
        fun read() = listOf(
            shellNavigation(rememberWindowSizeClass()),
            rememberIsCompactHeight(),
            rememberIsLargeWindow(),
            rememberIsWiderThanTall()
        )
        composeRule.setContent {
            direct = read()
            ProvideAppWindow { provided = read() }
        }
        composeRule.waitForIdle()
        assertEquals("read directly", listOf(navigation, compactHeight, largeWindow, widerThanTall), direct)
        assertEquals("read through the shell's ProvideAppWindow", direct, provided)
    }

    private companion object {
        const val RAIL = "rail"
    }
}
