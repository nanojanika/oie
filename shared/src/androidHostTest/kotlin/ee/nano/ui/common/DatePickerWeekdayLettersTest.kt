package ee.nano.ui.common

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.repoFile
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DatePickerWeekdayLettersTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `the calendar grid draws its body text in small capitals and the typed date does not`() {
        val base = Typography()

        val grid = datePickerTypography(base, DisplayMode.Picker)
        val typed = datePickerTypography(base, DisplayMode.Input)

        assertEquals(SMALL_CAPITALS_FEATURE, grid.bodyLarge.fontFeatureSettings)
        assertEquals(base.copy(bodyLarge = base.bodyLarge.copy(fontFeatureSettings = SMALL_CAPITALS_FEATURE)), grid)
        assertNull(typed.bodyLarge.fontFeatureSettings)
        assertEquals(base, typed)
    }

    @Test
    fun `the app font draws the weekday letters as capitals and leaves the day numbers alone`() {
        val roboto = FontFamily(Font(repoFile("shared/src/commonMain/composeResources/font/roboto_variable.ttf")))
        val plain = TextStyle(fontFamily = roboto, fontSize = 40.sp)
        val capitals = plain.copy(fontFeatureSettings = SMALL_CAPITALS_FEATURE)
        val widths = mutableMapOf<String, Float>()
        composeRule.setContent {
            Column {
                listOf("etknrlp", "0123456789").forEach { text ->
                    Text(text, style = plain, onTextLayout = { widths["plain $text"] = it.getLineRight(0) - it.getLineLeft(0) })
                    Text(text, style = capitals, onTextLayout = { widths["capitals $text"] = it.getLineRight(0) - it.getLineLeft(0) })
                }
            }
        }
        composeRule.waitForIdle()

        assertNotEquals("small capitals change the letters", widths["plain etknrlp"], widths["capitals etknrlp"])
        assertTrue(
            "small capitals are wider than the lower case letters: $widths",
            widths.getValue("capitals etknrlp") > widths.getValue("plain etknrlp")
        )
        assertEquals("small capitals leave the digits as they are", widths["plain 0123456789"], widths["capitals 0123456789"])
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port")
    fun `the screen reader still hears the full lowercase weekday names`() {
        composeRule.setContent {
            MaterialTheme {
                DateInputDialog(title = "Vali", initialIso = "2026-09-07", lang = AppLanguage.ET, onConfirm = {}, onDismiss = {})
            }
        }
        listOf("esmaspäev", "teisipäev", "kolmapäev", "neljapäev", "reede", "laupäev", "pühapäev").forEach { name ->
            assertTrue(
                "$name is not read",
                composeRule.onAllNodesWithContentDescription(name, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            )
        }
    }
}
