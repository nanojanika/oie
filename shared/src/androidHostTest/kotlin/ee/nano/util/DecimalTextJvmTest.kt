package ee.nano.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class DecimalTextJvmTest {

    private val random = Random(42)

    private val values: List<Float> = listOf(
        0.1f, 0.25f, 0.35f, 0.45f, 0.04f, 0.05f, 0.049f, 0.449f, 0.499f, 0.3f, 1e-7f, 1e-10f, Float.MIN_VALUE, 0.0f, -0.0f, -0.25f,
        -0.04f, 0.5f, 0.505f, 0.509f, 0.005f, 0.004f, 1.5f, 2.5f, 123.456f, 1234567.9f, 1.5e10f, Float.MAX_VALUE, -Float.MAX_VALUE,
        1.6777218E7f, 1.23456792E8f, 16777217f, 0.95f, 0.995f, 9.95f, 99.95f, 0.15f, 0.75f, 2.675f, 1.005f, 100f, 1e7f, 12345678f,
        0.001f, 0.0001f, 0.00123f, -1.5f, -2.5f, -0.5f, -0.05f, -0.95f, 999.5f, 0.55f, 0.65f, 0.85f, 1.1754944E-38f, 1e38f,
        9.999999E7f, 1e8f, 123456.7f, 8388608.5f, 8388607.5f, 4194304.5f, 4194303.5f, 2.5e-3f, 1.0E-3f, 9.9999E-4f,
        359427.125f, 1.5474251E26f, 1.2379401E27f, 1.2621775E-29f, -1.5474251E26f
    ) + List(4000) { i ->
        when (i % 5) {
            0 -> random.nextFloat()
            1 -> random.nextFloat() * 100
            2 -> random.nextFloat() * 10000
            3 -> Float.fromBits(random.nextInt()).takeIf { it.isFinite() } ?: 1f
            else -> (random.nextInt(100000) / 100.0).toFloat()
        }
    }

    @Test
    fun `toPlainDecimalHalfUp is BigDecimal of the float's text with setScale HALF_UP as a plain string at every scale`() {
        values.forEach { value ->
            (-3..3).forEach { scale ->
                assertEquals(
                    BigDecimal(value.toString()).setScale(scale, RoundingMode.HALF_UP).toPlainString(),
                    value.toPlainDecimalHalfUp(scale),
                    "$value at scale $scale"
                )
            }
        }
    }

    @Test
    fun `toWholeNumberHalfUp is the Formatter's whole-number float in Locale US`() {
        (values + listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)).forEach { value ->
            assertEquals(String.format(Locale.US, "%.0f", value), value.toWholeNumberHalfUp(), value.toString())
        }
    }

    @Test
    fun `RoundingUtils gives pollen's BigDecimal results`() {
        (values + listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)).forEach { value ->
            assertEquals(pollenRoundToWholePercentage(value), RoundingUtils.roundToWholePercentage(value), value.toString())
        }
        repeat(3000) { i ->
            val count = if (i % 7 == 0) random.nextInt() else random.nextInt(2001) - 1000
            val total = if (i % 7 == 0) random.nextInt() else random.nextInt(2001) - 1000
            assertEquals(pollenWholePercentageOf(count, total), RoundingUtils.wholePercentageOf(count, total), "$count of $total")
        }
    }

    private fun pollenRoundToWholePercentage(value: Float): Int {
        if (!value.isFinite()) return 0
        val bd = BigDecimal(value.toString()).multiply(BigDecimal("100"))
        return bd.setScale(0, RoundingMode.HALF_UP)
            .max(BigDecimal(Int.MIN_VALUE))
            .min(BigDecimal(Int.MAX_VALUE))
            .toInt()
    }

    private fun pollenWholePercentageOf(count: Int, total: Int): Int {
        if (total <= 0) return 0
        return BigDecimal(count).multiply(BigDecimal("100")).divide(BigDecimal(total), 0, RoundingMode.HALF_UP).toInt()
    }
}
