package ee.nano.ui.settings

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.UserProfile
import ee.nano.sync.OwnDataState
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
class SetupScreenDeletionGateTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.EN

    @Test
    fun `the delete button is disabled with a loading hint until the own data has loaded`() {
        var state by mutableStateOf(OwnDataState.LOADING)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    SetupScreen(
                        existingProfile = UserProfile(nickname = "Mari", role = UserRole.CHILD),
                        onCancel = {},
                        onDeleteAccount = {},
                        ownDataState = state
                    ) {}
                }
            }
        }

        composeRule.onNodeWithText(s("settings.account.delete_loading")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(s("settings.account.delete_btn")).performScrollTo().assertIsNotEnabled()

        state = OwnDataState.READY

        composeRule.onNodeWithText(s("settings.account.delete_btn")).performScrollTo().assertIsEnabled()
        composeRule.onNodeWithText(s("settings.account.delete_loading")).assertDoesNotExist()
    }

    @Test
    fun `while loading, the loading hint wins over the pending-approval hint`() {
        var state by mutableStateOf(OwnDataState.LOADING)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    SetupScreen(
                        existingProfile = UserProfile(nickname = "Mari", role = UserRole.CHILD, pendingDeletion = true),
                        onCancel = {},
                        hasLinkedParents = true,
                        hasOwnRemoteData = true,
                        ownDataState = state
                    ) {}
                }
            }
        }

        composeRule.onNodeWithText(s("settings.account.delete_loading")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(s("settings.account.delete_pending_approval")).assertDoesNotExist()

        state = OwnDataState.READY

        composeRule.onNodeWithText(s("settings.account.delete_pending_approval")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(s("settings.account.delete_btn")).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun `a delete confirmation restored while the own data is loading waits for it`() {
        var state by mutableStateOf(OwnDataState.READY)
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    SetupScreen(
                        existingProfile = UserProfile(nickname = "Mari", role = UserRole.PARENT),
                        onCancel = {},
                        onDeleteAccount = {},
                        ownDataState = state
                    ) {}
                }
            }
        }
        composeRule.onNodeWithText(s("settings.account.delete_btn")).performScrollTo().performClick()
        composeRule.onNodeWithText(s("settings.account.delete_title")).assertIsDisplayed()

        state = OwnDataState.LOADING
        tester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText(s("settings.account.delete_title")).assertDoesNotExist()

        state = OwnDataState.READY

        composeRule.onNodeWithText(s("settings.account.delete_title")).assertIsDisplayed()
    }

    @Test
    fun `after a failed load the button stays disabled and Try again asks for the data again`() {
        var reloads = 0
        var state by mutableStateOf(OwnDataState.FAILED)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    SetupScreen(
                        existingProfile = UserProfile(nickname = "Mari", role = UserRole.CHILD),
                        onCancel = {},
                        onDeleteAccount = {},
                        ownDataState = state,
                        onReloadOwnData = {
                            reloads++
                            state = OwnDataState.LOADING
                        }
                    ) {}
                }
            }
        }

        composeRule.onNodeWithText(s("settings.account.delete_load_failed")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(s("settings.account.delete_btn")).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText(s("error.retry")).performScrollTo().performClick()

        composeRule.runOnIdle { assertEquals(1, reloads) }
        composeRule.onNodeWithText(s("settings.account.delete_loading")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(s("error.retry")).assertDoesNotExist()
    }

    @Test
    fun `while an account deletion runs the role change and Try again are disabled, in Estonian`() {
        var deleting by mutableStateOf(false)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    SetupScreen(
                        existingProfile = UserProfile(nickname = "Mari", role = UserRole.CHILD),
                        onRequestRoleChange = {},
                        onDeleteAccount = {},
                        hasLinkedParents = true,
                        linkedParentsLoaded = true,
                        ownDataState = OwnDataState.FAILED,
                        accountDeletionInProgress = deleting
                    ) {}
                }
            }
        }
        composeRule.onNodeWithText("Muuda rolli vanemaks").performScrollTo().assertIsEnabled()
        composeRule.onNodeWithText("Proovi uuesti").performScrollTo().assertIsEnabled()

        deleting = true

        composeRule.onNodeWithText("Muuda rolli vanemaks").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText("Proovi uuesti").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun `a role change confirmation restored while an account deletion runs is not shown, in Estonian`() {
        var deleting by mutableStateOf(false)
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    SetupScreen(
                        existingProfile = UserProfile(nickname = "Mari", role = UserRole.CHILD),
                        onRequestRoleChange = {},
                        hasLinkedParents = true,
                        linkedParentsLoaded = true,
                        accountDeletionInProgress = deleting
                    ) {}
                }
            }
        }
        composeRule.onNodeWithText("Muuda rolli vanemaks").performScrollTo().performClick()
        composeRule.onNodeWithText("Hakka lapsevanemaks?").assertIsDisplayed()

        deleting = true
        tester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Hakka lapsevanemaks?").assertDoesNotExist()
    }

    @Test
    fun `while any account deletion runs the status line stands in for the hints, read without the spinner, in English`() {
        var deleting by mutableStateOf(true)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    SetupScreen(
                        existingProfile = UserProfile(nickname = "Mari", role = UserRole.CHILD),
                        onCancel = {},
                        onDeleteAccount = {},
                        ownDataState = OwnDataState.FAILED,
                        accountDeletionInProgress = deleting
                    ) {}
                }
            }
        }

        composeRule.onNodeWithText("Deleting the account…").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Deleting the account…").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ProgressBarRangeInfo))
        composeRule.onNodeWithText(s("settings.account.delete_load_failed")).assertDoesNotExist()
        composeRule.onNodeWithText(s("error.retry")).performScrollTo().assertIsNotEnabled()

        deleting = false

        composeRule.onNodeWithText("Deleting the account…").assertDoesNotExist()
        composeRule.onNodeWithText(s("settings.account.delete_load_failed")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(s("error.retry")).performScrollTo().assertIsEnabled()
    }

    private fun s(key: String) = AppStrings.get(key, lang)
}
