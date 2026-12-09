package ee.nano.ui.diary

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.SymptomMark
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
class SymptomMarkNoteDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.ET
    private var text by mutableStateOf("")
    private var station by mutableIntStateOf(PollenStation.TARTU.id)
    private var open by mutableStateOf(true)
    private val saved = mutableListOf<Pair<String, Int>>()

    private fun show(existing: SymptomMark?) = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides lang) {
            MaterialTheme {
                if (open) {
                    SymptomMarkNoteDialog(
                        date               = DAY,
                        text               = text,
                        existingLocalMark  = existing,
                        existingRemoteMark = null,
                        isChildContext     = false,
                        stationId          = station,
                        onStationChange    = { station = it },
                        onTextChange       = { text = it },
                        onSave             = { saved += it to station },
                        onDelete           = {},
                        onDismiss          = { open = false }
                    )
                }
            }
        }
    }

    private fun s(key: String) = AppStrings.get(key, lang)

    private fun assertSharedLayout() {
        composeRule.onNodeWithText(s("calendar.symptom_day")).assertExists()
        composeRule.onNodeWithText("26. september 2026").assertExists()
        composeRule.onNodeWithText(s("entry.location")).assertExists()
        composeRule.onNodeWithText(PollenStation.TARTU.name(lang)).assertIsSelected()
        composeRule.onNodeWithTag("symptom-note-save").assertExists()
        composeRule.onNodeWithText(s("symmark.save")).assertExists()
    }

    @Test
    fun `a new mark gets the same title, date, field and location chips as an existing one`() {
        show(existing = null)

        assertSharedLayout()
        composeRule.onNodeWithTag("symptom-note-delete").assertDoesNotExist()

        composeRule.onNodeWithText(PollenStation.PARNU.name(lang)).performClick()
        composeRule.onNodeWithTag(SYMPTOM_NOTE_FIELD_TAG).performTextInput("aevastab")
        composeRule.onNodeWithTag("symptom-note-save").performClick()
        composeRule.runOnIdle { assertEquals(listOf("aevastab" to PollenStation.PARNU.id), saved) }
    }

    @Test
    fun `an existing mark has the same layout and can also be removed`() {
        text = "vana"
        show(existing = SymptomMark(id = 4, date = DAY, notes = "vana", stationId = PollenStation.TARTU.id))

        assertSharedLayout()
        composeRule.onNodeWithTag("symptom-note-delete").assertExists()
    }

    @Test
    fun `done on the keyboard leaves the field and keeps the dialog open`() {
        show(existing = null)
        val field = composeRule.onNodeWithTag(SYMPTOM_NOTE_FIELD_TAG)
        field.performClick()
        field.assertIsFocused()

        field.performImeAction()

        field.assertIsNotFocused()
        composeRule.onNodeWithTag("symptom-note-save").assertExists()
    }

    @Test
    fun `a tap outside the field leaves it and keeps the dialog open`() {
        show(existing = null)
        val field = composeRule.onNodeWithTag(SYMPTOM_NOTE_FIELD_TAG)
        field.performClick()
        field.assertIsFocused()

        composeRule.onNodeWithText("26. september 2026").performClick()

        field.assertIsNotFocused()
        composeRule.onNodeWithTag("symptom-note-save").assertExists()
    }

    @Test
    fun `back while typing leaves the field first and closes the dialog only the second time`() {
        show(existing = null)
        val field = composeRule.onNodeWithTag(SYMPTOM_NOTE_FIELD_TAG)
        field.performClick()
        field.performTextInput("köha")

        Espresso.pressBackUnconditionally()
        composeRule.waitForIdle()
        field.assertIsNotFocused()
        composeRule.runOnIdle { assertEquals(true, open) }

        Espresso.pressBackUnconditionally()
        composeRule.runOnIdle { assertEquals(false, open) }
    }

    private companion object {
        const val DAY = "2026-09-26"
    }
}
