package ee.nano.util

import kotlin.math.abs

private const val ZERO = "0"
private const val ONE = "1"
private const val HALF = '5'

internal fun Float.toPlainDecimalHalfUp(scale: Int): String {
    if (!isFinite()) throw NumberFormatException("Not a finite number: $this")
    return shortestDecimal().setScaleHalfUp(scale).toPlainString()
}

private fun Float.shortestDecimal(): DecimalText {
    val widened = DecimalText.parse(toDouble().toString())
    if (widened.unscaled == ZERO) return widened
    val integerDigits = widened.unscaled.length - widened.scale
    return (2..FLOAT_MAX_DIGITS).firstNotNullOfOrNull { significant ->
        val nearest = widened.setScaleHalfEven(significant - integerDigits)
        listOf(nearest, nearest.nextAwayFromZero()).firstOrNull { it.toPlainString().toFloat() == this }
    } ?: widened
}

private const val FLOAT_MAX_DIGITS = 9

fun fixedDecimal(value: Double, scale: Int): String {
    if (!value.isFinite()) return value.toString()
    return DecimalText.parse(value.toString()).setScaleHalfUp(scale).toPlainString()
}

fun fixedDecimal(value: Float, scale: Int): String = fixedDecimal(value.toDouble(), scale)

fun formatTemplate(template: String, vararg arguments: Any?): String {
    var next = 0
    return Regex("%(?:(\\d+)\\$)?[sd]").replace(template) { match ->
        val position = match.groupValues[1]
        val index = if (position.isEmpty()) next++ else position.toInt() - 1
        arguments.getOrNull(index)?.toString().orEmpty()
    }
}

internal fun Float.toWholeNumberHalfUp(): String {
    if (!isFinite()) return toString()
    val text = toDouble().toString()
    val magnitude = DecimalText.parse(text).setScaleHalfUp(0).copy(negative = false).toPlainString()
    return if (text.startsWith('-')) "-$magnitude" else magnitude
}

internal fun Float.toNumberFormatText(maxFractionDigits: Int, decimalSeparator: Char, minusSign: String): String {
    if (isNaN()) return "NaN"
    val negative = this < 0f || (this == 0f && 1f / this < 0f)
    val sign = if (negative) minusSign else ""
    if (isInfinite()) return "$sign∞"
    val magnitude = abs(this)
    if (magnitude >= TWO_POW_54) return sign + jdkWholeDigits(magnitude)
    val rounded = DecimalText.parse(magnitude.toDouble().toString()).setScaleHalfEven(maxFractionDigits)
    val plain = rounded.toPlainString()
    val text = if ('.' in plain) plain.trimEnd('0').removeSuffix(".") else plain
    return sign + text.replace('.', decimalSeparator)
}

private const val TWO_POW_54 = 18014398509481984f

private val INSIGNIFICANT_DIGITS = intArrayOf(0, 0, 0, 0, 1, 1, 1, 2, 2)

private val N_5_BITS = intArrayOf(0, 3, 5, 7, 10, 12, 14, 17, 19, 21, 24, 26, 28, 31, 33, 35, 38, 40, 42, 45, 47, 49, 52, 54, 56, 59, 61)

private val LONG_5_POW = LongArray(27).also { powers ->
    powers[0] = 1L
    for (i in 1 until 27) powers[i] = powers[i - 1] * 5
}

