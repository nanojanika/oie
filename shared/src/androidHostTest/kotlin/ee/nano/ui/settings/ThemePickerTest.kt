package ee.nano.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ee.nano.domain.enum.ThemeMode
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ThemePickerTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `the three modes are offered in order and a tap selects one`() {
        val picked = mutableListOf<ThemeMode>()
        composeRule.setContent {
            var mode by remember { mutableStateOf(ThemeMode.DEFAULT) }
            MaterialTheme {
                Column {
                    ThemePicker(mode, AppLanguage.ET) {
                        mode = it
                        picked += it
                    }
                }
            }
        }

        composeRule.onNodeWithText("Süsteem").assertIsNotSelected()
        composeRule.onNodeWithText("Hele").assertIsSelected()
        composeRule.onNodeWithText("Tume").assertIsNotSelected()

        composeRule.onNodeWithText("Süsteem").performClick()

        composeRule.onNodeWithText("Süsteem").assertIsSelected()
        composeRule.onNodeWithText("Hele").assertIsNotSelected()
        composeRule.onNodeWithText("Tume").performClick()

        composeRule.onNodeWithText("Tume").assertIsSelected()
        composeRule.onNodeWithText("Süsteem").assertIsNotSelected()
        composeRule.runOnIdle { assertEquals(listOf(ThemeMode.SYSTEM, ThemeMode.DARK), picked) }
    }

    @Test
    fun `the English options sit in one radio group`() {
        composeRule.setContent {
            MaterialTheme { Column { ThemePicker(ThemeMode.SYSTEM, AppLanguage.EN) {} } }
        }

        val inGroup = hasAnyAncestor(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup))
        listOf("System", "Light", "Dark").forEach {
            composeRule.onNode(hasText(it) and inGroup, useUnmergedTree = true).assertExists()
        }
        composeRule.onNodeWithText("System").assertIsSelected()
        composeRule.onNodeWithText("Light").assertIsNotSelected()
        composeRule.onNodeWithText("Dark").assertIsNotSelected()
    }

    @Test
    fun `the labels exist in both languages`() {
        val labels = listOf("settings.theme_system", "settings.theme_light", "settings.theme_dark")
        assertEquals(listOf("Süsteem", "Hele", "Tume"), labels.map { AppStrings.get(it, AppLanguage.ET) })
        assertEquals(listOf("System", "Light", "Dark"), labels.map { AppStrings.get(it, AppLanguage.EN) })
    }
}
