package ee.nano.ui.theme

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoundEffect
import androidx.compose.ui.platform.SoundEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import ee.nano.testsupport.RobolectricSdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class PollenThemeClickSoundTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class CountingSoundEffect : SoundEffect {
        var clicks = 0
        override fun playClickSound() {
            clicks++
        }
    }

    @Test
    fun `a click under PollenTheme plays no sound, while the same click outside it does`() {
        val sound = CountingSoundEffect()
        composeRule.setContent {
            CompositionLocalProvider(LocalSoundEffect provides sound) {
                Column {
                    Box(Modifier.size(48.dp).testTag("plain").clickable {})
                    PollenTheme {
                        Box(Modifier.size(48.dp).testTag("themed").clickable {})
                    }
                }
            }
        }

        composeRule.onNodeWithTag("themed").performClick()
        composeRule.waitForIdle()
        assertEquals("under PollenTheme", 0, sound.clicks)

        composeRule.onNodeWithTag("plain").performClick()
        composeRule.waitForIdle()
        assertEquals("outside PollenTheme", 1, sound.clicks)
    }
}
