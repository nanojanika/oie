package ee.nano.ui.settings

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SetupScreenRestorationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.EN

    @Test
    fun `a new user's typed name, avatar and role survive and are what Start saves`() {
        val completed = mutableListOf<UserProfile>()
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme { SetupScreen(existingProfile = null) { completed += it } }
            }
        }

        composeRule.onNode(hasSetTextAction()).performTextInput("Mari")
        composeRule.onNodeWithText("🐱").performScrollTo().performClick()
        composeRule.onNodeWithText(s("setup.role.parent")).performScrollTo().performClick()

        tester.emulateSavedInstanceStateRestore()

        composeRule.onNode(hasSetTextAction()).assertTextContains("Mari")
        composeRule.onNodeWithText("🐱").performScrollTo().assertIsSelected()
        composeRule.onNodeWithText(s("setup.role.parent")).performScrollTo().assertIsSelected()
        composeRule.onNodeWithText(s("setup.start_btn")).performScrollTo().performClick()

        composeRule.runOnIdle {
            val profile = completed.single()
            assertEquals("Mari", profile.nickname)
            assertEquals("🐱", profile.avatar)
            assertEquals(UserRole.PARENT, profile.role)
        }
    }

    @Test
    fun `an edited name and the open delete confirmation survive`() {
        var deletes = 0
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    SetupScreen(
                        existingProfile = UserProfile(nickname = "Mari", role = UserRole.PARENT),
                        onCancel = {},
                        onDeleteAccount = { deletes++ }
                    ) {}
                }
            }
        }

        composeRule.onNode(hasSetTextAction()).performTextClearance()
        composeRule.onNode(hasSetTextAction()).performTextInput("Kati")
        composeRule.onNodeWithText(s("settings.account.delete_btn")).performScrollTo().performClick()

        tester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText(s("settings.account.delete_title")).assertIsDisplayed()
        composeRule.onNodeWithText(s("settings.account.delete_confirm")).performClick()
        composeRule.onNode(hasSetTextAction()).assertTextContains("Kati")
        composeRule.runOnIdle { assertEquals(1, deletes) }
    }

    private fun s(key: String) = AppStrings.get(key, lang)
}
