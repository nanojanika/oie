package ee.nano.ui.settings

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.TestClock
import ee.nano.ui.common.LocalAppClock
import ee.nano.util.AppLanguage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SourceCreditsClockTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `the attribution year comes from the app clock in Tallinn`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppClock provides TestClock("2030-12-31T22:30:00Z")) {
                MaterialTheme { SourceCredits(lang = AppLanguage.EN, onOpen = {}) }
            }
        }

        composeRule.onNodeWithText(camsAttribution(AppLanguage.EN, "2031")).assertIsDisplayed()
    }
}
