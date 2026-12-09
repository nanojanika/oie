package ee.nano.ui.pollen

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenTrend
import ee.nano.domain.model.PollenMeasurement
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
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PollenCardNameWrapTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `every species name stays on one line in Estonian`() = assertNamesOnOneLine(AppLanguage.ET)

    @Test
    fun `every species name stays on one line in English`() = assertNamesOnOneLine(AppLanguage.EN)

    @Test
    fun `on a wide screen the badge stays on the name's line`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    Box(Modifier.width(600.dp)) {
                        PollenCard(
                            measurement = PollenMeasurement(
                                measured = "2026-09-26 00:00:00",
                                value = "0",
                                station = 23,
                                indicator = PollenIndicator.GRASS.id
                            )
                        )
                    }
                }
            }
        }

        val name = composeRule.onNodeWithText(PollenIndicator.GRASS.displayName(AppLanguage.ET)).getBoundsInRoot()
        val badge = composeRule.onNodeWithText(AppStrings.get("severity.none", AppLanguage.ET)).getBoundsInRoot()
        assertTrue(badge.top < name.bottom && badge.bottom > name.top)
        assertTrue(badge.left > name.right)
    }

    private fun assertNamesOnOneLine(lang: AppLanguage) {
        var indicator by mutableStateOf(PollenIndicator.entries.first())
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.3f)) {
                    MaterialTheme {
                        Box(Modifier.width(328.dp)) {
                            PollenCard(
                                measurement = PollenMeasurement(
                                    measured = "2026-09-26 00:00:00",
                                    value = "0",
                                    station = 23,
                                    indicator = indicator.id
                                ),
                                stats = PollenStats(
                                    indicatorId = indicator.id,
                                    maxValue = 0f,
                                    avgValue = 0f,
                                    peakDate = "",
                                    totalReadings = 1,
                                    trend = PollenTrend.UP,
                                    dataPoints = emptyList()
                                )
                            )
                        }
                    }
                }
            }
        }

        PollenIndicator.entries.forEach { current ->
            indicator = current
            composeRule.waitForIdle()
            val name = current.displayName(lang)
            val layouts = mutableListOf<TextLayoutResult>()
            val _ = composeRule.onNodeWithText(name).fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            assertEquals("\"$name\" wraps", 1, layouts.single().lineCount)
        }
    }
}
