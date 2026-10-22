package ee.nano.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.UserProfile
import ee.nano.sync.PairingStatus
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ShareCodeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `a saved code from an earlier session is never shown, and a tap makes a new one`() {
        var generated = 0
        var liveCode by mutableStateOf<String?>(null)
        var status by mutableStateOf(PairingStatus.IDLE)
        composeRule.setContent {
            MaterialTheme {
                Column {
                    SettingsPairingSection(
                        profile = UserProfile(nickname = "Mari", role = UserRole.CHILD, pairingCode = "OLDCODE1"),
                        pairingCode = liveCode,
                        pairingStatus = status,
                        linkedParents = emptyList(),
                        linkedChildren = emptyList(),
                        isFirebase = true,
                        lastError = null,
                        lang = AppLanguage.ET,
                        onGenerateCode = { generated++ },
                        onCopyCode = {},
                        previewChildLink = { null },
                        linkChildAndWait = { _, _ -> null },
                        onClearError = {},
                        hasChildData = { false },
                        onUnlinkChild = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("Jaga koodi vanemaga").performClick()

        assertEquals(1, generated)
        composeRule.onNodeWithText("OLDCODE1").assertDoesNotExist()

        liveCode = "NEW12345"
        status = PairingStatus.GENERATED
        composeRule.onNodeWithText("NEW12345").assertIsDisplayed()
    }
}
