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
