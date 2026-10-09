package ee.nano.util

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class RoundingUtilsTest(
    private val kind: String,
    private val fraction: Float,
    private val expected: Int,
    @Suppress("unused") private val shown: String,
) {

    @Test
    fun `the fraction rounds half up to a whole number`() {
        val actual = if (kind == POINTS) RoundingUtils.roundToWholePercentagePoints(fraction) else RoundingUtils.roundToWholePercentage(fraction)
        assertEquals(expected, actual)
    }

    companion object {
        const val PERCENT = "percent"
        const val POINTS = "points"

        private fun row(kind: String, fraction: Float, expected: Int) = arrayOf<Any>(kind, fraction, expected, fraction.toString())

        @JvmStatic
        @Parameterized.Parameters(name = "{0} {3} is {2}")
        fun cases(): List<Array<Any>> = listOf(
            row(PERCENT, 0.5f, 50),
            row(PERCENT, 0.505f, 51),
            row(PERCENT, 0.499f, 50),
            row(PERCENT, 0.509f, 51),
            row(PERCENT, 0.005f, 1),
            row(PERCENT, 0.004f, 0),
            row(PERCENT, Float.NaN, 0),
            row(PERCENT, Float.POSITIVE_INFINITY, 0),
            row(PERCENT, Float.NEGATIVE_INFINITY, 0),
            row(POINTS, 0.166f, 17),
            row(POINTS, -0.124f, -12),
            row(POINTS, -0.125f, -13),
            row(POINTS, 0.004f, 0),
            row(POINTS, 0.005f, 1),
            row(POINTS, -0.005f, -1),
        )
    }
}
