package ee.nano.util

import kotlin.test.Test
import kotlin.test.assertEquals

class RoundingUtilsCountsTest {

    @Test
    fun `counts round half up exactly`() {
        assertEquals(53, RoundingUtils.wholePercentageOf(21, 40))
        assertEquals(50, RoundingUtils.wholePercentageOf(20, 40))
        assertEquals(13, RoundingUtils.wholePercentageOf(1, 8))
        assertEquals(33, RoundingUtils.wholePercentageOf(1, 3))
        assertEquals(67, RoundingUtils.wholePercentageOf(2, 3))
        assertEquals(1, RoundingUtils.wholePercentageOf(1, 200))
        assertEquals(0, RoundingUtils.wholePercentageOf(1, 201))
        assertEquals(100, RoundingUtils.wholePercentageOf(7, 7))
    }

    @Test
    fun `no total is 0 - not a crash`() {
        assertEquals(0, RoundingUtils.wholePercentageOf(0, 0))
        assertEquals(0, RoundingUtils.wholePercentageOf(3, -1))
    }

    @Test
    fun `a negative count rounds half up away from zero and a huge count wraps as intValue did`() {
        assertEquals(-33, RoundingUtils.wholePercentageOf(-1, 3))
        assertEquals(-13, RoundingUtils.wholePercentageOf(-1, 8))
        assertEquals(-53, RoundingUtils.wholePercentageOf(-21, 40))
        assertEquals(1, RoundingUtils.wholePercentageOf(5, 1000))
        assertEquals(2, RoundingUtils.wholePercentageOf(15, 1000))
        assertEquals(3, RoundingUtils.wholePercentageOf(25, 1000))
        assertEquals(-100, RoundingUtils.wholePercentageOf(Int.MAX_VALUE, 1))
        assertEquals(0, RoundingUtils.wholePercentageOf(Int.MIN_VALUE, 1))
        assertEquals(-1431655799, RoundingUtils.wholePercentageOf(Int.MAX_VALUE, 3))
    }
}
