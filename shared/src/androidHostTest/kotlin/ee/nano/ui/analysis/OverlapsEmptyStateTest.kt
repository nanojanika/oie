package ee.nano.ui.analysis

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import ee.nano.domain.enum.NavSection
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.navigation.AppBottomBar
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w360dp-h640dp", fontScale = 2f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OverlapsEmptyStateTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun show(lang: AppLanguage) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    Column {
                        Box(Modifier.weight(1f)) {
                            AnalysisScreen(
                                state = AnalysisScreenState(
                                    data = AnalysisDataUiState(startDate = "2026-05-01", endDate = "2026-05-20"),
                                    correlation = CorrelationUiState.Empty(hasAnyDataOverall = false),
                                    timeline = TimelineScreenState(EffectivenessTimelineUiState.Success(EffectivenessAnalysis(emptyList(), emptyList())))
                                )
                            ) {}
                        }
                        AppBottomBar(NavSection.ANALYSIS, iconOnly = false, onSelect = {})
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun assertReachable(lang: AppLanguage) {
        show(lang)
        listOf("analysis.overlaps.title", "analysis.overlaps.description", "analysis.overlaps.button.diary").forEach { key ->
            val text = AppStrings.get(key, lang)
            val node = composeRule.onNodeWithText(text, useUnmergedTree = true).performScrollTo().assertIsDisplayed().fetchSemanticsNode()
            val layouts = mutableListOf<TextLayoutResult>()
            val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            val layout = layouts.single()
            assertFalse("$text is cut off at the bottom", layout.didOverflowHeight)
            assertTrue("$text is cut off at the side", (0 until layout.lineCount).all { layout.getLineRight(it) <= layout.size.width })
            assertEquals("$text is not fully in sight", node.size.height.toFloat(), node.boundsInRoot.height, 1f)
        }
    }

    @Test
    fun `at font scale 2 on a 360 x 640 dp phone the whole Estonian empty state can be read and used`() = assertReachable(AppLanguage.ET)

    @Test
    fun `at font scale 2 on a 360 x 640 dp phone the whole English empty state can be read and used`() = assertReachable(AppLanguage.EN)
}
