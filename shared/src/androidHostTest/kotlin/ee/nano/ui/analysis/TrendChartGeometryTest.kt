package ee.nano.ui.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToLong

class TrendChartGeometryTest {

    private companion object {
        const val EDGE_TOLERANCE = 0.001f
    }

    @Test
    fun `the first and last day sit the inset in from the edges`() {
        val count = 172
        assertEquals(30f, trendDayX(0, count, width = 1000f, inset = 30f), 0.001f)
        assertEquals(970f, trendDayX(count - 1, count, width = 1000f, inset = 30f), 0.001f)
        (0 until count).forEach { i ->
            val x = trendDayX(i, count, width = 1000f, inset = 30f)
            assertTrue("day $i at $x", x in 30f..970f)
        }
    }

    @Test
    fun `the days between are evenly spaced by the step`() {
        val step = trendDayStep(count = 5, width = 440f, inset = 20f)
        assertEquals(100f, step, 0.001f)
        (0 until 4).forEach { i ->
            assertEquals(step, trendDayX(i + 1, 5, 440f, 20f) - trendDayX(i, 5, 440f, 20f), 0.001f)
        }
    }

    @Test
    fun `a single day sits in the middle and spans the width`() {
        assertEquals(250f, trendDayX(0, count = 1, width = 500f, inset = 30f), 0.001f)
        assertEquals(500f, trendDayStep(count = 1, width = 500f, inset = 30f), 0.001f)
    }

    @Test
    fun `an inset wider than half the canvas is clamped to the middle`() {
        assertEquals(50f, trendDayX(0, count = 3, width = 100f, inset = 80f), 0.001f)
        assertEquals(50f, trendDayX(2, count = 3, width = 100f, inset = 80f), 0.001f)
        assertEquals(0f, trendDayStep(count = 3, width = 100f, inset = 80f), 0.001f)
    }

    @Test
    fun `the symptom-day marker is a diamond around its centre, not an X`() {
        val corners = symptomDayMarkerCorners(x = 100f, y = 50f, radius = 6f)
        assertEquals(listOf(100f to 44f, 106f to 50f, 100f to 56f, 94f to 50f), corners)
    }

    @Test
    fun `labels every step and always the last day`() {
        assertEquals(listOf(0, 3, 6, 9), trendLabelIndices(count = 10, step = 3f, minGap = 3))
        assertEquals(listOf(0, 4, 8, 11), trendLabelIndices(count = 12, step = 4f, minGap = 3))
    }

    @Test
    fun `the label before the last is dropped when it would come too close`() {
        assertEquals(listOf(0, 4, 9), trendLabelIndices(count = 10, step = 4f, minGap = 4))
    }

    @Test
    fun `a lone first label stays when the last is too close to it`() {
        assertEquals(listOf(0), trendLabelIndices(count = 3, step = 5f, minGap = 5))
        assertEquals(listOf(0), trendLabelIndices(count = 1, step = 1f, minGap = 1))
        assertEquals(emptyList<Int>(), trendLabelIndices(count = 0, step = 1f, minGap = 1))
    }

    @Test
    fun `with no measured value above zero the y axis has no labels`() {
        listOf(0f, -1f, Float.NaN).forEach { max ->
            val axis = trendYAxis(max)
            assertTrue("labels for $max: ${axis.ticks}", axis.ticks.isEmpty())
            assertTrue(axis.top > 0f)
        }
    }

    @Test
    fun `a small maximum does not repeat 0 on the y axis`() {
        assertEquals(listOf("1", "0"), trendYAxis(1f).ticks.map(::trendYAxisLabel))
        assertEquals(listOf("1", "0"), trendYAxis(0.4f).ticks.map(::trendYAxisLabel))
        assertEquals(listOf("3", "2", "1", "0"), trendYAxis(3f).ticks.map(::trendYAxisLabel))
    }

    @Test
    fun `larger maxima get round steps and thousands stay distinct`() {
        assertEquals(listOf("100", "50", "0"), trendYAxis(100f).ticks.map(::trendYAxisLabel))
        assertEquals(listOf("2k", "1500", "1k", "500", "0"), trendYAxis(1800f).ticks.map(::trendYAxisLabel))
        assertEquals(listOf("6k", "4k", "2k", "0"), trendYAxis(4500f).ticks.map(::trendYAxisLabel))
    }

