package ee.nano.ui.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import ee.nano.ui.common.PlatformBackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.test.performClick
import ee.nano.domain.enum.NavSection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class AccountDeletionProgressTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var deleting by mutableStateOf(true)
    private var sectionBacks = 0

    @Test
    fun `the progress screen stands in for the sections until the deletion ends, in Estonian`() =
        assertProgressScreenFollowsTheFlag(AppLanguage.ET, "Kontot kustutatakse…")

    @Test
    fun `the progress screen stands in for the sections until the deletion ends, in English`() =
        assertProgressScreenFollowsTheFlag(AppLanguage.EN, "Deleting the account…")

    private var editorOpen by mutableStateOf(false)

    private fun showShellWithSeaded() {
        composeRule.setContent {
            val sectionStates = rememberSaveableStateHolder()
            var generations by remember { mutableStateOf(IntArray(NavSection.entries.size)) }
            MaterialTheme {
                SectionRestartOnDeletionEffect(running = deleting) {
                    generations = sectionStates.restartSections(NavSection.entries, generations)
                }
                if (editorOpen) Text("editor")
                else AccountDeletionGate(running = deleting) {
                    sectionStates.SaveableStateProvider(sectionStateKey(NavSection.SETTINGS, generations)) {
                        var code by rememberSaveable { mutableStateOf("") }
                        TextButton(onClick = { code = "ABC123" }) { Text("code=$code") }
                    }
                }
            }
        }
        composeRule.onNodeWithText("code=").performClick()
        composeRule.onNodeWithText("code=ABC123").assertIsDisplayed()
    }

    private fun assertSeadedStartsAfresh() {
        composeRule.onNodeWithText("code=").assertIsDisplayed()
        composeRule.onNodeWithText("code=ABC123").assertDoesNotExist()
    }

    @Test
    fun `a deletion starts the sections afresh, so a dialog left open does not come back`() {
        deleting = false
        showShellWithSeaded()

        deleting = true
        composeRule.onNodeWithText("Kontot kustutatakse…").assertIsDisplayed()
        deleting = false

        assertSeadedStartsAfresh()
    }

    @Test
    fun `a deletion that runs and ends under the profile editor starts the sections afresh too`() {
        deleting = false
        showShellWithSeaded()

        editorOpen = true
        composeRule.onNodeWithText("editor").assertIsDisplayed()
        deleting = true
        composeRule.waitForIdle()
        deleting = false
        composeRule.waitForIdle()
        editorOpen = false

        assertSeadedStartsAfresh()
    }

    @Test
    fun `without a deletion a section keeps its saved state under the editor`() {
        deleting = false
        showShellWithSeaded()

        editorOpen = true
        composeRule.onNodeWithText("editor").assertIsDisplayed()
        editorOpen = false

        composeRule.onNodeWithText("code=ABC123").assertIsDisplayed()
    }

    @Test
    fun `restarting sections drops their saved state and moves only their keys on`() {
        val removed = mutableListOf<Any>()
        val holder = object : SaveableStateHolder {
            @Composable
            override fun SaveableStateProvider(key: Any, content: @Composable () -> Unit) = content()
            override fun removeState(key: Any) { removed += key }
        }
        val generations = IntArray(NavSection.entries.size).also { it[NavSection.DIARY.ordinal] = 2 }

        val next = holder.restartSections(setOf(NavSection.DIARY, NavSection.SETTINGS), generations)

        assertEquals(listOf("DIARY#2", "SETTINGS#0"), removed)
        assertEquals("DIARY#3", sectionStateKey(NavSection.DIARY, next))
        assertEquals("SETTINGS#1", sectionStateKey(NavSection.SETTINGS, next))
        assertEquals("POLLEN#0", sectionStateKey(NavSection.POLLEN, next))
        assertEquals("the input is not changed", 2, generations[NavSection.DIARY.ordinal])
    }

    private fun assertProgressScreenFollowsTheFlag(lang: AppLanguage, text: String) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    AccountDeletionGate(running = deleting) {
                        PlatformBackHandler { sectionBacks++ }
                        Text("Päevik")
                    }
                }
            }
        }

        composeRule.onNodeWithText(text).assertIsDisplayed()
        composeRule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, text), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Päevik").assertDoesNotExist()
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.runOnIdle {
            assertFalse("Back is swallowed, the app stays", composeRule.activity.isFinishing)
            assertEquals(0, sectionBacks)
        }

        deleting = false

        composeRule.onNodeWithText("Päevik").assertIsDisplayed()
        composeRule.onNodeWithText(text).assertDoesNotExist()
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.runOnIdle { assertEquals("the section's Back works again", 1, sectionBacks) }
    }
}
