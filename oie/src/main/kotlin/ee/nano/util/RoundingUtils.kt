package ee.nano.util

import java.math.BigDecimal
import java.math.RoundingMode

object RoundingUtils {
    private val INT_MIN = BigDecimal(Int.MIN_VALUE)
    private val INT_MAX = BigDecimal(Int.MAX_VALUE)

    fun roundToWholePercentage(value: Float): Int {
        if (!value.isFinite()) return 0
        val bd = BigDecimal(value.toString()).multiply(BigDecimal("100"))
        return bd.setScale(0, RoundingMode.HALF_UP)
            .max(INT_MIN)
            .min(INT_MAX)
            .toInt()
    }

    fun roundToWholePercentagePoints(value: Float): Int = roundToWholePercentage(value)
}
