package ee.nano.ui.common

import android.app.Application
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import ee.nano.util.AppLanguage
import org.junit.After
import org.junit.Assert.assertEquals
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

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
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
    fun `estonian formatter keeps the dotted day`() {
        val formatter = datePickerFormatter(AppLanguage.ET)
        assertEquals("5. märts 2026", formatter.formatDate(millis("2026-03-05"), Locale.UK, forContentDescription = false))
        assertEquals("märts 2026", formatter.formatMonthYear(millis("2026-03-01"), Locale.UK))
    }

    @Test
    fun `content descriptions lead with the weekday`() {
        assertEquals("Thursday, 5 March 2026", datePickerFormatter(AppLanguage.EN).formatDate(millis("2026-03-05"), Locale.UK, forContentDescription = true))
        assertEquals("neljapäev, 5. märts 2026", datePickerFormatter(AppLanguage.ET).formatDate(millis("2026-03-05"), Locale.UK, forContentDescription = true))
    }

    @Test
    fun `the dialog shows the english headline day-first and restores the default locale when closed`() {
        var shown by mutableStateOf(true)
        composeRule.setContent {
            if (shown) {
                DateInputDialog(
                    title      = "Pick",
                    initialIso = "2026-03-05",
                    lang       = AppLanguage.EN,
                    onConfirm  = {},
                    onDismiss  = {}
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
