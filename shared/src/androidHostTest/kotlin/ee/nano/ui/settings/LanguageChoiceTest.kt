package ee.nano.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.LanguageSwitcher
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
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
class LanguageChoiceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var typography: Typography

    @Test
    fun `the languages are named EE and EN in both languages, with no flag`() {
        AppLanguage.entries.forEach { lang ->
            assertEquals("EE", AppStrings.get("settings.lang.et", lang))
            assertEquals("EN", AppStrings.get("settings.lang.en", lang))
            listOf("settings.lang.et", "settings.lang.en").forEach { key ->
                val regionalIndicator = AppStrings.get(key, lang).codePoints().anyMatch { it in REGIONAL_INDICATORS }
                assertFalse("$key/$lang is a flag", regionalIndicator)
            }
        }
    }

    @Test
    fun `the globe menu shows EE and EN in the menu's own text style and reads the language names`() {
        val picked = mutableListOf<AppLanguage>()
        show(AppLanguage.ET) { LanguageSwitcher(onLanguageChanged = { picked += it }) }

        composeRule.onNodeWithContentDescription(AppStrings.get("action.change_language", AppLanguage.ET)).performClick()

        assertEquals(typography.labelLarge.fontSize, layoutOf("EE").layoutInput.style.fontSize)
        assertEquals(typography.labelLarge.fontSize, layoutOf("EN").layoutInput.style.fontSize)
        composeRule.onNodeWithContentDescription("Eesti").assertExists()
        composeRule.onNodeWithContentDescription("English").performClick()

        composeRule.runOnIdle { assertEquals(listOf(AppLanguage.EN), picked) }
    }

    @Test
    fun `settings shows EE and EN as body text and reads the language names with their state`() {
        show(AppLanguage.ET) { Column { LanguagePicker(AppLanguage.ET) {} } }

        assertEquals(typography.bodyMedium.fontSize, layoutOf("EE").layoutInput.style.fontSize)
        assertEquals(typography.bodyMedium.fontSize, layoutOf("EN").layoutInput.style.fontSize)
        composeRule.onNodeWithContentDescription("Eesti").assertIsSelected()
        composeRule.onNodeWithContentDescription("English").assertIsNotSelected()
    }

    private fun show(lang: AppLanguage, content: @Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    typography = MaterialTheme.typography
                    content()
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun layoutOf(text: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        val _ = composeRule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        return layouts.single()
    }

    private companion object {
        val REGIONAL_INDICATORS = 0x1F1E6..0x1F1FF
    }
}