private fun jdkWholeDigits(value: Float): String {
    val bits = value.toRawBits()
    val binExp = ((bits ushr 23) and 0xFF) - 127
    if (binExp <= 62) {
        val whole = value.toLong()
        val insignificant = INSIGNIFICANT_DIGITS.getOrElse(binExp - 54) { 0 }
        if (insignificant == 0) return whole.toString()
        var pow10 = 1L
        repeat(insignificant) { pow10 *= 10 }
        val kept = whole / pow10 + if (whole % pow10 >= pow10 / 2) 1 else 0
        return kept.toString() + "0".repeat(insignificant)
    }
    val mantissa = ((bits and 0x7FFFFF) or 0x800000).toLong()
    val tailZeros = mantissa.countTrailingZeroBits()
    val nFractBits = 24 - tailZeros
    val estimate = estimateDecExp(bits, binExp)
    var b2 = binExp - (nFractBits - 1)
    var s2 = estimate
    var m2 = binExp - 53
    val common = minOf(b2, s2)
    b2 -= common
    s2 -= common
    m2 -= common
    if (nFractBits == 1) m2 -= 1
    if (m2 < 0) {
        b2 -= m2
        s2 -= m2
        m2 = 0
    }
    val bBits = nFractBits + b2
    val tenSBits = s2 + 1 + if (estimate + 1 < N_5_BITS.size) N_5_BITS[estimate + 1] else (estimate + 1) * 3
    return if (bBits < 64 && tenSBits < 64) {
        longDtoaDigits(mantissa ushr tailZeros, b2, estimate, s2, m2)
    } else {
        exactDtoaDigits(mantissa, binExp, nFractBits == 1)
    }
}

private fun estimateDecExp(bits: Int, binExp: Int): Int {
    val d2 = Double.fromBits((1023L shl 52) or ((bits and 0x7FFFFF).toLong() shl 29))
    val d = (d2 - 1.5) * 0.289529654 + 0.176091259 + binExp.toDouble() * 0.301029995663981
    return d.toInt()
}

private fun longDtoaDigits(fractBits: Long, b2: Int, estimate: Int, s2: Int, m2: Int): String {
    var decExp = estimate
    var b = fractBits shl b2
    val s = LONG_5_POW[estimate] shl s2
    var m = 1L shl m2
    val tens = s * 10L
    val digits = StringBuilder()
    var q = (b / s).toInt()
    b = 10L * (b % s)
    m *= 10L
    var low: Boolean
    var high = b + m > tens
    if (q == 0 && !high) decExp-- else digits.append('0' + q)
    low = false
    high = false
    while (!low && !high) {
        q = (b / s).toInt()
        b = 10 * (b % s)
        m *= 10
        if (m > 0L) {
            low = b < m
            high = b + m > tens
        } else {
            low = true
            high = true
        }
        digits.append('0' + q)
    }
    val lowDigitDifference = (b shl 1) - tens
    val roundUp = high && (!low || lowDigitDifference > 0L || (lowDigitDifference == 0L && (digits.last() - '0') % 2 == 1))
    return roundedWholeDigits(digits.toString(), roundUp, decExp + 1)
}

private fun exactDtoaDigits(mantissa: Long, binExp: Int, powerOfTwo: Boolean): String {
    val digits = wholeTimesPowerOfTwo(mantissa, binExp - 23)
    val halfUlp = wholeTimesPowerOfTwo(1L, binExp - 53 - if (powerOfTwo) 1 else 0)
    var count = 1
    var low = false
    var high = false
    while (!low && !high) {
        count++
        val rest = digits.substring(count).trimStart('0').ifEmpty { "0" }
        val unit = "1" + "0".repeat(digits.length - count)
        low = compareWhole(rest, halfUlp) < 0
        high = compareWhole(addWhole(rest, halfUlp), unit) >= 0
        if (high && low) {
            val difference = compareWhole(addWhole(rest, rest), unit)
            high = difference > 0 || (difference == 0 && (digits[count - 1] - '0') % 2 == 1)
        }
    }
    return roundedWholeDigits(digits.substring(0, count), high, digits.length)
}

private fun roundedWholeDigits(digits: String, roundUp: Boolean, wholeLength: Int): String {
    val rounded = if (roundUp) addWhole(digits, "1") else digits
    return rounded + "0".repeat(wholeLength - digits.length)
}

private fun wholeTimesPowerOfTwo(whole: Long, power: Int): String {
    var text = whole.toString()
    repeat(power) { text = addWhole(text, text) }
    return text
}

