package ee.nano.ui.navigation

import android.app.Application
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import ee.nano.domain.enum.NavSection
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.MIN_TOUCH_TARGET
import ee.nano.ui.settings.SetupScreen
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

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp")
class WindowInsetsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val lang = AppLanguage.ET

    @Test
    fun `the edit-profile back button lies below the status bar, inset once`() {
        show {
            SetupScreen(existingProfile = UserProfile(nickname = "Mari"), onCancel = {}) {}
        }

        val back = composeRule.onNodeWithContentDescription(AppStrings.get("setup.back", lang))
            .fetchSemanticsNode().boundsInRoot
        assertTrue("back button top ${back.top} px must be below the $STATUS_PX px status bar", back.top >= STATUS_PX)
        assertTrue("back button top ${back.top} px must not carry the status bar twice", back.top < 2 * STATUS_PX)
    }

    @Test
    fun `the first-setup back button lies below the status bar, inset once`() {
        show {
            SetupScreen(existingProfile = null, onCancel = {}) {}
        }

        val back = composeRule.onNodeWithContentDescription(AppStrings.get("setup.back", lang))
            .fetchSemanticsNode().boundsInRoot
        assertTrue("back button top ${back.top} px must be below the $STATUS_PX px status bar", back.top >= STATUS_PX)
        assertTrue("back button top ${back.top} px must not carry the status bar twice", back.top < 2 * STATUS_PX)
    }

    @Test
    fun `the first-setup form with a cancel ends above the keyboard`() {
        show(imePx = IME_PX) {
            SetupScreen(existingProfile = null, onCancel = {}) {}
        }

        val form = composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .fetchSemanticsNode().boundsInRoot
        assertTrue("form bottom ${form.bottom} px must end above the keyboard at ${rootHeight() - IME_PX} px", form.bottom <= rootHeight() - IME_PX + 1f)
    }

    @Test
    fun `the setup form ends above the keyboard`() {
        show(imePx = IME_PX) {
            SetupScreen(existingProfile = null) {}
        }

        val form = composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .fetchSemanticsNode().boundsInRoot
        assertTrue("form bottom ${form.bottom} px must end above the keyboard at ${rootHeight() - IME_PX} px", form.bottom <= rootHeight() - IME_PX + 1f)
    }

    @Test
    fun `a regular section top bar applies the status bar once`() {
        show { Shell { AdaptiveTopBar(title = TITLE, compactHeight = false) } }

        assertEquals(STATUS_PX + px(TOP_BAR_HEIGHT / 2), titleCentre(), 2f)
    }

    @Test
    fun `a compact-height top bar applies the status bar once`() {
        show { Shell { AdaptiveTopBar(title = TITLE, compactHeight = true) } }

        assertEquals(STATUS_PX + px(2.dp), composeRule.onNodeWithText(TITLE).fetchSemanticsNode().boundsInRoot.top, 2f)
    }

    @Test
    fun `without consuming the padding the top bar would apply the status bar twice`() {
        show {
            Scaffold { innerPadding ->
                Box(Modifier.fillMaxSize().padding(innerPadding)) {
                    AdaptiveTopBar(title = TITLE, compactHeight = false)
                }
            }
        }

        assertEquals(2 * STATUS_PX + px(TOP_BAR_HEIGHT / 2), titleCentre(), 2f)
    }

    @Test
    fun `the labelled rail centres its items between the status bar and the navigation bar`() {
        show { Shell { AppNavigationRail(activeSection = NavSection.POLLEN, iconOnly = false, onSelect = {}) } }

        val middle = composeRule.onAllNodes(isSelectable()).fetchSemanticsNodes()
            .sortedBy { it.boundsInRoot.top }[NavSection.values().size / 2].boundsInRoot
        assertEquals((STATUS_PX + rootHeight() - NAV_PX) / 2, middle.center.y, 2f)
    }

    @Test
    fun `the icon-only rail also centres its items between the status bar and the navigation bar`() {
        show { Shell { AppNavigationRail(activeSection = NavSection.POLLEN, iconOnly = true, onSelect = {}) } }

        val items = composeRule.onAllNodes(isSelectable()).fetchSemanticsNodes().sortedBy { it.boundsInRoot.top }
        assertEquals((STATUS_PX + rootHeight() - NAV_PX) / 2, items[NavSection.values().size / 2].boundsInRoot.center.y, 2f)
        assertTrue("the first item must sit below the status bar", items.first().boundsInRoot.top >= STATUS_PX)
    }

    @Test
    fun `the labelled bar is the M3 height plus the navigation bar inset`() {
        show { Box(Modifier.testTag(BAR)) { AppBottomBar(NavSection.POLLEN, iconOnly = false, onSelect = {}) } }

        assertEquals(px(80.dp) + NAV_PX, barHeight(), 2f)
    }

    @Test
    fun `the icon-only bar is 48 dp plus the navigation bar inset`() {
        show { Box(Modifier.testTag(BAR)) { AppBottomBar(NavSection.POLLEN, iconOnly = true, onSelect = {}) } }

        assertEquals(px(MIN_TOUCH_TARGET) + NAV_PX, barHeight(), 2f)
    }

    @Test
    fun `the icon-only bar adds no inset an ancestor already consumed`() {
        show {
            Box(Modifier.testTag(BAR).consumeWindowInsets(WindowInsets.navigationBars)) {
                AppBottomBar(NavSection.POLLEN, iconOnly = true, onSelect = {})
            }
        }

        assertEquals(px(MIN_TOUCH_TARGET), barHeight(), 2f)
    }

    @Composable
    private fun Shell(content: @Composable () -> Unit) {
        Scaffold(contentWindowInsets = shellContentInsets()) { innerPadding ->
            Box(Modifier.fillMaxSize().shellContentPadding(innerPadding)) { content() }
        }
    }

    private fun show(imePx: Float = 0f, content: @Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme { content() }
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            val composeView = composeRule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, STATUS_PX.toInt(), 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, NAV_PX.toInt()))
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, imePx.toInt()))
                .setVisible(WindowInsetsCompat.Type.ime(), imePx > 0f)
                .build()
            ViewCompat.dispatchApplyWindowInsets(composeView, insets)
        }
        composeRule.waitForIdle()
    }

    private fun titleCentre(): Float =
        composeRule.onNodeWithText(TITLE).fetchSemanticsNode().boundsInRoot.center.y

    private fun rootHeight(): Float = composeRule.onRoot().fetchSemanticsNode().boundsInRoot.height

    private fun barHeight(): Float = composeRule.onNodeWithTag(BAR).fetchSemanticsNode().boundsInRoot.height

    private fun px(dp: Dp): Float = dp.value * composeRule.activity.resources.displayMetrics.density

    private companion object {
        const val STATUS_PX = 100f
        const val NAV_PX = 150f
        const val IME_PX = 700f
        const val TITLE = "Pealkiri"
        const val BAR = "bar"
        val TOP_BAR_HEIGHT = 64.dp
    }
}
