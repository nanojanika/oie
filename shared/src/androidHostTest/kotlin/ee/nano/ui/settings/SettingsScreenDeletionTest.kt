package ee.nano.ui.settings

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertAll
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import ee.nano.domain.enum.DefaultTab
import ee.nano.domain.enum.ThemeMode
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.AccountDeletionRequest
import ee.nano.domain.model.ChildLinkPreview
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.RoleChangeRequest
import ee.nano.domain.model.UserProfile
import ee.nano.sync.PairingStatus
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
class SettingsScreenDeletionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var lang = AppLanguage.ET
    private var deleting by mutableStateOf(true)
    private val events = mutableListOf<SettingsEvent>()

    private val kid = LinkedChild(uid = "kid", nickname = "Jüri", avatar = "🐻", colorIndex = 0)
    private val people = SettingsScreenState(
        profile = UserProfile(nickname = "Mari", role = UserRole.PARENT),
        isFirebaseAvailable = true,
        linkedChildren = listOf(kid),
        dependents = listOf(DependentPerson(id = "dep", nickname = "Vanaisa", avatar = "👴", colorIndex = 0)),
    )
    private val parent = people.copy(
        roleChangeRequests = listOf(RoleChangeRequest("kid", "Jüri", "🐻", 0L)),
        accountDeletionRequests = listOf(AccountDeletionRequest("kid2", "Kati", "🦊", 0L)),
    )
    private val child = SettingsScreenState(profile = UserProfile(nickname = "Jüri", role = UserRole.CHILD), isFirebaseAvailable = true)

    @Test
    fun `the banner shows at the top, read without the spinner, and goes when the deletion ends, in Estonian`() =
        assertBannerFollowsTheFlag(AppLanguage.ET, "Kontot kustutatakse…")

    @Test
    fun `the banner shows at the top, read without the spinner, and goes when the deletion ends, in English`() =
        assertBannerFollowsTheFlag(AppLanguage.EN, "Deleting the account…")

    @Test
    fun `a parent's requests, children and managed persons are disabled until the deletion ends`() {
        show(parent)

        composeRule.onAllNodesWithText(s("settings.role.approve")).assertCountEquals(2).assertAll(isNotEnabled())
        composeRule.onNodeWithText(s("settings.role.deny")).assertIsNotEnabled()
        composeRule.onNodeWithText(s("action.cancel")).assertIsNotEnabled()
        composeRule.onNodeWithText(s("settings.add_child")).assertIsNotEnabled()
        composeRule.onNodeWithText(s("settings.add_person")).assertIsNotEnabled()
        composeRule.onAllNodesWithContentDescription(s("settings.remove")).assertCountEquals(2).assertAll(isNotEnabled())
        composeRule.onNodeWithContentDescription(s("action.edit")).assertIsNotEnabled()

        deleting = false

        composeRule.onAllNodesWithText(s("settings.role.approve")).assertAll(isEnabled())
        composeRule.onNodeWithText(s("settings.role.deny")).assertIsEnabled()
        composeRule.onNodeWithText(s("action.cancel")).assertIsEnabled()
        composeRule.onNodeWithText(s("settings.add_child")).assertIsEnabled()
        composeRule.onNodeWithText(s("settings.add_person")).assertIsEnabled()
        composeRule.onAllNodesWithContentDescription(s("settings.remove")).assertAll(isEnabled())
        composeRule.onNodeWithContentDescription(s("action.edit")).assertIsEnabled()
    }

    @Test
    fun `a child's share card does nothing while the deletion runs`() {
        show(child)

        composeRule.onNodeWithText(s("settings.share_code_btn")).performScrollTo().assertIsNotEnabled().performClick()

        composeRule.runOnIdle { assertTrue("no code made", events.isEmpty()) }
        composeRule.onNodeWithText(s("settings.generate_code")).assertDoesNotExist()
    }

    @Test
    fun `Generate sharing code waits for the deletion when no code was made`() {
        deleting = false
        show(child)
        composeRule.onNodeWithText(s("settings.share_code_btn")).performScrollTo().performClick()
        composeRule.onNodeWithText(s("settings.generate_code")).performScrollTo().assertIsEnabled()

        deleting = true

        composeRule.onNodeWithText(s("settings.generate_code")).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun `a shown code can be neither copied nor refreshed while the deletion runs`() {
        deleting = false
        show(child.copy(pairingCode = "NEW12345", pairingStatus = PairingStatus.GENERATED))
        composeRule.onNodeWithText(s("settings.share_code_btn")).performScrollTo().performClick()
        composeRule.onNodeWithText("NEW12345").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(s("settings.copy_code")).assertIsEnabled()
        composeRule.onNodeWithText(s("settings.refresh_code")).assertIsEnabled()

        deleting = true

        composeRule.onNodeWithText(s("settings.copy_code")).assertIsNotEnabled()
        composeRule.onNodeWithText(s("settings.refresh_code")).assertIsNotEnabled()
        composeRule.runOnIdle { assertEquals("the code was shown, never made", emptyList<SettingsEvent>(), events) }
    }

    @Test
    fun `a failed code's Generate a new code waits for the deletion`() = assertNewCodeWaits(PairingStatus.FAILED)

    @Test
    fun `an expired code's Generate a new code waits for the deletion`() = assertNewCodeWaits(PairingStatus.EXPIRED)

    @Test
    fun `dialogs open when the deletion starts keep Cancel but disable their confirm button`() {
        deleting = false
        show(people)

        composeRule.onNodeWithText(s("settings.add_child")).performScrollTo().performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("ABCD1234")
        assertConfirmWaits("settings.link_btn")

        composeRule.onAllNodesWithContentDescription(s("settings.remove"))[0].performScrollTo().performClick()
        assertConfirmWaits("settings.unlink_child_confirm")

        composeRule.onNodeWithText(s("settings.add_person")).performScrollTo().performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("Vanaema")
        assertConfirmWaits("action.add")

        composeRule.onNodeWithContentDescription(s("action.edit")).performScrollTo().performClick()
        assertConfirmWaits("action.save")

        composeRule.onAllNodesWithContentDescription(s("settings.remove"))[1].performScrollTo().performClick()
        assertConfirmWaits("action.delete")

        composeRule.runOnIdle { assertEquals("nothing confirmed", emptyList<SettingsEvent>(), events.filter { it !is SettingsEvent.ClearLastError }) }
    }

    @Test
    fun `the re-link dialog open when the deletion starts disables Update`() {
        deleting = false
        val preview = ChildLinkPreview(code = "ABCD1234", childUid = "kid", nickname = "Jüri", avatar = "🐻", isAlreadyLinked = true)
        show(people, ChildLinkCalls(preview = { preview }, linkAndWait = { _, _ -> kid }))
        composeRule.onNodeWithText(s("settings.add_child")).performScrollTo().performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("ABCD1234")
        composeRule.onNodeWithText(s("settings.link_btn")).performClick()
        composeRule.waitForIdle()

        assertConfirmWaits("settings.update_child_link_confirm")
    }

    @Test
    fun `the profile editor, the home view, the theme and the language stay usable`() {
        show(parent)

        composeRule.onNodeWithContentDescription(s("settings.edit_profile_cd")).performClick()
        composeRule.onNodeWithText(s("settings.default_allergy")).performScrollTo().performClick()
        composeRule.onNodeWithText(s("settings.theme_dark")).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription(s("settings.lang.en_name")).performScrollTo().performClick()

        composeRule.runOnIdle {
            assertEquals(
                listOf(
                    SettingsEvent.EditProfile,
                    SettingsEvent.DefaultTabChanged(DefaultTab.ALLERGY),
                    SettingsEvent.ThemeModeChanged(ThemeMode.DARK),
                    SettingsEvent.LanguageChanged(AppLanguage.EN),
                ),
                events
            )
        }
    }

    private fun assertConfirmWaits(confirmKey: String) {
        composeRule.onNodeWithText(s(confirmKey)).assertIsEnabled()
        deleting = true
        composeRule.onNodeWithText(s(confirmKey)).assertIsNotEnabled()
        composeRule.onNodeWithText(s("action.cancel")).assertIsEnabled().performClick()
        composeRule.onNodeWithText(s(confirmKey)).assertDoesNotExist()
        deleting = false
    }

    private fun assertNewCodeWaits(status: PairingStatus) {
        deleting = false
        show(child.copy(pairingCode = "OLD12345", pairingStatus = status))
        composeRule.onNodeWithText(s("settings.share_code_btn")).performScrollTo().performClick()
        composeRule.onNodeWithText(s("settings.pairing_generate_new")).performScrollTo().assertIsEnabled()

        deleting = true

        composeRule.onNodeWithText(s("settings.pairing_generate_new")).performScrollTo().assertIsNotEnabled()
    }

    private fun assertBannerFollowsTheFlag(language: AppLanguage, text: String) {
        lang = language
        show(parent)

        composeRule.onNodeWithText(text).assertIsDisplayed()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ProgressBarRangeInfo))

        deleting = false

        composeRule.onNodeWithText(text).assertDoesNotExist()
    }

    private fun show(state: SettingsScreenState, linkCalls: ChildLinkCalls = ChildLinkCalls.NONE) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    SettingsScreen(state = state.copy(accountDeletionRunning = deleting), linkCalls = linkCalls) { events += it }
                }
            }
        }
    }

    private fun s(key: String) = AppStrings.get(key, lang)
}
