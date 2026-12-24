package ee.nano.ui.common

import android.app.Application
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.theme.DarkColors
import ee.nano.ui.theme.LightColors
import org.junit.Assert.assertFalse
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
class ChoiceMenuBorderTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun drawOpenMenu(scheme: ColorScheme): PixelMap {
        composeRule.setContent {
            MaterialTheme(colorScheme = scheme) {
                ChoiceMenuChip(
                    label = CHIP,
                    containerColor = scheme.secondaryContainer,
                    labelColor = scheme.onSecondaryContainer,
                    everythingShown = false,
                    onShowEverything = {}
                ) {
                    ChoiceMenuItem(checked = true, onToggle = {}) { Text("Desloratadiin") }
                }
            }
        }
        composeRule.onNodeWithText(CHIP).performClick()
        composeRule.waitForIdle()
        return composeRule.onNode(isPopup()).captureToImage().toPixelMap()
    }

    private fun PixelMap.sideEdgesHave(color: Color): Boolean {
        val row = height / 4
        val left = (0 until width / 2).any { this[it, row] == color }
        val right = (width / 2 until width).any { this[it, row] == color }
        return left && right
    }

    @Test
    fun `the open menu has a thin edge in dark`() {
        assertTrue(drawOpenMenu(DarkColors).sideEdgesHave(DarkColors.outlineVariant))
    }

    @Test
    fun `the open menu has no edge in light`() {
        assertFalse(drawOpenMenu(LightColors).sideEdgesHave(LightColors.outlineVariant))
    }

    private companion object {
        const val CHIP = "2 valitud"
    }
}
