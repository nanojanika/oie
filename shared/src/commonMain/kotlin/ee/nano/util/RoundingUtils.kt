package ee.nano.util

import kotlin.math.absoluteValue
import kotlin.math.sign

object RoundingUtils {
    private val INT_MIN = Int.MIN_VALUE.toLong()
    private val INT_MAX = Int.MAX_VALUE.toLong()

    fun roundToWholePercentage(value: Float): Int {
        if (!value.isFinite()) return 0
        val hundredths = value.toPlainDecimalHalfUp(2).replace(".", "")
        return hundredths.toLongOrNull()
            ?.coerceIn(INT_MIN, INT_MAX)
            ?.toInt()
            ?: if (hundredths.startsWith('-')) Int.MIN_VALUE else Int.MAX_VALUE
    }

    fun wholePercentageOf(count: Int, total: Int): Int {
        if (total <= 0) return 0
        val scaled = count.toLong() * PERCENT
        val quotient = scaled / total
        val remainder = scaled % total
        return (if (remainder.absoluteValue * 2 >= total) quotient + scaled.sign else quotient).toInt()
    }

    private const val PERCENT = 100L
}
