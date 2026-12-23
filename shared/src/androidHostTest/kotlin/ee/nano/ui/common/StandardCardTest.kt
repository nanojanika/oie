package ee.nano.ui.common

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.theme.DarkColors
import ee.nano.ui.theme.LightColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class StandardCardTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun draw(scheme: ColorScheme): PixelMap {
        composeRule.setContent {
            MaterialTheme(colorScheme = scheme) {
                Surface(modifier = Modifier.testTag(PAGE), color = scheme.background) {
                    Box(Modifier.padding(20.dp)) { StandardCard { Box(Modifier.size(60.dp)) } }
                }
            }
        }
        return composeRule.onNodeWithTag(PAGE).captureToImage().toPixelMap()
    }

    @Test
    fun `the dark card is drawn lighter than the page with an outline at its edge`() {
        val pixels = draw(DarkColors)
        assertEquals(DarkColors.background, pixels[2, pixels.height / 2])
        assertEquals(DarkColors.surfaceContainer, pixels[pixels.width / 2, pixels.height / 2])
        assertNotEquals(DarkColors.background, DarkColors.surfaceContainer)
        assertEquals(DarkColors.outlineVariant, pixels[20, pixels.height / 2])
    }

    @Test
    fun `the light card is drawn white without an outline`() {
        val pixels = draw(LightColors)
        assertEquals(LightColors.surface, pixels[pixels.width / 2, pixels.height / 2])
        assertEquals(LightColors.surface, pixels[20, pixels.height / 2])
    }

    private companion object {
        const val PAGE = "page"
    }
}
