package ee.nano.ui.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.UserProfile
import ee.nano.sync.OwnDataState
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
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
class SetupScreenTitleSemanticsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val parent = UserProfile(nickname = "Mari", role = UserRole.PARENT)
    private val child = UserProfile(nickname = "Mari", role = UserRole.CHILD)

    @Test
    fun `the first setup with the back bar is announced and headed as Welcome, in Estonian`() =
        assertTitle(AppLanguage.ET, existingProfile = null, withCancel = true, expected = "Tere tulemast!")

    @Test
    fun `the first setup with the back bar is announced and headed as Welcome, in English`() =
        assertTitle(AppLanguage.EN, existingProfile = null, withCancel = true, expected = "Welcome!")

    @Test
    fun `the first setup without a cancel is announced and headed as Welcome, in Estonian`() =
        assertTitle(AppLanguage.ET, existingProfile = null, withCancel = false, expected = "Tere tulemast!")

    @Test
    fun `the first setup without a cancel is announced and headed as Welcome, in English`() =
        assertTitle(AppLanguage.EN, existingProfile = null, withCancel = false, expected = "Welcome!")

    @Test
    fun `edit mode with the bar is announced as Edit profile and the bar's title is the heading, in Estonian`() =
        assertTitle(AppLanguage.ET, existingProfile = parent, withCancel = true, expected = "Muuda profiili")

    @Test
    fun `edit mode with the bar is announced as Edit profile and the bar's title is the heading, in English`() =
        assertTitle(AppLanguage.EN, existingProfile = parent, withCancel = true, expected = "Edit profile")

    @Test
    fun `edit mode without a cancel has the header's Edit profile as the heading, in Estonian`() =
        assertTitle(AppLanguage.ET, existingProfile = parent, withCancel = false, expected = "Muuda profiili")

    @Test
    fun `edit mode without a cancel has the header's Edit profile as the heading, in English`() =
        assertTitle(AppLanguage.EN, existingProfile = parent, withCancel = false, expected = "Edit profile")

    @Test
    fun `a child's edit with the role change and deletion sections still has one heading, in the bar, in Estonian`() =
        assertTitle(AppLanguage.ET, existingProfile = child, withCancel = true, expected = "Muuda profiili", allSections = true)

    @Test
    fun `a child's edit with the role change and deletion sections still has one heading, in the bar, in English`() =
        assertTitle(AppLanguage.EN, existingProfile = child, withCancel = true, expected = "Edit profile", allSections = true)

    @Test
    fun `a child's edit with the role change and deletion sections and no bar has one heading, in Estonian`() =
        assertTitle(AppLanguage.ET, existingProfile = child, withCancel = false, expected = "Muuda profiili", allSections = true)

    @Test
    fun `a child's edit with the role change and deletion sections and no bar has one heading, in English`() =
        assertTitle(AppLanguage.EN, existingProfile = child, withCancel = false, expected = "Edit profile", allSections = true)

    private fun assertTitle(
        lang: AppLanguage,
        existingProfile: UserProfile?,
        withCancel: Boolean,
        expected: String,
        allSections: Boolean = false
    ) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    SetupScreen(
                        existingProfile          = existingProfile,
                        onCancel                 = if (withCancel) ({}) else null,
                        onRequestRoleChange      = {},
                        onDeleteAccount          = {},
                        onRequestAccountDeletion = {},
                        hasLinkedParents         = allSections,
                        linkedParentsLoaded      = true,
                        hasOwnRemoteData         = allSections,
                        ownDataState             = OwnDataState.READY
                    ) {}
                }
            }
        }

        composeRule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, expected), useUnmergedTree = true)
            .assertExists()

        val headings = composeRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading), useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertEquals("exactly one heading per mode", 1, headings.size)
        val heading = headings.single()
        assertEquals(expected, heading.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text })

        if (existingProfile != null && withCancel) assertHeadingInBar(heading, back = if (lang == AppLanguage.ET) "Tagasi" else "Back")
    }

    private fun assertHeadingInBar(heading: SemanticsNode, back: String) {
        val title = heading.boundsInRoot
        val backBounds = composeRule.onNodeWithContentDescription(back).fetchSemanticsNode().boundsInRoot
        val field = composeRule.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        assertTrue("the heading must sit above the name field, heading $title, field $field", title.top < field.top)
        assertTrue(
            "the heading must overlap ← vertically, heading $title, back $backBounds",
            title.top < backBounds.bottom && title.bottom > backBounds.top
        )
    }
}
