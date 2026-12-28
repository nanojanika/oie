package ee.nano.ui.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.profileEditorViewModel
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ProfileEditorRouteCancelTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val lang = AppLanguage.ET
    private val profiles = FakeUserProfileRepository()
    private val sync = FakeSyncRoles()
    private var closes = 0

    @Test
    fun `a guest's back arrow closes the editor once and saves nothing`() =
        assertGuestCancelClosesOnce { composeRule.onNodeWithContentDescription(s("setup.back")).performClick() }

    @Test
    fun `a guest's Cancel closes the editor once and saves nothing`() =
        assertGuestCancelClosesOnce { composeRule.onNodeWithText(s("setup.cancel_btn")).performScrollTo().performClick() }

    @Test
    fun `while its own account deletion runs there is no back arrow, no Cancel and Back does not close`() {
        profiles.save(UserProfile(nickname = "Mari"))
        val remote = CompletableDeferred<Boolean>()
        sync.deleteAccountAnswer = { remote.await() }
        val viewModel = show()
        composeRule.onNodeWithContentDescription(s("setup.back")).assertExists()

        composeRule.runOnUiThread { viewModel.onEvent(ProfileEditorEvent.DeleteAccount) }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(s("setup.back")).assertDoesNotExist()
        composeRule.onNodeWithText(s("setup.cancel_btn")).assertDoesNotExist()
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.runOnIdle { assertEquals(0, closes) }
    }

    @Test
    fun `while an account deletion clears the stored profile the editor stays the edit form`() {
        profiles.save(UserProfile(nickname = "Mari"))
        val remote = CompletableDeferred<Boolean>()
        sync.deleteAccountAnswer = {
            profiles.save(UserProfile())
            remote.await()
        }
        val viewModel = show()

        composeRule.runOnUiThread { viewModel.onEvent(ProfileEditorEvent.DeleteAccount) }
        composeRule.waitForIdle()

        assertFalse("the store is cleared mid-deletion", profiles.get().isSetUp)
        composeRule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Muuda profiili"), useUnmergedTree = true)
            .assertExists()
        composeRule.onNodeWithText("Tere tulemast!").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(s("setup.back")).assertDoesNotExist()
        composeRule.onNodeWithText(s("setup.cancel_btn")).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(0, closes) }
    }

    @Test
    fun `an editor rebuilt while another's deletion clears the store keeps the edit form, then shows an empty first setup`() {
        profiles.save(UserProfile(nickname = "Mari"))
        sync.accountDeletionRunning.value = true
        val viewModel = show()

        composeRule.runOnUiThread { profiles.save(UserProfile()) }
        composeRule.waitForIdle()

        composeRule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Muuda profiili"), useUnmergedTree = true)
            .assertExists()
        composeRule.onNodeWithText("Tere tulemast!").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(s("setup.back")).assertExists()

        composeRule.runOnUiThread { sync.accountDeletionRunning.value = false }
        composeRule.waitForIdle()

        composeRule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Tere tulemast!"), useUnmergedTree = true)
            .assertExists()
        composeRule.onNodeWithContentDescription(s("setup.back")).assertExists()
        composeRule.onNode(hasSetTextAction())
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        composeRule.onNodeWithText(s("setup.role.child")).performScrollTo().assertIsSelected()
        composeRule.runOnIdle {
            assertEquals(0, closes)
            assertFalse("only the editor that deleted closes", viewModel.uiState.value.accountDeleted)
        }
    }

    @Test
    fun `an editor that sees another's deletion is closed by its back arrow`() =
        assertOthersDeletionLetsLeave { composeRule.onNodeWithContentDescription(s("setup.back")).performClick() }

    @Test
    fun `an editor that sees another's deletion is closed by Cancel`() =
        assertOthersDeletionLetsLeave { composeRule.onNodeWithText(s("setup.cancel_btn")).performScrollTo().performClick() }

    @Test
    fun `an editor that sees another's deletion is closed by Back`() =
        assertOthersDeletionLetsLeave { composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() } }

    @Test
    fun `the deleting editor shows the status line until the outcome, in Estonian`() {
        profiles.save(UserProfile(nickname = "Mari"))
        val remote = CompletableDeferred<Boolean>()
        sync.deleteAccountAnswer = { remote.await() }
        val viewModel = show()
        composeRule.onNodeWithText("Kontot kustutatakse…").assertDoesNotExist()

        composeRule.runOnUiThread { viewModel.onEvent(ProfileEditorEvent.DeleteAccount) }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Kontot kustutatakse…").performScrollTo().assertIsDisplayed()
        composeRule.runOnUiThread { remote.complete(false) }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Kontot kustutatakse…").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(s("setup.back")).assertExists()
    }

    private fun assertOthersDeletionLetsLeave(leave: () -> Unit) {
        profiles.save(UserProfile(nickname = "Mari"))
        sync.accountDeletionRunning.value = true
        val viewModel = show()
        composeRule.onNodeWithText("Kontot kustutatakse…").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(s("setup.save_btn")).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText(s("settings.account.delete_btn")).performScrollTo().assertIsNotEnabled()

        leave()

        composeRule.runOnIdle {
            assertEquals(1, closes)
            assertFalse("leaving is not the deletion's outcome", viewModel.uiState.value.accountDeleted)
            assertTrue("leaving saves nothing", sync.calls.none { it.name == "uploadCurrentProfile" })
        }
    }

    private fun assertGuestCancelClosesOnce(cancel: () -> Unit) {
        assertFalse("the test starts as a guest", profiles.get().isSetUp)
        show()
        composeRule.onNodeWithText(s("setup.welcome")).assertExists()
        composeRule.onNodeWithText(s("setup.cancel_btn")).performScrollTo().assertExists()
        composeRule.onNode(hasSetTextAction()).performTextInput("Mari")

        cancel()

        composeRule.runOnIdle {
            assertEquals(1, closes)
            assertFalse("cancelling must not save a profile, got ${profiles.get()}", profiles.get().isSetUp)
            assertTrue("cancelling must not upload the profile", sync.calls.none { it.name == "uploadCurrentProfile" })
        }
    }

    private fun show(): ProfileEditorViewModel {
        val viewModel = profileEditorViewModel(profiles = profiles, sync = sync)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme { ProfileEditorRoute(viewModel = viewModel, onClose = { closes++ }) }
            }
        }
        composeRule.waitForIdle()
        return viewModel
    }

    private fun s(key: String) = AppStrings.get(key, lang)
}
