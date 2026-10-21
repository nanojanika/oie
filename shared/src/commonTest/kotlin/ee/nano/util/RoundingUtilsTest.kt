package ee.nano.util

import ee.nano.testsupport.assertEachRow
import kotlin.test.Test
import kotlin.test.assertEquals

class RoundingUtilsTest {

    @Test
    fun `the fraction rounds half up to a whole number`() {
        assertEachRow(cases, { (_, expected, shown) -> "$shown is $expected" }) { (fraction, expected, _) ->
            assertEquals(expected, RoundingUtils.roundToWholePercentage(fraction))
        }
    }

    private companion object {
        private fun row(fraction: Float, expected: Int) = Triple(fraction, expected, fraction.toString())

        val cases: List<Triple<Float, Int, String>> = listOf(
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
