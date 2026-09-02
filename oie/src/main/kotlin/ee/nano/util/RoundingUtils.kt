package ee.nano.util

import java.math.BigDecimal
import java.math.RoundingMode

object RoundingUtils {
    fun roundToWholePercentage(value: Float): Int {
        if (!value.isFinite()) return 0
        val bd = BigDecimal(value.toString()).multiply(BigDecimal("100"))
        return bd.setScale(0, RoundingMode.HALF_UP)
            .toLong()
            .coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
            .toInt()
    }

    fun roundToWholePercentagePoints(value: Float): Int = roundToWholePercentage(value)
}
