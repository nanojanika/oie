package ee.nano.ui.common

import android.app.Application
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.v2.createComposeRule
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.theme.DarkColors
import ee.nano.ui.theme.LightColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ChipBordersTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class Borders(
        val filter: BorderStroke,
        val filterSelected: BorderStroke,
        val input: BorderStroke,
        val inputSelected: BorderStroke,
        val assist: BorderStroke,
        val materialDefault: BorderStroke,
    )

    private fun bordersIn(vararg schemes: ColorScheme): List<Borders> {
        val borders = arrayOfNulls<Borders>(schemes.size)
        composeRule.setContent {
            schemes.forEachIndexed { index, scheme ->
                MaterialTheme(colorScheme = scheme) {
                    borders[index] = Borders(
                        filter = outlinedFilterChipBorder(selected = false),
                        filterSelected = outlinedFilterChipBorder(selected = true),
                        input = outlinedInputChipBorder(selected = false),
                        inputSelected = outlinedInputChipBorder(selected = true),
                        assist = outlinedAssistChipBorder(),
                        materialDefault = FilterChipDefaults.filterChipBorder(enabled = true, selected = false),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        return borders.map { checkNotNull(it) }
    }

    private val BorderStroke.color: Color get() = (brush as SolidColor).value

    @Test
    fun `unselected chips are edged in outline and selected ones have no edge, light and dark`() {
        val schemes = listOf("light" to LightColors, "dark" to DarkColors)
        schemes.zip(bordersIn(LightColors, DarkColors)).forEach { (named, borders) ->
            val (name, scheme) = named
            listOf(borders.filter, borders.input, borders.assist).forEach { assertEquals("$name edge", scheme.outline, it.color) }
            listOf(borders.filterSelected, borders.inputSelected).forEach { assertEquals("$name selected", Color.Transparent, it.color) }
        }
    }

    @Test
    fun `the outline clears 3 to 1 on the page and the card where material3's default edge does not`() {
        val schemes = listOf("light" to LightColors, "dark" to DarkColors)
        schemes.zip(bordersIn(LightColors, DarkColors)).forEach { (named, borders) ->
            val (name, scheme) = named
            listOf(scheme.surface, scheme.background, scheme.surfaceContainer).forEach { bg ->
                assertTrue("$name outline on $bg", contrast(scheme.outline, bg) >= 3f)
                assertTrue("$name Material3 default edge on $bg", contrast(borders.materialDefault.color, bg) < 3f)
            }
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }
}
