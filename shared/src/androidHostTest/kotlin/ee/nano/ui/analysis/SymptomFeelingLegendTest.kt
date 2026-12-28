package ee.nano.ui.analysis

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import ee.nano.testsupport.RobolectricSdk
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
class SymptomFeelingLegendTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `feeling digits are centred inside their circles`() = assertDigitsCentred(fontScale = 1f)

    @Test
    fun `feeling digits stay centred with a large system font`() = assertDigitsCentred(fontScale = 2f)

    private fun onePx(): Float = composeRule.density.density

    private fun assertDigitsCentred(fontScale: Float) {
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                MaterialTheme { SymptomFeelingLegendItem(label = "legend") }
            }
        }

        (1..5).forEach { feeling ->
            val circle = composeRule.onNodeWithTag("feeling-legend-$feeling").fetchSemanticsNode().boundsInRoot
            val digitNode = composeRule.onNodeWithText("$feeling", useUnmergedTree = true).fetchSemanticsNode()
            val layouts = mutableListOf<TextLayoutResult>()
            val _ = digitNode.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            val glyph = layouts.single().getBoundingBox(0).translate(digitNode.boundsInRoot.topLeft)
            assertTrue(
                "$feeling overflows its circle: $glyph in $circle",
                glyph.top >= circle.top - 0.5f && glyph.bottom <= circle.bottom + 0.5f
            )
            val offCentre = kotlin.math.abs(glyph.center.y - circle.center.y)
            assertTrue("$feeling is off centre by ${offCentre}px: $glyph in $circle", offCentre <= onePx())
        }
    }
}
