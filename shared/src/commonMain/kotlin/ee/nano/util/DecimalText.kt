package ee.nano.util

private const val ZERO = "0"
private const val ONE = "1"
private const val HALF = '5'

internal fun Float.toPlainDecimalHalfUp(scale: Int): String {
    if (!isFinite()) throw NumberFormatException("Not a finite number: $this")
    return DecimalText.parse(toString()).setScaleHalfUp(scale).toPlainString()
}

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