    @Test
    fun `every maximum gets distinct labels, at most five, and a top that covers the data`() {
        (1..30_000 step 7).map { it / 3f }.forEach { max ->
            val axis = trendYAxis(max)
            val labels = axis.ticks.map(::trendYAxisLabel)
            assertEquals("labels for $max: $labels", labels.size, labels.toSet().size)
            assertTrue("too many labels for $max: $labels", labels.size in 2..5)
            assertTrue("top ${axis.top} below $max", axis.top >= max)
            assertEquals(axis.top, axis.ticks.first(), 0f)
            assertEquals(0f, axis.ticks.last(), 0f)
        }
    }

    @Test
    fun `the listed maxima get distinct whole-number ticks and labels`() {
        val expected = mapOf(
            1f to listOf("1", "0"),
            2f to listOf("2", "1", "0"),
            3f to listOf("3", "2", "1", "0"),
            5f to listOf("6", "4", "2", "0"),
            7f to listOf("8", "6", "4", "2", "0"),
            40f to listOf("40", "30", "20", "10", "0"),
            1500f to listOf("1500", "1k", "500", "0")
        )
        expected.forEach { (max, labels) ->
            val axis = trendYAxis(max)
            val shown = axis.ticks.map(::trendYAxisLabel)
            assertEquals("labels for $max", labels, shown)
            assertEquals("ticks for $max: ${axis.ticks}", axis.ticks.size, axis.ticks.toSet().size)
            axis.ticks.forEach { tick -> assertEquals("tick $tick for $max", tick.roundToLong().toFloat(), tick, 0f) }
            shown.forEach { label -> assertTrue("label $label for $max", Regex("""^\d+k?$""").matches(label)) }
        }
    }

    private fun layoutAt(fontScale: Float, pxPerDp: Float): Triple<SymptomDayTopLayout, Pair<Float, Float>, Float> {
        val iconSize = 11f * fontScale * pxPerDp
        val digitSize = 9f * fontScale * pxPerDp
        val iconAscent = -0.95f * iconSize
        val iconDescent = 0.25f * iconSize
        val digitHeight = (0.93f + 0.24f) * digitSize
        val layout = symptomDayTopLayout(pxPerDp, digitHeight, iconAscent, iconDescent, iconCount = 3)
        return Triple(layout, iconAscent to iconDescent, digitHeight)
    }

    @Test
    fun `at the default font size the symptom day top keeps its badge and icon positions`() {
        listOf(1f, 2.625f).forEach { pxPerDp ->
            val (layout, _, _) = layoutAt(fontScale = 1f, pxPerDp = pxPerDp)
            assertEquals(8f * pxPerDp, layout.badgeRadius, 0.001f)
            assertEquals(10f * pxPerDp, layout.badgeCenterY, 0.001f)
            assertEquals(listOf(30f, 44f, 58f).map { it * pxPerDp }, layout.iconBaselines)
        }
    }

    @Test
    fun `at every font size the symptom icons start below the feeling badge and do not overlap`() {
        listOf(1f, 1.3f, 1.5f, 2f).forEach { scale ->
            listOf(1f, 2.625f).forEach { pxPerDp ->
                val (layout, metrics, digitHeight) = layoutAt(scale, pxPerDp)
                val (ascent, descent) = metrics
                val badgeBottom = layout.badgeCenterY + layout.badgeRadius
                assertTrue("badge cut at the top at $scale", layout.badgeCenterY - layout.badgeRadius >= 0f)
                assertTrue("digit wider than the badge at $scale", digitHeight <= 2 * layout.badgeRadius)
                assertTrue(
                    "first icon top ${layout.iconBaselines.first() + ascent} above badge bottom $badgeBottom at $scale",
                    layout.iconBaselines.first() + ascent >= badgeBottom - EDGE_TOLERANCE
                )
                layout.iconBaselines.zipWithNext().forEach { (upper, lower) ->
                    assertTrue("icons overlap at $scale", lower + ascent >= upper + descent - EDGE_TOLERANCE)
                }
            }
        }
    }
}
