package ee.nano.ui.analysis

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.HealthEvent
import ee.nano.testsupport.RobolectricSdk
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SymptomDayLegendTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var hostView: View

    private val d1 = "2026-10-17"
    private val d2 = "2026-10-18"
    private val d3 = "2026-10-19"
    private val species = ChartSeries(
        indicator = PollenIndicator.BIRCH,
        label     = "Kask",
        points    = listOf(d1 to 3f, d2 to 5f, d3 to 0f),
        color     = Color(0xFFC77C02)
    )

    private fun showChart(healthEventsByDate: Map<String, HealthEvent>) {
        composeRule.setContent {
            hostView = LocalView.current
            MaterialTheme {
                AnalysisLineChart(
                    series                = listOf(species),
                    startDate             = d1,
                    endDate               = d3,
                    markedDates           = healthEventsByDate.keys,
                    symptomSeverityByDate = healthEventsByDate.mapNotNull { (d, e) -> e.symptomSeverity?.let { d to it } }.toMap(),
                    healthEventsByDate    = healthEventsByDate
                )
            }
        }
    }

    private fun swatchMarkReach(): Int {
        composeRule.waitForIdle()
        val box = composeRule.onNodeWithTag("symptom-day-legend-marker", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInWindow
        val root = hostView.rootView
        val full = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        composeRule.runOnUiThread { root.draw(Canvas(full)) }
        val left = box.left.roundToInt()
        val top = box.top.roundToInt()
        val pixels = Bitmap.createBitmap(full, left, top, box.width.roundToInt(), box.height.roundToInt())
            .asImageBitmap().toPixelMap()
        val middle = pixels.height / 2
        var reach = 0
        for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
            val c = pixels[x, y]
            if (c.blue > c.red + 0.2f && c.blue > c.green + 0.15f && c.red < 0.5f) reach = maxOf(reach, kotlin.math.abs(y - middle))
        }
        return reach
    }

    @Test
    fun `diary symptom days show the diamond by Sümptomipäev and no Päevamärge row`() {
        showChart(mapOf(d3 to HealthEvent(d3, symptomSeverity = 4, symptomIds = listOf(1L))))

        composeRule.onNodeWithText("Sümptomipäev").assertExists()
        composeRule.onNodeWithText("Päevamärge", substring = true).assertDoesNotExist()
        val reach = swatchMarkReach()
        val threeDp = (3 * composeRule.density.density).roundToInt()
        assertTrue("the legend swatch shows no diamond: the marked-day blue reaches only $reach px from its middle", reach >= threeDp)
    }

    @Test
    fun `a day mark keeps the Päevamärge row next to the diamond`() {
        showChart(
            mapOf(
                d2 to HealthEvent(d2, symptomSeverity = 3, symptomIds = listOf(1L)),
                d3 to HealthEvent(d3, hasMarkedDay = true, symptomIds = listOf(2L))
            )
        )

        composeRule.onNodeWithTag("symptom-day-legend-marker", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Päevamärge").assertExists()
    }
}
