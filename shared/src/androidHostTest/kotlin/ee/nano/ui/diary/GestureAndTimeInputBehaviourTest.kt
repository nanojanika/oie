package ee.nano.ui.diary

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.percentOffset
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class GestureAndTimeInputBehaviourTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val toggles = mutableListOf<Pair<Long, Int?>>()

    private fun picker() {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    SymptomPicker(
                        allSymptoms = listOf(
                            SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧"),
                            SymptomRecord(id = 7, nameEt = "Minu sümptom", icon = "🌀", isCustom = true)
                        ),
                        selectedSymptoms = emptyMap(),
                        onToggle = { id, severity -> toggles += id to severity },
                        onAddCustom = { _, _ -> },
                        onEditCustom = {},
                        onDeleteCustom = {}
                    )
                }
            }
        }
    }

    @Test
    fun `a tap on a chip toggles once`() {
        picker()
        composeRule.onNodeWithText("🤧 Aevastamine").performClick()
        composeRule.onNodeWithText("🌀 Minu sümptom").performTouchInput { click(percentOffset(0.15f, 0.5f)) }
        composeRule.runOnIdle { assertEquals(listOf(1L to 3, 7L to 3), toggles) }
    }

    @Test
    fun `a long press on a custom chip edits without toggling`() {
        picker()
        composeRule.onNodeWithText("🌀 Minu sümptom").performTouchInput { longClick(percentOffset(0.15f, 0.5f)) }
        composeRule.runOnIdle { assertEquals(emptyList<Pair<Long, Int?>>(), toggles) }
        composeRule.onNodeWithText("Muuda sümptomit").assertExists()
    }

    @Test
    fun `only the custom chip offers a named long-press action`() {
        picker()
        val custom = composeRule.onNodeWithText("🌀 Minu sümptom").fetchSemanticsNode()
        assertEquals("Muuda sümptomit", custom.config.getOrNull(SemanticsActions.OnLongClick)?.label)
        val builtIn = composeRule.onNodeWithText("🤧 Aevastamine").fetchSemanticsNode()
        assertNull(builtIn.config.getOrNull(SemanticsActions.OnLongClick))
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `the keyboard toggle keeps the time and OK returns it`() {
        var confirmed: String? = null
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    ReminderTimePickerDialog(initialTime = "09:30", onConfirm = { confirmed = it }, onDismiss = {})
                }
            }
        }
        composeRule.onNodeWithContentDescription("Enter the time with the keyboard").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Pick the time on the clock").assertExists()
        composeRule.onNodeWithText("OK").performClick()
        composeRule.runOnIdle { assertEquals("09:30", confirmed) }
    }
}
