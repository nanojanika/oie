package ee.nano.util

import java.math.BigDecimal
import java.math.RoundingMode

object RoundingUtils {
    fun roundToWholePercentage(value: Float): Int {
        if (!value.isFinite()) return 0
        return BigDecimal(value.toString())
            .multiply(BigDecimal("100"))
            .setScale(0, RoundingMode.HALF_UP)
            .toInt()
    }

    fun roundToWholePercentagePoints(value: Float): Int {
        return BigDecimal(value.toString())
            .multiply(BigDecimal("100"))
            .setScale(0, RoundingMode.HALF_UP)
            .toInt()
    }
}
