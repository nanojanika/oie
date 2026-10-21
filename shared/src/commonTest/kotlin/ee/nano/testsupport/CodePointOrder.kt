package ee.nano.testsupport

internal fun compareCodePoints(a: String, b: String): Int {
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        val x = codePointAt(a, i)
        val y = codePointAt(b, j)
        if (x != y) return x.compareTo(y)
        i += if (x > SINGLE_UNIT_MAX) 2 else 1
        j += if (y > SINGLE_UNIT_MAX) 2 else 1
    }
    return (a.length - i).compareTo(b.length - j)
}

private fun codePointAt(text: String, index: Int): Int {
    val high = text[index]
    if (high.isHighSurrogate() && index + 1 < text.length) {
        val low = text[index + 1]
        if (low.isLowSurrogate()) return ((high.code - HIGH_SURROGATE_START) shl 10) + (low.code - LOW_SURROGATE_START) + SUPPLEMENTARY_START
    }
    return high.code
}

private const val SINGLE_UNIT_MAX = 0xFFFF
private const val HIGH_SURROGATE_START = 0xD800
private const val LOW_SURROGATE_START = 0xDC00
private const val SUPPLEMENTARY_START = 0x10000
