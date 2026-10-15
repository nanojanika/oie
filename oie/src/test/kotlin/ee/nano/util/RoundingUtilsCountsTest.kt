package ee.nano.util

import org.junit.Assert.assertEquals
import org.junit.Test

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
    fun `no total is 0, not a crash`() {
        assertEquals(0, RoundingUtils.wholePercentageOf(0, 0))
        assertEquals(0, RoundingUtils.wholePercentageOf(3, -1))
    }
}
