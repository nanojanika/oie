package ee.nano.ui.settings

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.StartView
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], fontScale = 1.3f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OpeningViewPickersLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun `a phone shows both groups in Estonian`() = assertGroups(AppLanguage.ET, ESTONIAN)

    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun `a phone shows both groups in English`() = assertGroups(AppLanguage.EN, ENGLISH)

    @Test
    @Config(qualifiers = "w800dp-h1280dp")
    fun `a tablet shows both groups in Estonian`() = assertGroups(AppLanguage.ET, ESTONIAN)

    @Test
    @Config(qualifiers = "w800dp-h1280dp")
    fun `a tablet shows both groups in English`() = assertGroups(AppLanguage.EN, ENGLISH)

    private fun assertGroups(lang: AppLanguage, texts: List<String>) {
        val profile = UserProfile(nickname = "Mari", startView = StartView.POLLEN, diaryTab = DiarySubTab.MEDICATION)
        composeRule.setContent {
            PollenPreviewTheme {
                CompositionLocalProvider(LocalAppLanguage provides lang) {
                    ProvideAppWindow { SettingsScreen(SettingsScreenState(profile = profile), ChildLinkCalls.NONE) {} }
                }
            }
        }

        texts.forEach { text ->
            composeRule.onNodeWithText(text).performScrollTo().assertIsDisplayed()
            val laidOut = mutableListOf<TextLayoutResult>()
            val node = composeRule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            val _ = node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(laidOut)
            val layout = laidOut.single()
            assertEquals("$text takes one line", 1, layout.lineCount)
            assertFalse("$text is cut off", layout.isLineEllipsized(0) || layout.getLineRight(0) > layout.layoutInput.constraints.maxWidth)
        }

        val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        listOf(texts[1], texts[6]).forEach { composeRule.onNode(hasText(it) and radio).assertIsSelected() }
    }

    private companion object {
        val ESTONIAN = listOf("Rakendus avaneb vaates", "Õietolm", "Päevik", "Päevik avaneb vahekaardil", "Päevamärge", "Sümptom", "Ravim")
        val ENGLISH = listOf("App opens in", "Pollen", "Diary", "Diary opens on tab", "Marked day", "Symptom", "Medication")
    }
}
