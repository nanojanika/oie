package ee.nano.testsupport

internal fun kotlinWithoutComments(code: String): String {
    val out = StringBuilder(code.length)
    var i = 0
    fun blankUntil(end: Int) {
        while (i < end) {
            out.append(if (code[i] == '\n') '\n' else ' ')
            i++
        }
    }
    fun blockCommentEnd(start: Int): Int {
        var depth = 0
        var j = start
        while (j < code.length) {
            when {
                code.startsWith("/*", j) -> {
                    depth++
                    j += 2
                }
                code.startsWith("*/", j) -> {
                    depth--
                    j += 2
                    if (depth == 0) return j
                }
                else -> j++
            }
        }
        return code.length
    }
    while (i < code.length) {
        when {
            code.startsWith("\"\"\"", i) -> {
                val end = code.indexOf("\"\"\"", i + 3).let { if (it < 0) code.length else it + 3 }
                out.append(code, i, end)
                i = end
            }
            code[i] == '"' || code[i] == '\'' -> {
                val quote = code[i]
                var j = i + 1
                while (j < code.length && code[j] != quote && code[j] != '\n') j += if (code[j] == '\\') 2 else 1
                val end = minOf(j + 1, code.length)
                out.append(code, i, end)
                i = end
            }
            code.startsWith("//", i) -> blankUntil(code.indexOf('\n', i).let { if (it < 0) code.length else it })
            code.startsWith("/*", i) -> blankUntil(blockCommentEnd(i))
            else -> out.append(code[i++])
        }
    }
    return out.toString()
}

internal fun kotlinWithoutCommentsAndLiterals(src: String, keepTemplateCode: Boolean = false): String {
    val out = StringBuilder(src)
    fun blank(from: Int, to: Int) { for (k in from until minOf(to, out.length)) if (out[k] != '\n') out[k] = ' ' }

    lateinit var codeRef: (Int, Boolean) -> Int

    fun literal(quoteAt: Int, textStart: Int, raw: Boolean): Int {
        var dollars = 0
        while (quoteAt - dollars - 1 >= 0 && src[quoteAt - dollars - 1] == '$') dollars++
        val opener = if (dollars >= 2) "\$".repeat(dollars) + "{" else "\${"
        var j = textStart
        var literalStart = j
        while (j < src.length && !(if (raw) src.startsWith("\"\"\"", j) else src[j] == '"')) {
            when {
                !raw && src[j] == '\\' -> j += 2
                src.startsWith(opener, j) -> {
                    if (keepTemplateCode) blank(literalStart, j + opener.length)
                    j = codeRef(j + opener.length, true)
                    if (keepTemplateCode) literalStart = if (src.getOrNull(j - 1) == '}') j - 1 else j
                }
                else -> j++
            }
        }
        if (raw) while (j + 3 < src.length && src[j + 3] == '"') j++
        blank(literalStart, j)
        return j
    }

    fun code(startAt: Int, untilBrace: Boolean): Int {
        var i = startAt
        var depth = 0
        while (i < src.length) {
            val c = src[i]
            when {
                src.startsWith("//", i) -> {
                    val end = src.indexOf('\n', i).let { if (it < 0) src.length else it }
                    blank(i, end)
                    i = end
                }
                src.startsWith("/*", i) -> {
                    val end = src.indexOf("*/", i + 2).let { if (it < 0) src.length else it + 2 }
                    blank(i, end)
                    i = end
                }
                src.startsWith("\"\"\"", i) -> i = literal(i, i + 3, raw = true) + 3
                c == '"' -> i = literal(i, i + 1, raw = false) + 1
                c == '\'' -> {
                    val end = src.indexOf('\'', if (src.getOrNull(i + 1) == '\\') i + 3 else i + 2)
                    if (end > 0 && end - i <= 8) {
                        blank(i + 1, end)
                        i = end + 1
                    } else {
                        i++
                    }
                }
                c == '`' -> {
                    val end = src.indexOf('`', i + 1)
                    if (end > 0 && src.substring(i + 1, end).none { it == '\n' }) {
                        blank(i + 1, end)
                        i = end + 1
                    } else {
                        i++
                    }
                }
                untilBrace && c == '{' -> {
                    depth++
                    i++
                }
                untilBrace && c == '}' -> {
                    if (depth == 0) return i + 1
                    depth--
                    i++
                }
                else -> i++
            }
        }
        return i
    }
    codeRef = ::code
    code(0, false)
    return out.toString()
}
