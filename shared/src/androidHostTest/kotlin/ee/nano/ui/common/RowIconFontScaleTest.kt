package ee.nano.ui.common

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.theme.EmojiSize
import org.junit.Assert.assertEquals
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
class RowIconFontScaleTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `a row icon keeps its 24 dp box at the default font scale`() {
        val bounds = render(MARKED_DAY_ICON, fontScale = 1f, fontSize = TextUnit.Unspecified)
        val px = with(composeRule.density) { RowIconMinSize.toPx() }
        assertEquals(px, bounds.height, 0.5f)
        assertEquals(px, bounds.width, 0.5f)
    }

    @Test
    fun `the marked day circle is not clipped at a large system font`() =
        assertGlyphInside(MARKED_DAY_ICON, fontScale = 2f, fontSize = TextUnit.Unspecified)

    @Test
    fun `a symptom emoji is not clipped at the largest ios text size`() =
        assertGlyphInside("🔥", fontScale = 3.1f, fontSize = TextUnit.Unspecified)

    @Test
    fun `a comparison row emoji is not clipped at the largest ios text size`() =
        assertGlyphInside("🔥", fontScale = 3.1f, fontSize = EmojiSize.Body)

    @Test
    fun `row icons keep one width at the largest ios text size so the names line up`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 3.1f)) {
                MaterialTheme {
                    Column {
                        RowIcon(MARKED_DAY_ICON, modifier = Modifier.testTag("mark"))
                        RowIcon("🔥", modifier = Modifier.testTag("flame"))
                    }
                }
            }
        }
        val mark = composeRule.onNodeWithTag("mark").fetchSemanticsNode().boundsInRoot.width
        val flame = composeRule.onNodeWithTag("flame").fetchSemanticsNode().boundsInRoot.width
        assertEquals("the names after ⬤ and 🔥 start at different x", mark, flame, 0.5f)
    }

    private fun render(icon: String, fontScale: Float, fontSize: TextUnit) =
        composeRule.run {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    MaterialTheme { RowIcon(icon, modifier = Modifier.testTag("row-icon"), fontSize = fontSize) }
                }
            }
            onNodeWithTag("row-icon").fetchSemanticsNode().boundsInRoot
        }

    private fun assertGlyphInside(icon: String, fontScale: Float, fontSize: TextUnit) {
        val box = render(icon, fontScale, fontSize)
        val node = composeRule.onNodeWithText(icon, useUnmergedTree = true).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        val layout = layouts.single()
        val textBox = node.boundsInRoot
        val lineHeight = layout.getLineBottom(0) - layout.getLineTop(0)
        assertTrue("$icon line ${lineHeight}px is taller than its text $textBox", lineHeight <= textBox.height + 0.5f)
        val glyph = layout.getBoundingBox(0).translate(textBox.topLeft)
        assertTrue(
            "$icon text $textBox sticks out of its box $box",
            textBox.top >= box.top - 0.5f && textBox.bottom <= box.bottom + 0.5f &&
                textBox.left >= box.left - 0.5f && textBox.right <= box.right + 0.5f
        )
        assertTrue(
            "$icon is clipped: $glyph outside $textBox",
            glyph.top >= textBox.top - 0.5f && glyph.bottom <= textBox.bottom + 0.5f &&
                glyph.left >= textBox.left - 0.5f && glyph.right <= textBox.right + 0.5f
        )
    }
}
