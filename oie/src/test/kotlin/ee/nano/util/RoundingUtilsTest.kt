package ee.nano.util

import org.junit.Assert.assertEquals
import org.junit.Test

class RoundingUtilsTest {

    @Test
    fun `rounds half up to whole percentage`() {
        assertEquals(50, RoundingUtils.roundToWholePercentage(0.5f))
        assertEquals(51, RoundingUtils.roundToWholePercentage(0.505f))
        assertEquals(50, RoundingUtils.roundToWholePercentage(0.499f))
        assertEquals(51, RoundingUtils.roundToWholePercentage(0.509f))
        
        assertEquals(1, RoundingUtils.roundToWholePercentage(0.005f))
        assertEquals(0, RoundingUtils.roundToWholePercentage(0.004f))
    }

    @Test
    fun `rounds difference half up`() {
        assertEquals(17, RoundingUtils.roundToWholePercentagePoints(0.166f))
        assertEquals(-12, RoundingUtils.roundToWholePercentagePoints(-0.124f))
        assertEquals(-13, RoundingUtils.roundToWholePercentagePoints(-0.125f))
        assertEquals(0, RoundingUtils.roundToWholePercentagePoints(0.004f))
        assertEquals(1, RoundingUtils.roundToWholePercentagePoints(0.005f))
        assertEquals(-1, RoundingUtils.roundToWholePercentagePoints(-0.005f))
    }
}
