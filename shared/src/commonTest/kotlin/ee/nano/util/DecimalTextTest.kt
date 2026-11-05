package ee.nano.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DecimalTextTest {

    @Test
    fun `one decimal half up from the float's own text`() {
        val cases = listOf(
            0.1f to "0.1", 0.25f to "0.3", 0.35f to "0.4", 0.45f to "0.5", 0.55f to "0.6", 0.65f to "0.7", 0.85f to "0.9",
            0.04f to "0.0", 0.05f to "0.1", 0.049f to "0.0", 0.449f to "0.4", 0.499f to "0.5", 0.3f to "0.3", 0.15f to "0.2",
            0.75f to "0.8", 0.95f to "1.0", 9.95f to "10.0", 99.95f to "100.0", 123.456f to "123.5", 1234567.9f to "1234567.9",
            2.675f to "2.7", 1.005f to "1.0", 100f to "100.0", 999.5f to "999.5", 0.001f to "0.0", 0.0025f to "0.0", 1.0E-7f to "0.0",
            Float.MIN_VALUE to "0.0", 1.1754944E-38f to "0.0", 1.0E7f to "10000000.0", 1.5E10f to "15000000000.0",
            3.4028235E38f to "340282350000000000000000000000000000000.0",
            0.0f to "0.0", -0.0f to "0.0", -0.04f to "0.0", -0.25f to "-0.3", -0.05f to "-0.1", -0.95f to "-1.0", -1.5f to "-1.5",
            -3.4028235E38f to "-340282350000000000000000000000000000000.0"
        )
        cases.forEach { (value, expected) -> assertEquals(expected, value.toPlainDecimalHalfUp(1), value.toString()) }
    }

    @Test
    fun `other scales round the same way and a negative scale rounds to tens and thousands`() {
        val wholes = listOf(
            0.5f to "1", 0.505f to "1", 0.499f to "0", 1.5f to "2", 2.5f to "3", -2.5f to "-3", -1.5f to "-2", -0.5f to "-1",
            -0.25f to "0", 123.456f to "123", 1234567.9f to "1234568", 999.5f to "1000", 0.0f to "0", 1.0E-7f to "0"
        )
        wholes.forEach { (value, expected) -> assertEquals(expected, value.toPlainDecimalHalfUp(0), "$value at scale 0") }
        val hundredths = listOf(
            0.505f to "0.51", 0.509f to "0.51", 0.005f to "0.01", 0.004f to "0.00", 0.995f to "1.00", 2.675f to "2.68",
            1.005f to "1.01", 0.1f to "0.10", -0.04f to "-0.04", 1.0E-7f to "0.00", 1.5E10f to "15000000000.00", 359427.125f to "359427.12",
            1.5474251E26f to "154742510000000000000000000.00", 1.2379401E27f to "1237940100000000000000000000.00"
        )
        hundredths.forEach { (value, expected) -> assertEquals(expected, value.toPlainDecimalHalfUp(2), "$value at scale 2") }
        val thousandths = listOf(0.449f to "0.449", 0.1f to "0.100", 0.0025f to "0.003", 9.9999E-4f to "0.001", 0.0f to "0.000")
        thousandths.forEach { (value, expected) -> assertEquals(expected, value.toPlainDecimalHalfUp(3), "$value at scale 3") }
        val tens = listOf(534.29f to "530", 197.19f to "200", 6221.09f to "6220", 123456.7f to "123460", 999.5f to "1000", 0.3f to "0")
        tens.forEach { (value, expected) -> assertEquals(expected, value.toPlainDecimalHalfUp(-1), "$value at scale -1") }
        val thousands = listOf(534.29f to "1000", 197.19f to "0", 6221.09f to "6000", 123456.7f to "123000", 999.5f to "1000")
        thousands.forEach { (value, expected) -> assertEquals(expected, value.toPlainDecimalHalfUp(-3), "$value at scale -3") }
    }

    @Test
    fun `NaN and the infinities are not decimals`() {
        listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY).forEach { value ->
            assertFailsWith<NumberFormatException>(value.toString()) { value.toPlainDecimalHalfUp(1) }
        }
    }

    @Test
    fun `a whole number half up from the double's text as the Formatter wrote it`() {
        val cases = listOf(
            0.1f to "0", 0.5f to "1", 0.505f to "1", 0.499f to "0", 1.5f to "2", 2.5f to "3", 0.95f to "1", 9.95f to "10",
            99.95f to "100", 123.456f to "123", 1234567.9f to "1234568", 999.5f to "1000", 123456.7f to "123457",
            8388607.5f to "8388608", 4194304.5f to "4194305", 4194303.5f to "4194304",
            100f to "100", 1.0E7f to "10000000", 1.2345678E7f to "12345678", 1.6777218E7f to "16777218",
            1.23456792E8f to "123456792", 9.999999E7f to "99999992", 1.0E8f to "100000000", 1.5E10f to "15000000512",
            3.4028235E38f to "340282346638528860000000000000000000000",
            0.0f to "0", 1.0E-7f to "0", Float.MIN_VALUE to "0",
            -0.0f to "-0", -0.25f to "-0", -0.04f to "-0", -0.05f to "-0", -0.5f to "-1", -0.95f to "-1", -1.5f to "-2", -2.5f to "-3",
            -3.4028235E38f to "-340282346638528860000000000000000000000",
            Float.NaN to "NaN", Float.POSITIVE_INFINITY to "Infinity", Float.NEGATIVE_INFINITY to "-Infinity"
        )
        cases.forEach { (value, expected) -> assertEquals(expected, value.toWholeNumberHalfUp(), value.toString()) }
    }
}
