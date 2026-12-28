package ee.nano.ui.common

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class DateInputDialogLocaleTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var originalLocale: Locale

    @Before
    fun setUp() {
        originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY)
    }

    @After
    fun tearDown() {
        Locale.setDefault(originalLocale)
    }

    private fun millis(iso: String) = LocalDate.parse(iso).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    @Test
    fun `english formatter is day-first`() {
        val formatter = datePickerFormatter(AppLanguage.EN)
        assertEquals("5 March 2026", formatter.formatDate(millis("2026-03-05"), Locale.UK, forContentDescription = false))
        assertEquals("March 2026", formatter.formatMonthYear(millis("2026-03-01"), Locale.UK))
    }

    @Test
    fun `estonian formatter keeps the dotted day and a capital only on the month label`() {
        val formatter = datePickerFormatter(AppLanguage.ET)
        assertEquals("5. Märts 2026", formatter.formatDate(millis("2026-03-05"), Locale.UK, forContentDescription = false))
        assertEquals("Märts 2026", formatter.formatMonthYear(millis("2026-03-01"), Locale.UK))
    }

    @Test
    fun `content descriptions lead with the weekday`() {
        assertEquals("Thursday, 5 March 2026", datePickerFormatter(AppLanguage.EN).formatDate(millis("2026-03-05"), Locale.UK, forContentDescription = true))
        assertEquals("neljapäev, 5. märts 2026", datePickerFormatter(AppLanguage.ET).formatDate(millis("2026-03-05"), Locale.UK, forContentDescription = true))
    }

    private fun shown(text: String, substring: Boolean = false) =
        composeRule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun described(text: String) =
        composeRule.onAllNodesWithContentDescription(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun openOnEnglishPhone(lang: AppLanguage, onConfirm: (String) -> Unit = {}): String {
        Locale.setDefault(Locale.US)
        composeRule.setContent {
            DateInputDialog(title = "Pick", initialIso = "2026-09-07", lang = lang, onConfirm = onConfirm, onDismiss = {})
        }
        return typedText()
    }

    private fun typedText(): String =
        composeRule.onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    @Test
    @Config(qualifiers = "en-rUS-land")
    fun `estonian picker in compact-height text input on an english phone is day-first and estonian`() {
        assertEquals("07.09.2026", openOnEnglishPhone(AppLanguage.ET))
        assertTrue(shown("Kuupäev"))
        assertFalse(shown("Date"))
        assertTrue(described("Lülitu kalendrisisestusrežiimile"))
        assertFalse(described("Switch to calendar input mode"))
    }

    @Test
    @Config(qualifiers = "en-rUS-land")
    fun `english picker in compact-height text input on an english phone is day-first`() {
        assertEquals("07/09/2026", openOnEnglishPhone(AppLanguage.EN))
        assertTrue(shown("Date"))
        assertFalse(shown("Kuupäev"))
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-port")
    fun `estonian calendar grid on an english phone uses estonian strings`() {
        Locale.setDefault(Locale.US)
        composeRule.setContent {
            DateInputDialog(title = "Pick", initialIso = "2026-09-07", lang = AppLanguage.ET, onConfirm = {}, onDismiss = {})
        }
        assertTrue(described("Lülitu tekstisisestusrežiimile"))
        assertFalse(described("Switch to text input mode"))
        assertTrue(described("Järgmine kuu"))
        assertFalse(described("Next month"))
    }

    @Test
    @Config(qualifiers = "en-rUS-land")
    fun `a day-first estonian date typed on an english phone confirms as that day`() {
        var confirmed: String? = null
        openOnEnglishPhone(AppLanguage.ET) { confirmed = it }
        composeRule.onNode(hasSetTextAction()).performTextReplacement("05032026")
        assertEquals("05.03.2026", typedText())
        composeRule.onNodeWithText(AppStrings.get("datepicker.ok", AppLanguage.ET)).performClick()
        assertEquals("2026-03-05", confirmed)
    }

    @Test
    @Config(qualifiers = "en-rUS-land")
    fun `a date with month 13 shows the estonian error`() {
        openOnEnglishPhone(AppLanguage.ET)
        composeRule.onNode(hasSetTextAction()).performTextReplacement("01132026")
        assertTrue(shown("Kuupäev ei ühti eeldatud mustriga", substring = true))
        assertFalse(shown("Date does not match", substring = true))
        assertFalse(shown(AppStrings.get("datepicker.no_such_date", AppLanguage.ET)))
    }

    private fun okButton() =
        composeRule.onNode(hasText(AppStrings.get("datepicker.ok", AppLanguage.ET)) and hasClickAction())

    @Test
    @Config(qualifiers = "en-rUS-land")
    fun `a day past the end of the month is rejected before ok until it is fixed`() {
        var confirmed: String? = null
        openOnEnglishPhone(AppLanguage.ET) { confirmed = it }
        composeRule.onNode(hasSetTextAction()).performTextReplacement("31042026")
        composeRule.waitForIdle()
        assertTrue(shown(AppStrings.get("datepicker.no_such_date", AppLanguage.ET)))
        assertFalse(shown("30. Aprill 2026"))
        assertEquals("31.04.2026", typedText())
        okButton().assertIsNotEnabled()

        composeRule.onNode(hasSetTextAction()).performTextReplacement("30042026")
        composeRule.waitForIdle()
        assertFalse(shown(AppStrings.get("datepicker.no_such_date", AppLanguage.ET)))
        assertTrue(shown("30. Aprill 2026"))
        okButton().assertIsEnabled().performClick()
        assertEquals("2026-04-30", confirmed)
    }

    @Test
    @Config(qualifiers = "en-rUS-land")
    fun `a day past the end of the month typed key by key stays as typed`() {
        openOnEnglishPhone(AppLanguage.ET)
        val field = composeRule.onNode(hasSetTextAction())
        field.performTextClearance()
        "31042026".forEach { digit -> field.performTextInput(digit.toString()) }
        composeRule.waitForIdle()
        assertEquals("31.04.2026", typedText())
        assertTrue(shown(AppStrings.get("datepicker.no_such_date", AppLanguage.ET)))
        okButton().assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "en-rUS-land")
    fun `the twenty-ninth of february needs a leap year`() {
        openOnEnglishPhone(AppLanguage.ET)
        composeRule.onNode(hasSetTextAction()).performTextReplacement("29022027")
        composeRule.waitForIdle()
        assertTrue(shown(AppStrings.get("datepicker.no_such_date", AppLanguage.ET)))
        assertEquals("29.02.2027", typedText())
        assertFalse(shown("28. Veebruar 2027"))
        okButton().assertIsNotEnabled()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("29022028")
        composeRule.waitForIdle()
        assertTrue(shown("29. Veebruar 2028"))
        okButton().assertIsEnabled()
    }

    @Test
    @Config(qualifiers = "en-rUS-land")
    fun `the error survives recreation and clears when the calendar is shown`() {
        val restorer = StateRestorationTester(composeRule)
        Locale.setDefault(Locale.US)
        restorer.setContent {
            DateInputDialog(title = "Pick", initialIso = "2026-09-07", lang = AppLanguage.ET, onConfirm = {}, onDismiss = {})
        }
        composeRule.onNode(hasSetTextAction()).performTextReplacement("31042026")
        restorer.emulateSavedInstanceStateRestore()
        assertTrue(shown(AppStrings.get("datepicker.no_such_date", AppLanguage.ET)))
        okButton().assertIsNotEnabled()

        composeRule.onNodeWithContentDescription("Lülitu kalendrisisestusrežiimile").performClick()
        assertFalse(shown(AppStrings.get("datepicker.no_such_date", AppLanguage.ET)))
        composeRule.onNodeWithContentDescription("Lülitu tekstisisestusrežiimile").performClick()
        assertFalse(shown(AppStrings.get("datepicker.no_such_date", AppLanguage.ET)))
        okButton().assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "en-rUS-land")
    fun `a date material3 already rejects shows only its error`() {
        Locale.setDefault(Locale.US)
        composeRule.setContent {
            DateInputDialog(
                title = "Pick",
                initialIso = "2026-05-02",
                lang = AppLanguage.ET,
                onConfirm = {},
                onDismiss = {}
            )
        }
        composeRule.onNode(hasSetTextAction()).performTextReplacement("31042101")
        composeRule.waitForIdle()
        assertFalse(shown(AppStrings.get("datepicker.no_such_date", AppLanguage.ET)))
        okButton().assertIsNotEnabled()
    }

    @Test
    fun `only a complete entry past the month's end is impossible`() {
        assertTrue(isImpossibleTypedDate("31042026"))
        assertTrue(isImpossibleTypedDate("31062026"))
        assertTrue(isImpossibleTypedDate("30022028"))
        assertTrue(isImpossibleTypedDate("29022100"))
        assertFalse(isImpossibleTypedDate("29022000"))
        assertFalse(isImpossibleTypedDate("31012026"))
        assertFalse(isImpossibleTypedDate("3104202"))
        assertFalse(isImpossibleTypedDate("32042026"))
        assertFalse(isImpossibleTypedDate("01132026"))
        assertFalse(isImpossibleTypedDate("00042026"))
    }

    private fun paneTitled(title: String) =
        composeRule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title), useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-port")
    fun `the pane title is the dialog title, not material3's device-language dialog`() {
        Locale.setDefault(Locale.US)
        composeRule.setContent {
            DateInputDialog(title = "Alguskuupäev", initialIso = "2026-09-07", lang = AppLanguage.ET, onConfirm = {}, onDismiss = {})
        }
        assertTrue(paneTitled("Alguskuupäev"))
        assertFalse(paneTitled("Dialog"))
    }

    @Test
    fun `the dialog shows the english headline day-first and restores the default locale when closed`() {
        var shown by mutableStateOf(true)
        composeRule.setContent {
            if (shown) {
                DateInputDialog(
                    title = "Pick",
                    initialIso = "2026-03-05",
                    lang = AppLanguage.EN,
                    onConfirm = {},
                    onDismiss = {}
                )
            }
        }
        try {
            assertTrue(composeRule.onAllNodesWithText("5 March 2026").fetchSemanticsNodes().isNotEmpty())
            assertTrue(composeRule.onAllNodesWithText("March 5, 2026", substring = true).fetchSemanticsNodes().isEmpty())
            assertEquals(ENGLISH_PICKER_LOCALE, Locale.getDefault())
        } finally {
            shown = false
            composeRule.waitForIdle()
        }

        assertEquals(Locale.GERMANY, Locale.getDefault())
    }

    @Test
    fun `overlapping pickers restore the default only when the last one ends`() {
        PickerDefaultLocale.acquire(ENGLISH_PICKER_LOCALE)
        PickerDefaultLocale.acquire(ESTONIAN_PICKER_LOCALE)
        PickerDefaultLocale.release()
        assertEquals(ESTONIAN_PICKER_LOCALE, Locale.getDefault())
        PickerDefaultLocale.release()
        assertEquals(Locale.GERMANY, Locale.getDefault())
        PickerDefaultLocale.release()
        assertEquals(Locale.GERMANY, Locale.getDefault())
    }

    @Test
    fun `a default the system changed meanwhile is left alone`() {
        PickerDefaultLocale.acquire(ENGLISH_PICKER_LOCALE)
        Locale.setDefault(Locale.FRANCE)
        PickerDefaultLocale.release()
        assertEquals(Locale.FRANCE, Locale.getDefault())
    }

    @Test
    fun `an abandoned hold is released`() {
        val hold = PickerDefaultLocale.Hold(ENGLISH_PICKER_LOCALE)
        assertEquals(ENGLISH_PICKER_LOCALE, Locale.getDefault())
        hold.onAbandoned()
        hold.onForgotten()
        assertEquals(Locale.GERMANY, Locale.getDefault())
    }
}
