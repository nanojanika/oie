package ee.nano.ui.common

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ee.nano.testsupport.RobolectricSdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class InfoNoteTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun show(content: @Composable () -> Unit) = composeRule.setContent { MaterialTheme { Column { content() } } }

    @Test
    fun `a note is one plain text without a role, an action or an icon`() {
        show { InfoNote("Only text") }
        composeRule.onNodeWithText("Only text")
            .assertHasNoClickAction()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Role))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
        composeRule.onNodeWithTag(INFO_NOTE_WARNING_TAG, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag(INFO_ICON_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `a warning note adds a silent icon`() {
        show { InfoNote("Source is down", warning = true) }
        composeRule.onNodeWithTag(INFO_NOTE_WARNING_TAG, useUnmergedTree = true)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
        composeRule.onNodeWithText("Source is down").assertHasNoClickAction()
    }

    @Test
    fun `several texts are read once together and the action stays its own button`() {
        var taps = 0
        show {
            InfoNote(action = { TextButton(onClick = { taps++ }) { Text("Retry") } }) {
                Text("First")
                Text("Second")
            }
        }
        composeRule.onNodeWithText("First").assertTextEquals("First", "Second").assertHasNoClickAction()
        composeRule.onAllNodes(hasClickAction()).assertCountEquals(1)
        composeRule.onNodeWithText("Retry").performClick()
        assertEquals(1, taps)
    }
}
