package ee.nano.ui.analysis.components

import android.app.Application
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w1280dp-h800dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TimelineColumnFontScaleTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val days = PollenSeverity.entries.map { day(it) } + day(PollenSeverity.NONE).copy(isPollenUnknown = true)

    @Test
    fun `a column keeps its 64 dp width at the default font scale`() {
        show(AppLanguage.ET, fontScale = 1f)
        val width = composeRule.onNodeWithTag("column-0").fetchSemanticsNode().boundsInRoot.width
        assertEquals(with(composeRule.density) { 64.dp.toPx() }, width, 0.5f)
    }

    @Test
    fun `the estonian captions keep whole words at the largest android font`() = assertWholeWords(AppLanguage.ET, 2f)

    @Test
    fun `the english captions keep whole words at the largest android font`() = assertWholeWords(AppLanguage.EN, 2f)

    @Test
    fun `the estonian captions keep whole words at the largest ios text size`() = assertWholeWords(AppLanguage.ET, 3.1f)

    @Test
    fun `the english captions keep whole words at the largest ios text size`() = assertWholeWords(AppLanguage.EN, 3.1f)

    private fun show(lang: AppLanguage, fontScale: Float) = composeRule.setContent {
        CompositionLocalProvider(
            LocalDensity provides Density(LocalDensity.current.density, fontScale),
            LocalAppLanguage provides lang
        ) {
            MaterialTheme {
                Row {
                    days.forEachIndexed { i, day -> TimelineColumn(day, onClick = {}, modifier = Modifier.testTag("column-$i")) }
                }
            }
        }
    }

    private fun assertWholeWords(lang: AppLanguage, fontScale: Float) {
        show(lang, fontScale)
        days.map { timelineSeverityLabel(it, lang) }.forEach { label ->
            val node = composeRule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
            val layouts = mutableListOf<TextLayoutResult>()
            val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            val layout = layouts.single()
            val lines = (0 until layout.lineCount).map { line ->
                assertFalse("\"$label\" is cut with an ellipsis at $fontScale", layout.isLineEllipsized(line))
                label.substring(layout.getLineStart(line), layout.getLineEnd(line)).trim()
            }
            assertEquals("\"$label\" breaks inside a word at $fontScale: $lines", label.split(" "), lines.flatMap { it.split(" ") })
        }
    }

    private fun day(severity: PollenSeverity) = DailyEffectiveness(
        date = "2026-08-10",
        dominantPollen = null,
        pollenSeverity = severity,
        hasSymptoms = false,
        symptoms = emptyList(),
        isMedicationDay = false,
        medications = emptyList(),
        isPollenUnknown = false
    )
}
