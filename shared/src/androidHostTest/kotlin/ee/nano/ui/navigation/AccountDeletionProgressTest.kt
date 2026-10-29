package ee.nano.ui.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import ee.nano.ui.common.PlatformBackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class AccountDeletionProgressTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var deleting by mutableStateOf(true)
    private var sectionBacks = 0

    @Test
    fun `the progress screen stands in for the sections until the deletion ends, in Estonian`() =
        assertProgressScreenFollowsTheFlag(AppLanguage.ET, "Kontot kustutatakse…")

    @Test
    fun `the progress screen stands in for the sections until the deletion ends, in English`() =
        assertProgressScreenFollowsTheFlag(AppLanguage.EN, "Deleting the account…")

    private fun assertProgressScreenFollowsTheFlag(lang: AppLanguage, text: String) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    AccountDeletionGate(running = deleting) {
                        PlatformBackHandler { sectionBacks++ }
                        Text("Päevik")
                    }
                }
            }
        }

        composeRule.onNodeWithText(text).assertIsDisplayed()
        composeRule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, text), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Päevik").assertDoesNotExist()
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.runOnIdle {
            assertFalse("Back is swallowed, the app stays", composeRule.activity.isFinishing)
            assertEquals(0, sectionBacks)
        }

        deleting = false

        composeRule.onNodeWithText("Päevik").assertIsDisplayed()
        composeRule.onNodeWithText(text).assertDoesNotExist()
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.runOnIdle { assertEquals("the section's Back works again", 1, sectionBacks) }
    }
}
