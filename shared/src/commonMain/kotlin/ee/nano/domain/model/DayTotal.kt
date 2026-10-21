package ee.nano.domain.model

import kotlin.math.roundToInt

fun dayTotalOf(values: Iterable<Double?>): Int {
    val sum = values.sumOf { value -> value?.takeIf { it > 0.0 } ?: 0.0 }
    return if (sum > 0.0) maxOf(1, sum.roundToInt()) else 0
}
