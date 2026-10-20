package ee.nano.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.AVATAR_OPTIONS
import ee.nano.domain.model.UserProfile
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SetupScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun newUserInEstonianNeedsANameBeforeStartingAndGetsTheEnteredProfile() =
        assertNewUserFlow(AppLanguage.ET)

    @Test
    fun newUserInEnglishNeedsANameBeforeStartingAndGetsTheEnteredProfile() =
        assertNewUserFlow(AppLanguage.EN)

    @Test
    fun editModeInEstonianPrefillsTheProfileAndShowsThePendingRoleChange() =
        assertEditWithPendingRoleChange(AppLanguage.ET)

    @Test
    fun editModeInEnglishPrefillsTheProfileAndShowsThePendingRoleChange() =
        assertEditWithPendingRoleChange(AppLanguage.EN)

    @Test
    fun editModeWithoutAPendingRequestOffersTheRoleChange() {
        val lang = AppLanguage.ET
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    SetupScreen(
                        existingProfile = UserProfile(nickname = "Mari", role = UserRole.CHILD),
                        onCancel = {},
                        roleChangePending = false,
                        onRequestRoleChange = {},
                        hasLinkedParents = true
                    ) {}
                }
            }
        }

        composeRule.onNodeWithText(s("settings.role.change_btn", lang)).performScrollTo().assertIsEnabled()
        composeRule.onNodeWithText(s("settings.role.pending", lang)).assertDoesNotExist()
    }

    @Test
    fun withoutALinkedParentTheRoleChangeIsDisabledAndSaysWhy() {
        val lang = AppLanguage.EN
        setScreen(lang, UserProfile(nickname = "Mari", role = UserRole.CHILD), hasLinkedParents = false)

        composeRule.onNodeWithText(s("settings.role.change_btn", lang)).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText(s("settings.role.needs_parent", lang)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun confirmingTheRoleChangeDialogSendsOneRequest() {
        val lang = AppLanguage.ET
        var requests = 0
        setScreen(lang, UserProfile(nickname = "Mari", role = UserRole.CHILD), onRequestRoleChange = { requests++ }, hasLinkedParents = true)

        composeRule.onNodeWithText(s("settings.role.change_btn", lang)).performScrollTo().performClick()
        composeRule.onNodeWithText(s("settings.role.change_title", lang)).assertIsDisplayed()
        composeRule.onNodeWithText(s("settings.role.send_request_btn", lang)).performClick()

        composeRule.onNodeWithText(s("settings.role.change_title", lang)).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, requests) }
    }

    @Test
    fun editingNameAndAvatarKeepsTheRestOfTheProfile() {
        val lang = AppLanguage.EN
        val existing = UserProfile(
            nickname = "Mari",
            avatar = "🐶",
            role = UserRole.PARENT,
            firebaseUid = "uid-7",
            selectedStation = 27
        )
        val completed = mutableListOf<UserProfile>()
        setScreen(lang, existing, onComplete = { completed += it })

        composeRule.onNode(hasSetTextAction()).performTextClearance()
        composeRule.onNode(hasSetTextAction()).performTextInput("Kati")
        composeRule.onNodeWithText("🐰").performScrollTo().performClick()
        composeRule.onNodeWithText(s("setup.save_btn", lang)).performScrollTo().performClick()

        composeRule.runOnIdle {
            assertEquals(listOf(existing.copy(nickname = "Kati", avatar = "🐰")), completed)
            assertEquals("uid-7", completed.single().firebaseUid)
            assertEquals(27, completed.single().selectedStation)
            assertEquals(UserRole.PARENT, completed.single().role)
        }
    }

    @Test
    fun plainDeleteAsksForConfirmationThenDeletesOnce() {
        val lang = AppLanguage.ET
        var deletes = 0
        var requests = 0
        setScreen(
            lang,
            UserProfile(nickname = "Mari", role = UserRole.PARENT),
            onDeleteAccount = { deletes++ },
            onRequestAccountDeletion = { requests++ }
        )

        composeRule.onNodeWithText(s("settings.account.delete_btn", lang)).performScrollTo().performClick()
        composeRule.onNodeWithText(s("settings.account.delete_title", lang)).assertIsDisplayed()
        composeRule.onNodeWithText(s("settings.account.delete_confirm", lang)).performClick()

        composeRule.runOnIdle {
            assertEquals(1, deletes)
            assertEquals(0, requests)
        }
    }

    @Test
    fun childWithParentsAndOwnDataRequestsDeletionInsteadOfDeleting() {
        val lang = AppLanguage.EN
        var deletes = 0
        var requests = 0
        setScreen(
            lang,
            UserProfile(nickname = "Mari", role = UserRole.CHILD),
            onDeleteAccount = { deletes++ },
            onRequestAccountDeletion = { requests++ },
            hasLinkedParents = true,
            hasOwnRemoteData = true
        )

        composeRule.onNodeWithText(s("settings.account.delete_btn", lang)).performScrollTo().performClick()
        composeRule.onNodeWithText(s("settings.account.disconnect_confirm_body", lang)).assertIsDisplayed()
        composeRule.onNodeWithText(s("settings.account.disconnect_btn", lang)).performClick()

        composeRule.runOnIdle {
            assertEquals(1, requests)
            assertEquals(0, deletes)
        }
    }

    @Test
    fun pendingDeletionRequestDisablesTheDeleteButtonAndSaysWhy() {
        val lang = AppLanguage.ET
        setScreen(
            lang,
            UserProfile(nickname = "Mari", role = UserRole.CHILD, pendingDeletion = true),
            hasLinkedParents = true,
            hasOwnRemoteData = true
        )

        composeRule.onNodeWithText(s("settings.account.delete_pending_approval", lang)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(s("settings.account.delete_btn", lang)).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun backArrowCancelsOnce() {
        val lang = AppLanguage.ET
        var cancelled = 0
        val completed = mutableListOf<UserProfile>()
        setScreen(lang, UserProfile(nickname = "Mari"), onCancel = { cancelled++ }, onComplete = { completed += it })

        composeRule.onNodeWithContentDescription(s("setup.back", lang)).performClick()

        composeRule.runOnIdle {
            assertEquals(1, cancelled)
            assertEquals(emptyList<UserProfile>(), completed)
        }
    }

    @Test
    fun whitespaceOnlyNameKeepsStartDisabled() {
        val lang = AppLanguage.ET
        setScreen(lang, existing = null)

        composeRule.onNode(hasSetTextAction()).performTextInput("   ")

        composeRule.onNodeWithText(s("setup.start_btn", lang)).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun nameIsCappedAtThirtyCharacters() {
        val lang = AppLanguage.EN
        val completed = mutableListOf<UserProfile>()
        setScreen(lang, existing = null, onComplete = { completed += it })

        composeRule.onNode(hasSetTextAction()).performTextInput("a".repeat(40))
        composeRule.onNodeWithText(s("setup.start_btn", lang)).performScrollTo().assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.runOnIdle { assertEquals("a".repeat(30), completed.single().nickname) }
    }

    private fun setScreen(
        lang: AppLanguage,
        existing: UserProfile?,
        onCancel: (() -> Unit)? = if (existing != null) ({}) else null,
        onRequestRoleChange: () -> Unit = {},
        onDeleteAccount: () -> Unit = {},
        onRequestAccountDeletion: () -> Unit = {},
        hasLinkedParents: Boolean = false,
        hasOwnRemoteData: Boolean = false,
        onComplete: (UserProfile) -> Unit = {}
    ) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    SetupScreen(
                        existingProfile = existing,
                        onCancel = onCancel,
                        onRequestRoleChange = onRequestRoleChange,
                        onDeleteAccount = onDeleteAccount,
                        onRequestAccountDeletion = onRequestAccountDeletion,
                        hasLinkedParents = hasLinkedParents,
                        hasOwnRemoteData = hasOwnRemoteData,
                        onComplete = onComplete
                    )
                }
            }
        }
    }

    private fun assertNewUserFlow(lang: AppLanguage) {
        val completed = mutableListOf<UserProfile>()
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    SetupScreen(existingProfile = null) { completed += it }
                }
            }
        }

        composeRule.onNodeWithText(s("setup.welcome", lang)).assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).assertTextContains(s("setup.your_name", lang))
        composeRule.onNodeWithText(s("setup.choose_avatar", lang)).assertIsDisplayed()
        AVATAR_OPTIONS.forEach { composeRule.onNodeWithText(it).performScrollTo().assertIsDisplayed() }
        composeRule.onNodeWithText(AVATAR_OPTIONS.first()).assertIsSelected()
        composeRule.onNodeWithText(s("setup.role.parent", lang)).performScrollTo().assertIsDisplayed()

        val start = composeRule.onNodeWithText(s("setup.start_btn", lang))
        start.performScrollTo().assertIsNotEnabled()

        composeRule.onNode(hasSetTextAction()).performScrollTo().performTextInput("  Mari ")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithText("🐱").performScrollTo().performClick()
        composeRule.onNodeWithText("🐱").assertIsSelected()
        composeRule.onNodeWithText(AVATAR_OPTIONS.first()).assertIsNotSelected()
        composeRule.onNodeWithText(s("setup.role.parent", lang)).performScrollTo().performClick().assertIsSelected()

        start.performScrollTo().assertIsEnabled().performClick()

        composeRule.runOnIdle {
            assertEquals(1, completed.size)
            assertEquals("Mari", completed.single().nickname)
            assertEquals("🐱", completed.single().avatar)
            assertEquals(UserRole.PARENT, completed.single().role)
        }
    }

    private fun assertEditWithPendingRoleChange(lang: AppLanguage) {
        val existing = UserProfile(
            nickname = "Mari",
            avatar = "🐶",
            role = UserRole.CHILD,
            firebaseUid = "uid-1",
            selectedStation = 25
        )
        val completed = mutableListOf<UserProfile>()
        var cancelled = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    SetupScreen(
                        existingProfile = existing,
                        onCancel = { cancelled++ },
                        roleChangePending = true,
                        onRequestRoleChange = {}
                    ) { completed += it }
                }
            }
        }

        composeRule.onNodeWithText(s("setup.edit_profile", lang)).assertIsDisplayed()
        composeRule.onNodeWithText(s("setup.welcome", lang)).assertDoesNotExist()
        composeRule.onNode(hasSetTextAction()).assertTextContains("Mari")
        composeRule.onNodeWithText("🐶").performScrollTo().assertIsSelected()
        composeRule.onNodeWithText(s("setup.role_question", lang)).assertDoesNotExist()
        composeRule.onNodeWithText(s("settings.role.pending", lang)).performScrollTo()
            .assertIsDisplayed()
            .assertIsNotEnabled()
        composeRule.onNodeWithText(s("settings.role.change_btn", lang)).assertDoesNotExist()

        composeRule.onNodeWithText(s("setup.save_btn", lang)).performScrollTo().assertIsEnabled().performClick()

        composeRule.runOnIdle {
            assertEquals(0, cancelled)
            assertEquals(listOf(existing), completed)
            assertTrue(completed.single().isChild)
        }
    }

    private fun s(key: String, lang: AppLanguage) = AppStrings.get(key, lang)
}
