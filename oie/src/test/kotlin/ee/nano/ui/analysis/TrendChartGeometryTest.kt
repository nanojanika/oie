package ee.nano.ui.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrendChartGeometryTest {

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
}
