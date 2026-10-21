package ee.nano.data.remote

fun okHttpQueryEncode(value: String): String {
    val out = StringBuilder(value.length)
    var i = 0
    while (i < value.length) {
        val first = value[i]
        val paired = first.isHighSurrogate() && i + 1 < value.length && value[i + 1].isLowSurrogate()
        val codePoint = if (paired) {
            MIN_SUPPLEMENTARY_CODE_POINT + ((first.code - MIN_HIGH_SURROGATE) shl SURROGATE_PAYLOAD_BITS) + (value[i + 1].code - MIN_LOW_SURROGATE)
        } else {
            first.code
        }
        val width = if (paired) 2 else 1
        if (needsEncoding(codePoint)) percentEncode(codePoint, out) else out.append(value, i, i + width)
        i += width
    }
    return out.toString()
}

private const val QUERY_COMPONENT_ENCODE_SET = " !\"#\$&'(),/:;<=>?@[]\\^`{|}~"

private const val HEX_DIGITS = "0123456789ABCDEF"

private const val MIN_SUPPLEMENTARY_CODE_POINT = 0x10000
private const val MIN_HIGH_SURROGATE = 0xD800
private const val MIN_LOW_SURROGATE = 0xDC00
private const val MAX_SURROGATE = 0xDFFF
private const val SURROGATE_PAYLOAD_BITS = 10

private const val DELETE = 0x7F
private const val FIRST_NON_ASCII = 0x80
private const val FIRST_PRINTABLE = 0x20

private fun needsEncoding(codePoint: Int): Boolean =
    codePoint < FIRST_PRINTABLE ||
        codePoint == DELETE ||
        codePoint >= FIRST_NON_ASCII ||
        codePoint == '%'.code ||
        codePoint == '+'.code ||
        codePoint.toChar() in QUERY_COMPONENT_ENCODE_SET

private fun percentEncode(codePoint: Int, out: StringBuilder) {
    for (byte in utf8Bytes(codePoint)) {
        out.append('%').append(HEX_DIGITS[(byte shr 4) and 0xF]).append(HEX_DIGITS[byte and 0xF])
    }
}

@Suppress("MagicNumber")
private fun utf8Bytes(codePoint: Int): IntArray = when {
    codePoint < 0x80 -> intArrayOf(codePoint)
    codePoint < 0x800 -> intArrayOf(0xC0 or (codePoint shr 6), 0x80 or (codePoint and 0x3F))
    codePoint in MIN_HIGH_SURROGATE..MAX_SURROGATE -> intArrayOf('?'.code)
    codePoint < MIN_SUPPLEMENTARY_CODE_POINT -> intArrayOf(
        0xE0 or (codePoint shr 12),
        0x80 or ((codePoint shr 6) and 0x3F),
        0x80 or (codePoint and 0x3F)
    )
    else -> intArrayOf(
        0xF0 or (codePoint shr 18),
        0x80 or ((codePoint shr 12) and 0x3F),
        0x80 or ((codePoint shr 6) and 0x3F),
        0x80 or (codePoint and 0x3F)
    )
}
