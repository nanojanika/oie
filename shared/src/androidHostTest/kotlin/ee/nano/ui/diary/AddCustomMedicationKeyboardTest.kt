package ee.nano.ui.diary

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.input.ImeAction
import androidx.test.platform.app.InstrumentationRegistry
import ee.nano.domain.model.MedicationRecord
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class AddCustomMedicationKeyboardTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.EN
    private val saved = mutableListOf<MedicationRecord>()
    private var dismissals = 0

    @Test
    fun `the name's action key is Next and the dosage's is Done`() {
        show()

        composeRule.onNodeWithTag(NAME).assert(SemanticsMatcher.expectValue(SemanticsProperties.ImeAction, ImeAction.Next))
        composeRule.onNodeWithTag(DOSAGE).assert(SemanticsMatcher.expectValue(SemanticsProperties.ImeAction, ImeAction.Done))
    }

    @Test
    fun `Next on the name moves to the dosage, and Done there leaves the dialog open with its text`() {
        show()

        composeRule.onNodeWithTag(NAME).performClick()
        composeRule.onNodeWithTag(NAME).performTextInput("Ninasprei")
        composeRule.onNodeWithTag(NAME).performImeAction()

        composeRule.onNodeWithTag(DOSAGE).assertIsFocused()

        composeRule.onNodeWithTag(DOSAGE).performTextInput("2 pihustust")
        composeRule.onNodeWithTag(DOSAGE).performImeAction()

        composeRule.onNodeWithTag(DOSAGE).assertIsNotFocused()
        composeRule.onNodeWithTag(NAME).assertIsNotFocused()
        composeRule.onNodeWithText(AppStrings.get("med.custom.title", lang)).assertExists()
        composeRule.onNodeWithTag(NAME).assertTextContains("Ninasprei")
        composeRule.onNodeWithTag(DOSAGE).assertTextContains("2 pihustust")
        composeRule.runOnIdle {
            assertEquals(emptyList<MedicationRecord>(), saved)
            assertEquals(0, dismissals)
        }
    }

    private fun show() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    AddCustomMedicationDialog(onSave = { saved += it }, onDismiss = { dismissals++ })
                }
            }
        }
    }

    private companion object {
        const val NAME = "custom-medication-name"
        const val DOSAGE = "custom-medication-dosage"
    }
}
