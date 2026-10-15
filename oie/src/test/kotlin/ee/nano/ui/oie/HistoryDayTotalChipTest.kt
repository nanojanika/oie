package ee.nano.ui.oie

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.OieMeasurement
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.theme.color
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
        render(AppLanguage.ET, reading("35", OieIndicator.GRASS))

        composeRule.onNodeWithContentDescription("Kokku 35, Mõõdukas").assertExists()
        assertEquals(OieSeverity.HIGH.color, textColor("35"))
    }

    @Test
    fun `the chip reads its rounded number and level in English`() {
        render(AppLanguage.EN, reading("60", OieIndicator.BIRCH), reading("40.6", OieIndicator.ALDER))

        composeRule.onNodeWithContentDescription("Total 101, High").assertExists()
    }

    private fun render(lang: AppLanguage, vararg rows: OieMeasurement) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme { OieHistoryView(measurements = rows.toList()) }
            }
        }
    }

    private fun textColor(text: String) =
        composeRule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().let { node ->
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            layouts.single().layoutInput.style.color
        }

    private fun reading(value: String, indicator: OieIndicator) =
        OieMeasurement(measured = "2026-05-11 01:00:00", value = value, station = 23, indicator = indicator.id)
}
