package ee.nano.ui.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.RobolectricSdk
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

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SetupScreenCancelTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var cancelled = 0
    private val completed = mutableListOf<UserProfile>()

    @Test
    fun `in the first setup the back arrow cancels once and saves nothing, in Estonian`() =
        assertCancelsOnce(AppLanguage.ET) { composeRule.onNodeWithContentDescription(s("setup.back", it)).performClick() }

    @Test
    fun `in the first setup the back arrow cancels once and saves nothing, in English`() =
        assertCancelsOnce(AppLanguage.EN) { composeRule.onNodeWithContentDescription(s("setup.back", it)).performClick() }

    @Test
    fun `in the first setup Cancel cancels once and saves nothing, in Estonian`() =
        assertCancelsOnce(AppLanguage.ET) { composeRule.onNodeWithText(s("setup.cancel_btn", it)).performScrollTo().performClick() }

    @Test
    fun `in the first setup Cancel cancels once and saves nothing, in English`() =
        assertCancelsOnce(AppLanguage.EN) { composeRule.onNodeWithText(s("setup.cancel_btn", it)).performScrollTo().performClick() }

    @Test
    fun `in the first setup system Back cancels once and saves nothing, in Estonian`() =
        assertCancelsOnce(AppLanguage.ET) { composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() } }

    @Test
    fun `in the first setup system Back cancels once and saves nothing, in English`() =
        assertCancelsOnce(AppLanguage.EN) { composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() } }

    @Test
    fun `the first setup with a cancel keeps its welcome, role chips and Start, in Estonian`() =
        assertSetupLookKept(AppLanguage.ET)

    @Test
    fun `the first setup with a cancel keeps its welcome, role chips and Start, in English`() =
        assertSetupLookKept(AppLanguage.EN)

    @Test
    fun `the first setup without a cancel shows no back arrow and no Cancel, in Estonian`() =
        assertNoCancelUi(AppLanguage.ET)

    @Test
    fun `the first setup without a cancel shows no back arrow and no Cancel, in English`() =
        assertNoCancelUi(AppLanguage.EN)

    @Test
    fun `edit mode still shows Edit profile in the top bar, in Estonian`() =
        assertEditTitleInBar(AppLanguage.ET)

    @Test
    fun `edit mode still shows Edit profile in the top bar, in English`() =
        assertEditTitleInBar(AppLanguage.EN)

    @Test
    fun `a first setup reopened after Cancel starts with an empty name and Laps, in Estonian`() =
        assertReopensEmpty(AppLanguage.ET)

    @Test
    fun `a first setup reopened after Cancel starts with an empty name and Laps, in English`() =
        assertReopensEmpty(AppLanguage.EN)

    @Test
    fun `an edit form that turns into the first setup starts from empty fields, not the deleted account's`() {
        var existing by mutableStateOf<UserProfile?>(UserProfile(nickname = "Mari", avatar = "🐻", role = UserRole.PARENT))
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme { SetupScreen(existingProfile = existing, onCancel = { cancelled++ }) { completed += it } }
            }
        }
        composeRule.onNode(hasSetTextAction()).assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("Mari")))

        composeRule.runOnIdle { existing = null }

        composeRule.onNode(hasSetTextAction()).assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        composeRule.onNodeWithText("Laps").performScrollTo().assertIsSelected()
        composeRule.onNodeWithText("🦊").performScrollTo().assertIsSelected()
        composeRule.onNodeWithText("🐻").performScrollTo().assertIsNotSelected()
    }

    private fun assertReopensEmpty(lang: AppLanguage) {
        var shown by mutableStateOf(true)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    if (shown) {
                        SetupScreen(existingProfile = null, onCancel = {
                            cancelled++
                            shown = false
                        }) { completed += it }
                    }
                }
            }
        }
        composeRule.onNode(hasSetTextAction()).performTextInput("Mari")
        composeRule.onNodeWithText(s("setup.role.parent", lang)).performScrollTo().performClick()
        composeRule.onNodeWithText(s("setup.cancel_btn", lang)).performScrollTo().performClick()
        composeRule.onNode(hasSetTextAction()).assertDoesNotExist()

        composeRule.runOnIdle { shown = true }

        composeRule.onNode(hasSetTextAction()).assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        composeRule.onNodeWithText(s("setup.role.child", lang)).performScrollTo().assertIsSelected()
        composeRule.runOnIdle {
            assertEquals(1, cancelled)
            assertTrue("cancelling must not save, got $completed", completed.isEmpty())
        }
    }

    private fun assertCancelsOnce(lang: AppLanguage, cancel: (AppLanguage) -> Unit) {
        show(lang, existingProfile = null, withCancel = true)
        composeRule.onNode(hasSetTextAction()).performTextInput("Mari")

        cancel(lang)

        composeRule.runOnIdle {
            assertEquals(1, cancelled)
            assertTrue("cancelling must not save, got $completed", completed.isEmpty())
        }
    }

    private fun assertSetupLookKept(lang: AppLanguage) {
        show(lang, existingProfile = null, withCancel = true)

        composeRule.onNodeWithContentDescription(s("setup.back", lang)).assertIsDisplayed()
        composeRule.onNodeWithText("🌸").assertIsDisplayed()
        composeRule.onNodeWithText(s("setup.welcome", lang)).assertIsDisplayed()
        composeRule.onNodeWithText(s("setup.subtitle", lang)).assertIsDisplayed()
        composeRule.onNodeWithText(s("setup.role.child", lang)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(s("setup.role.parent", lang)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(s("setup.start_btn", lang)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(s("setup.edit_profile", lang)).assertDoesNotExist()
    }

    private fun assertNoCancelUi(lang: AppLanguage) {
        show(lang, existingProfile = null, withCancel = false)

        composeRule.onNodeWithText(s("setup.start_btn", lang)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription(s("setup.back", lang)).assertDoesNotExist()
        composeRule.onNodeWithText(s("setup.cancel_btn", lang)).assertDoesNotExist()
    }

    private fun assertEditTitleInBar(lang: AppLanguage) {
        show(lang, existingProfile = UserProfile(nickname = "Mari", role = UserRole.PARENT), withCancel = true)

        val back = composeRule.onNodeWithContentDescription(s("setup.back", lang)).fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText(s("setup.edit_profile", lang)).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("the title must sit in the bar beside ←, title $title, back $back", title.top < back.bottom && title.left >= back.right)
        composeRule.onNodeWithText(s("setup.welcome", lang)).assertDoesNotExist()
        composeRule.onNodeWithText(s("setup.cancel_btn", lang)).performScrollTo().assertIsDisplayed()
    }

    private fun show(lang: AppLanguage, existingProfile: UserProfile?, withCancel: Boolean) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    SetupScreen(
                        existingProfile = existingProfile,
                        onCancel = if (withCancel) ({ cancelled++ }) else null
                    ) { completed += it }
                }
            }
        }
    }

    private fun s(key: String, lang: AppLanguage) = AppStrings.get(key, lang)
}
