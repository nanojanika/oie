package ee.nano.ui.theme

import android.app.Application
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import ee.nano.app.isNightMode
import ee.nano.domain.enum.ThemeMode
import ee.nano.testsupport.RobolectricSdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ThemeModeResolutionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "night")
    fun `on a dark phone only light draws the light scheme`() {
        assertEquals(mapOf(ThemeMode.SYSTEM to true, ThemeMode.LIGHT to false, ThemeMode.DARK to true), resolved())
    }

    @Test
    @Config(qualifiers = "notnight")
    fun `on a light phone only dark draws the dark scheme`() {
        assertEquals(mapOf(ThemeMode.SYSTEM to false, ThemeMode.LIGHT to false, ThemeMode.DARK to true), resolved())
    }

    @Test
    @Config(qualifiers = "night")
    fun `on a dark phone the pre-compose read agrees and system draws the dark scheme`() {
        assertEquals(true, RuntimeEnvironment.getApplication().resources.configuration.isNightMode())
        assertSystemDraws(DarkColors, systemDark = true)
    }

    @Test
    @Config(qualifiers = "notnight")
    fun `on a light phone the pre-compose read agrees and system draws the light scheme`() {
        assertEquals(false, RuntimeEnvironment.getApplication().resources.configuration.isNightMode())
        assertSystemDraws(LightColors, systemDark = false)
    }

    private fun assertSystemDraws(expected: ColorScheme, systemDark: Boolean) {
        var composeDark: Boolean? = null
        var drawn: List<Any>? = null
        composeRule.setContent {
            composeDark = isSystemInDarkTheme()
            PollenTheme(darkTheme = ThemeMode.SYSTEM.isDarkTheme()) {
                drawn = MaterialTheme.colorScheme.roles()
            }
        }
        composeRule.runOnIdle {
            assertEquals(systemDark, composeDark)
            assertEquals(expected.roles(), drawn)
        }
    }

    private fun ColorScheme.roles(): List<Any> =
        listOf(primary, onPrimary, background, onBackground, surface, onSurface, surfaceVariant, outline, error)

    private fun resolved(): Map<ThemeMode, Boolean> {
        val result = mutableMapOf<ThemeMode, Boolean>()
        composeRule.setContent { ThemeMode.entries.forEach { result[it] = it.isDarkTheme() } }
        composeRule.waitForIdle()
        return result
    }
}
