package ee.nano.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ProfileCardTapTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var opened = 0
    private lateinit var inputModes: InputModeManager

    private fun show(role: UserRole = UserRole.PARENT) = composeRule.setContent {
        inputModes = LocalInputModeManager.current
        PollenPreviewTheme {
            Column {
                SettingsAccountSection(
                    profile = UserProfile(nickname = "Mari", avatar = "🦊", role = role),
                    isFirebase = true,
                    lang = AppLanguage.ET,
                    onEditProfile = { opened++ }
                )
            }
        }
    }

    private fun part(text: String): SemanticsNodeInteraction = composeRule.onNodeWithText(text, useUnmergedTree = true)

    private fun card(): SemanticsNodeInteraction = composeRule.onNode(hasClickAction())

    private fun assertOpenedOnce() = composeRule.runOnIdle { assertEquals(1, opened) }

    @Test
    fun `a tap on the avatar opens the profile editor once`() {
        show()
        part("🦊").performClick()
        assertOpenedOnce()
    }

    @Test
    fun `a tap on the name opens the profile editor once`() {
        show()
        part("Mari").performClick()
        assertOpenedOnce()
    }

    @Test
    fun `a tap on a parent's role opens the profile editor once`() {
        show()
        part("Vanem").performClick()
        assertOpenedOnce()
    }

    @Test
    fun `a tap on a child's role opens the profile editor once`() {
        show(UserRole.CHILD)
        part("Laps").performClick()
        assertOpenedOnce()
    }

    @Test
    fun `a tap at the pencil's end of the card opens the profile editor once`() {
        show()
        card().performTouchInput { click(centerRight.copy(x = right - PENCIL_INSET_DP * density)) }
        assertOpenedOnce()
    }

    @Test
    fun `the card is one button that reads the avatar, name and role and names its action`() {
        show()
        card().assertTextEquals("🦊", "Mari", "Vanem")
        val semantics = card().fetchSemanticsNode().config
        assertEquals(Role.Button, semantics.getOrNull(SemanticsProperties.Role))
        assertEquals("Muuda profiili", semantics.getOrNull(SemanticsActions.OnClick)?.label)
        assertEquals(null, semantics.getOrNull(SemanticsProperties.ContentDescription))
    }

    @Test
    fun `Enter on the focused card opens the profile editor once`() {
        show()
        composeRule.runOnIdle { inputModes.requestInputMode(InputMode.Keyboard) }
        card().performSemanticsAction(SemanticsActions.RequestFocus)
        card().performKeyInput { pressKey(Key.Enter) }
        assertOpenedOnce()
    }

    private companion object {
        const val PENCIL_INSET_DP = 28
    }
}
