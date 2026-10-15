package ee.nano.util

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class RoundingUtilsTest(
    private val fraction: Float,
    private val expected: Int,
    @Suppress("unused") private val shown: String,
) {

    @Test
    fun `the fraction rounds half up to a whole number`() {
        assertEquals(expected, RoundingUtils.roundToWholePercentage(fraction))
    }

    companion object {
        private fun row(fraction: Float, expected: Int) = arrayOf<Any>(fraction, expected, fraction.toString())

        @JvmStatic
        @Parameterized.Parameters(name = "{2} is {1}")
        fun cases(): List<Array<Any>> = listOf(
            row(0.5f, 50),
            row(0.505f, 51),
            row(0.499f, 50),
            row(0.509f, 51),
            row(0.005f, 1),
            row(0.004f, 0),
            row(Float.NaN, 0),
            row(Float.POSITIVE_INFINITY, 0),
            row(Float.NEGATIVE_INFINITY, 0),
        )
    }
}
