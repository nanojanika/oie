package ee.nano.ui.pollen

import android.app.Application
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.PollenMeasurement
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.theme.PollenTheme
import ee.nano.ui.theme.textColor
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class HistoryDayTotalChipTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `grass 35 alone is a moderate total beside a high grass pill`() {
        render(AppLanguage.ET, reading("35", PollenIndicator.GRASS))

        composeRule.onNodeWithContentDescription("Kokku 35, Mõõdukas").assertExists()
        assertEquals(PollenSeverity.HIGH.textColor(scheme), textColor("35"))
    }

    @Test
    fun `the dark theme draws the species value in High's dark text shade`() {
        render(AppLanguage.ET, reading("35", PollenIndicator.GRASS), darkTheme = true)

        assertEquals(PollenSeverity.HIGH.textColor(scheme), textColor("35"))
    }

    @Test
    fun `the chip reads its rounded number and level in English`() {
        render(AppLanguage.EN, reading("60", PollenIndicator.BIRCH), reading("40.6", PollenIndicator.ALDER))

        composeRule.onNodeWithContentDescription("Total 101, High").assertExists()
    }

    private lateinit var scheme: ColorScheme

    private fun render(lang: AppLanguage, vararg rows: PollenMeasurement, darkTheme: Boolean = false) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                PollenTheme(darkTheme = darkTheme) {
                    scheme = MaterialTheme.colorScheme
                    PollenHistoryView(measurements = rows.toList())
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun textColor(text: String) =
        composeRule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().let { node ->
            val layouts = mutableListOf<TextLayoutResult>()
            val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            layouts.single().layoutInput.style.color
        }

    private fun reading(value: String, indicator: PollenIndicator) =
        PollenMeasurement(measured = "2026-05-11 01:00:00", value = value, station = 23, indicator = indicator.id)
}
