package ee.nano.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.ChildLinkPreview
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.UserProfile
import ee.nano.sync.PairingStatus
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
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
class LinkChildDialogAutoLinkTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.ET
    private val mia = LinkedChild("child-1", "Mia", "🐱", 0)
    private val previews = mutableListOf<String>()
    private val links = mutableListOf<Pair<String, Boolean>>()
    private var alreadyLinked = false
    private val linkResults = ArrayDeque<CompletableDeferred<LinkedChild?>>()
    private var linkedChildren by mutableStateOf(emptyList<LinkedChild>())
    private var clearedErrors = 0

    private fun show() {
        composeRule.setContent {
            MaterialTheme {
                Column {
                    SettingsPairingSection(
                        profile = UserProfile(nickname = "Ema", role = UserRole.PARENT),
                        pairingCode = null,
                        pairingStatus = PairingStatus.IDLE,
                        linkedParents = emptyList(),
                        linkedChildren = linkedChildren,
                        isFirebase = true,
                        lastError = null,
                        lang = lang,
                        onGenerateCode = {},
                        onCopyCode = {},
                        previewChildLink = { code ->
                            previews += code
                            ChildLinkPreview(code, mia.uid, mia.nickname, mia.avatar, isAlreadyLinked = alreadyLinked)
                        },
                        linkChildAndWait = { code, asParent ->
                            links += code to asParent
                            val next = linkResults.removeFirstOrNull()
                            if (next != null) next.await() else mia
                        },
                        onClearError = { clearedErrors++ },
                        hasChildData = { false },
                        onUnlinkChild = {}
                    )
                }
            }
        }
        composeRule.onNode(hasText(AppStrings.get("settings.add_child", lang)) and hasClickAction()).performClick()
        composeRule.waitForIdle()
    }

    private val codeField = SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)

    private fun field() = composeRule.onNode(codeField)

    private fun seo() = composeRule.onNode(hasText(AppStrings.get("settings.link_btn", lang)) and hasClickAction())

    private fun count(matcher: SemanticsMatcher) = composeRule.onAllNodes(matcher).fetchSemanticsNodes().size

    private fun dialogShown() = count(codeField) > 0

    private fun errorShown() = count(hasText(AppStrings.get("sync.error.link_failed", lang))) > 0

    private fun pending(): CompletableDeferred<LinkedChild?> = CompletableDeferred<LinkedChild?>().also { linkResults.addLast(it) }

    private fun failNextLink() {
        pending().complete(null)
    }

    @Test
    fun `the eighth character links the child once without a tap and closes the dialog`() {
        show()

        field().performTextInput("abcdefg")
        composeRule.waitForIdle()
        assertEquals(emptyList<String>(), previews)
        seo().assertIsNotEnabled()

        field().performTextInput("h")
        composeRule.waitForIdle()

        assertEquals(listOf("ABCDEFGH"), previews)
        assertEquals(listOf("ABCDEFGH" to true), links)
        assertEquals(1, clearedErrors)
        assertFalse(dialogShown())
    }

    @Test
    fun `a pasted code with a space or a hyphen links with its code characters`() {
        show()

        field().performTextReplacement("abcd-efgh")
        composeRule.waitForIdle()

        assertEquals(listOf("ABCDEFGH"), previews)
        assertEquals(listOf("ABCDEFGH" to true), links)
        assertFalse(dialogShown())
    }

    @Test
    fun `while the call runs the field is read-only, a spinner is described and nothing starts twice`() {
        val first = pending()
        show()

        field().performTextReplacement("ABCDEFGH")
        composeRule.waitForIdle()

        assertEquals(1, links.size)
        field().assert(SemanticsMatcher.expectValue(SemanticsProperties.IsEditable, false))
        assertEquals(1, count(hasContentDescription(AppStrings.get("settings.linking", lang))))
        composeRule.onNode(hasText(AppStrings.get("action.cancel", lang)) and hasClickAction()).assertIsEnabled()
        field().performImeAction()
        composeRule.waitForIdle()
        assertEquals(1, previews.size)
        assertEquals(1, links.size)

        first.complete(mia)
        composeRule.waitForIdle()
        assertFalse(dialogShown())
    }

    @Test
    fun `a failed call shows the error, keeps the code, starts nothing on its own, and Seo retries`() {
        failNextLink()
        show()

        field().performTextReplacement("ABCDEFGH")
        composeRule.waitForIdle()

        assertEquals(1, links.size)
        assertTrue(errorShown())
        assertTrue(dialogShown())
        field().assertTextEquals("ABCDEFGH", includeEditableText = true)
        field().assert(SemanticsMatcher.expectValue(SemanticsProperties.IsEditable, true))

        linkedChildren = listOf(mia.copy(uid = "other", nickname = "Uku"))
        composeRule.waitForIdle()
        field().performTextInput("J")
        composeRule.waitForIdle()
        assertEquals(1, previews.size)
        assertEquals(1, links.size)

        seo().assertIsEnabled().performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("ABCDEFGH", "ABCDEFGH"), previews)
        assertEquals(2, links.size)
        assertFalse(dialogShown())
    }

    @Test
    fun `after a failed call a corrected code links on its own`() {
        failNextLink()
        show()

        field().performTextReplacement("ABCDEFGH")
        composeRule.waitForIdle()
        assertTrue(errorShown())

        field().performTextReplacement("ABCDEFG")
        composeRule.waitForIdle()
        assertEquals(1, links.size)
        field().performTextInput("J")
        composeRule.waitForIdle()

        assertEquals(listOf("ABCDEFGH", "ABCDEFGJ"), previews)
        assertEquals(listOf("ABCDEFGH" to true, "ABCDEFGJ" to true), links)
        assertFalse(dialogShown())
    }

    @Test
    fun `done with fewer than eight characters does nothing, and done with eight retries`() {
        failNextLink()
        show()

        field().performTextInput("ABCD")
        field().performImeAction()
        composeRule.waitForIdle()
        assertEquals(emptyList<String>(), previews)
        assertTrue(dialogShown())

        field().performTextInput("EFGH")
        composeRule.waitForIdle()
        assertEquals(1, links.size)
        assertTrue(errorShown())

        field().performImeAction()
        composeRule.waitForIdle()
        assertEquals(2, links.size)
        assertFalse(dialogShown())
    }

    @Test
    fun `an already linked child asks Uuenda seost and nothing is linked until Uuenda`() {
        alreadyLinked = true
        show()

        field().performTextReplacement("ABCDEFGH")
        composeRule.waitForIdle()

        assertEquals(listOf("ABCDEFGH"), previews)
        assertEquals(emptyList<Pair<String, Boolean>>(), links)
        assertEquals(1, count(hasText(AppStrings.get("settings.update_child_link_title", lang))))
        assertFalse(dialogShown())

        composeRule.onNode(hasText(AppStrings.get("settings.update_child_link_confirm", lang)) and hasClickAction()).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("ABCDEFGH" to true), links)
        assertEquals(0, count(hasText(AppStrings.get("settings.update_child_link_title", lang))))
    }
}
