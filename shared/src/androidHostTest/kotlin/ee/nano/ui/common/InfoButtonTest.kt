package ee.nano.ui.common

import android.app.Application
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.contrastRatio
import ee.nano.ui.theme.DarkColors
import ee.nano.ui.theme.LightColors
import ee.nano.ui.theme.SeverityTints
import ee.nano.ui.theme.cardContainer
import ee.nano.ui.theme.sheetContainer
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

internal fun SemanticsNodeInteraction.assertTouchTarget(): SemanticsNodeInteraction = apply {
    val node = fetchSemanticsNode()
    val minimum = with(node.layoutInfo.density) { 48.dp.toPx() } - 0.5f
    val touch = node.touchBoundsInRoot
    assertTrue("touch target $touch is smaller than 48 dp", touch.width >= minimum && touch.height >= minimum)
}

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class InfoButtonTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun show(content: @Composable () -> Unit) = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) { MaterialTheme { content() } }
    }

    private fun button() = composeRule.onNodeWithContentDescription(ABOUT)
        .assertHasClickAction()
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        .assertTouchTarget()

    @Test
    fun `a button that opens a dialog has its own label and no state`() {
        show { InfoButton(description = ABOUT, onClick = {}) }
        button().assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        composeRule.onNodeWithTag(INFO_ICON_TAG, useUnmergedTree = true).assertHeightIsEqualTo(20.dp)
    }

    @Test
    fun `an open button says expanded and is drawn filled`() {
        show {
            var open by remember { mutableStateOf(false) }
            InfoButton(description = ABOUT, onClick = { open = !open }, expanded = open)
        }
        button().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "collapsed"))
        composeRule.onNodeWithTag(INFO_ICON_TAG, useUnmergedTree = true).assertExists()
        button().performClick()
        button().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "expanded"))
        composeRule.onNodeWithTag(INFO_ICON_OPEN_TAG, useUnmergedTree = true).assertExists()
    }

    @Test
    fun `a label and its icon are one button`() {
        show { LabelledInfoButton(description = ABOUT, onClick = {}, expanded = true) { Text("Birch", modifier = it) } }
        button()
        composeRule.onAllNodes(hasClickAction()).assertCountEquals(1)
        composeRule.onNodeWithTag(INFO_ICON_OPEN_TAG, useUnmergedTree = true).assertHeightIsEqualTo(20.dp)
    }

    @Test
    fun `the icon reads at 3 to 1 on everything it lies on in both themes`() {
        mapOf("light" to LightColors, "dark" to DarkColors).forEach { (theme, scheme) ->
            backdrops(scheme).forEach { (name, backdrop) ->
                val ratio = contrastRatio(scheme.primary, backdrop)
                assertTrue("$theme $name: $ratio", ratio >= 3f)
            }
        }
    }

    private fun backdrops(scheme: ColorScheme) = mapOf(
        "page" to scheme.background,
        "card" to scheme.cardContainer,
        "sheet" to scheme.sheetContainer,
        "banner" to scheme.surfaceVariant.copy(alpha = SeverityTints.Banner).compositeOver(scheme.background),
        "chart legend" to scheme.surfaceVariant.copy(alpha = 0.50f).compositeOver(scheme.cardContainer),
    )

    private companion object {
        const val ABOUT = "About Birch"
    }
}