private fun addWhole(a: String, b: String): String {
    val out = StringBuilder()
    var carry = 0
    var i = a.length - 1
    var j = b.length - 1
    while (i >= 0 || j >= 0 || carry > 0) {
        val sum = (if (i >= 0) a[i--] - '0' else 0) + (if (j >= 0) b[j--] - '0' else 0) + carry
        out.append('0' + sum % 10)
        carry = sum / 10
    }
    return out.reverse().toString()
}

private fun compareWhole(a: String, b: String): Int =
    if (a.length != b.length) a.length.compareTo(b.length) else a.compareTo(b)

private data class DecimalText(val negative: Boolean, val unscaled: String, val scale: Int) {

    fun setScaleHalfUp(newScale: Int): DecimalText {
        val dropped = scale - newScale
        if (dropped <= 0) {
            return copy(unscaled = if (unscaled == ZERO) ZERO else unscaled + ZERO.repeat(-dropped), scale = newScale)
        }
        val kept = when {
            dropped > unscaled.length -> ZERO
            dropped == unscaled.length -> if (unscaled[0] >= HALF) ONE else ZERO
            else -> {
                val digits = unscaled.substring(0, unscaled.length - dropped)
                if (unscaled[unscaled.length - dropped] >= HALF) increment(digits) else digits
            }
        }
        return copy(unscaled = kept.trimStart('0').ifEmpty { ZERO }, scale = newScale)
    }

    fun setScaleHalfEven(newScale: Int): DecimalText {
        val dropped = scale - newScale
        if (dropped <= 0) return setScaleHalfUp(newScale)
        val keptDigits = if (dropped >= unscaled.length) ZERO else unscaled.substring(0, unscaled.length - dropped)
        val droppedDigits = if (dropped > unscaled.length) ZERO else unscaled.substring(unscaled.length - dropped)
        val first = droppedDigits[0]
        val exactHalf = first == HALF && droppedDigits.drop(1).all { it == '0' }
        val roundUp = first > HALF || (first == HALF && !exactHalf) || (exactHalf && (keptDigits.last() - '0') % 2 == 1)
        val kept = if (roundUp) increment(keptDigits) else keptDigits
        return copy(unscaled = kept.trimStart('0').ifEmpty { ZERO }, scale = newScale)
    }

    fun toPlainString(): String {
        val magnitude = when {
            unscaled == ZERO && scale <= 0 -> ZERO
            scale <= 0 -> unscaled + ZERO.repeat(-scale)
            else -> {
                val padded = unscaled.padStart(scale + 1, '0')
                val point = padded.length - scale
                padded.substring(0, point) + "." + padded.substring(point)
            }
        }
        return if (negative && unscaled != ZERO) "-$magnitude" else magnitude
    }

    fun nextAwayFromZero(): DecimalText = copy(unscaled = increment(unscaled))

    private fun increment(digits: String): String {
        val chars = digits.toCharArray()
        for (i in chars.indices.reversed()) {
            if (chars[i] == '9') {
                chars[i] = '0'
            } else {
                chars[i] = chars[i] + 1
                return chars.concatToString()
            }
        }
        return ONE + chars.concatToString()
    }

    companion object {
        fun parse(text: String): DecimalText {
            val negative = text.startsWith('-')
            val body = if (negative) text.substring(1) else text
            val exponentAt = body.indexOfFirst { it == 'E' || it == 'e' }
            val mantissa = if (exponentAt < 0) body else body.substring(0, exponentAt)
            val exponent = if (exponentAt < 0) 0 else body.substring(exponentAt + 1).toInt()
            val point = mantissa.indexOf('.')
            val digits = if (point < 0) mantissa else mantissa.removeRange(point, point + 1)
            val fractionDigits = if (point < 0) 0 else mantissa.length - point - 1
            require(digits.isNotEmpty() && digits.all { it in '0'..'9' }) { "Not a decimal number: $text" }
            return DecimalText(negative, digits.trimStart('0').ifEmpty { ZERO }, fractionDigits - exponent)
        }
    }
}
