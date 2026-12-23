package ee.nano.ui.pollen

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenTrend
import ee.nano.domain.model.PollenStats
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp-xhdpi")
class PeriodStatsCardWrapTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var screenWidth by mutableStateOf(PHONE)
    private var fontScale by mutableStateOf(1f)
    private var lang by mutableStateOf(AppLanguage.ET)

    private fun stats(indicator: PollenIndicator, max: Float) = indicator.id to PollenStats(
        indicatorId = indicator.id,
        maxValue = max,
        avgValue = max / 2,
        peakDate = "2026-05-04",
        totalReadings = 7,
        trend = PollenTrend.UP,
        dataPoints = emptyList()
    )

    private fun showCard() = composeRule.setContent {
        CompositionLocalProvider(
            LocalAppLanguage provides lang,
            LocalDensity provides Density(LocalDensity.current.density, fontScale)
        ) {
            MaterialTheme {
                Box(Modifier.width((screenWidth - LIST_PADDING).dp).verticalScroll(rememberScrollState())) {
                    PeriodStatsCard(
                        stats = mapOf(
                            stats(PollenIndicator.GRASS, 1420f),
                            stats(PollenIndicator.BIRCH, 300f),
                            stats(PollenIndicator.ALDER, 20f)
                        ),
                        preset = DateRangePreset.entries.first()
                    )
                }
            }
        }
    }

    private fun texts(): List<SemanticsNode> = composeRule
        .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult))
        .fetchSemanticsNodes()

    private fun layoutOf(node: SemanticsNode): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        val _ = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        return layouts.single()
    }

    private fun brokenWords(layout: TextLayoutResult): List<String> {
        val text = layout.layoutInput.text.text
        return (1 until layout.lineCount).map { layout.getLineStart(it) }
            .filter { !text[it - 1].isWhitespace() && !text[it].isWhitespace() }
            .map { "\"$text\" breaks before \"${text.substring(it)}\"" }
    }

    private fun boundsOf(text: String) = composeRule.onNodeWithText(text).getBoundsInRoot()

    private fun label(key: String) = AppStrings.get(key, lang)

    @Test
    fun `no word breaks at any font scale on a phone or a narrow screen`() {
        showCard()
        val problems = mutableListOf<String>()
        AppLanguage.entries.forEach { language ->
            listOf(PHONE, NARROW).forEach { width ->
                listOf(1f, 1.3f, 2f).forEach { scale ->
                    lang = language
                    screenWidth = width
                    fontScale = scale
                    composeRule.waitForIdle()
                    val found = texts()
                    assertEquals(TEXT_COUNT, found.size)
                    problems += found.flatMap { brokenWords(layoutOf(it)) }.map { "$language $width dp x$scale: $it" }
                }
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun `at the default font on a phone both rows stay on one line and spread as before`() {
        showCard()
        val dominant = boundsOf(label("stats.dominant"))
        val peak = boundsOf(label("stats.peak_value"))
        val active = boundsOf(label("stats.active_count"))
        assertEquals(dominant.top, peak.top)
        assertEquals(dominant.top, active.top)

        val card = screenWidth - LIST_PADDING
        val date = boundsOf("${label("stats.peak_date")}:")
        val rising = boundsOf("3 ${AppStrings.getPlural("stats.species", 3, lang)}")
        assertEquals(date.top, rising.top)
        assertEquals(CARD_PADDING.toFloat(), date.left.value, 1f)
        assertEquals((card - CARD_PADDING).toFloat(), rising.right.value, 1f)
    }

    @Test
    fun `at font scale 2 the rising count moves whole under the peak date`() {
        fontScale = 2f
        showCard()
        val date = boundsOf("${label("stats.peak_date")}:")
        val rising = boundsOf("${label("stats.rising")}:")
        assertTrue("rising at ${rising.top} is not under the date ending at ${date.bottom}", rising.top >= date.bottom)
        assertEquals(date.left, rising.left)
    }

    @Test
    fun `the peak date is written day first`() {
        showCard()
        composeRule.onNodeWithText("04.05.2026").assertIsDisplayed()
        composeRule.onAllNodesWithText("2026-05-04").assertCountEquals(0)
    }

    private companion object {
        const val PHONE = 411
        const val NARROW = 320
        const val LIST_PADDING = 32
        const val CARD_PADDING = 16
        const val TEXT_COUNT = 11
    }
}
