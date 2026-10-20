package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoNoiseCommentSourceTest {

    private enum class Kind(val label: String) {
        END_MARKER("end-of-block marker"),
        DRAFT("changelog or draft note"),
        CODE("commented-out code"),
        LABEL("bare label"),
        TODO("TODO/FIXME without an issue reference")
    }

    private data class Finding(val line: Int, val kind: Kind, val text: String)

    private class LineComment(val line: Int, val text: String, val before: String) {
        val wholeLine get() = before.isBlank()
    }

    private class Comments(val lineComments: List<LineComment>, val blockLines: List<Pair<Int, String>>) {
        val lineCount get() = lineComments.size + blockLines.size
    }

    private fun commentsOf(code: String): Comments {
        val stripped = kotlinWithoutComments(code)
        val lineStarts = buildList {
            add(0)
            code.forEachIndexed { index, c -> if (c == '\n') add(index + 1) }
        }
        fun lineOf(index: Int) = lineStarts.binarySearch(index).let { if (it >= 0) it + 1 else -it - 1 }

        val lineComments = mutableListOf<LineComment>()
        val blockLines = mutableListOf<Pair<Int, String>>()
        var i = 0
        while (i < code.length) {
            val blanked = stripped[i] != code[i]
            when {
                blanked && code.startsWith("//", i) -> {
                    val end = code.indexOf('\n', i).let { if (it < 0) code.length else it }
                    val line = lineOf(i)
                    lineComments += LineComment(
                        line = line,
                        text = code.substring(i + 2, end).trimStart('/').trim(),
                        before = code.substring(lineStarts[line - 1], i)
                    )
                    i = end
                }
                blanked && code.startsWith("/*", i) -> {
                    var depth = 0
                    var j = i
                    while (j < code.length) {
                        if (code.startsWith("/*", j)) {
                            depth++
                            j += 2
                        } else if (code.startsWith("*/", j)) {
                            depth--
                            j += 2
                            if (depth == 0) break
                        } else {
                            j++
                        }
                    }
                    val first = lineOf(i)
                    code.substring(i, j).lines().forEachIndexed { k, text -> blockLines += (first + k) to text.trim() }
                    i = j
                }
                else -> i++
            }
        }
        return Comments(lineComments, blockLines)
    }

    private fun isLabel(text: String) =
        '─' !in text && (BARE_LABEL.matches(text) || ASCII_RULE_LABEL.matches(text))

    private fun isUnreferencedTodo(text: String) =
        TODO_OR_FIXME.containsMatchIn(text) && !ISSUE_ID.containsMatchIn(text)

    private fun findings(code: String): List<Finding> {
        val comments = commentsOf(code)
        val wholeLines = comments.lineComments.filter { it.wholeLine }.map { it.line }.toSet()
        val fromLineComments = comments.lineComments.mapNotNull { c ->
            val t = c.text
            val standalone = c.line - 1 !in wholeLines && c.line + 1 !in wholeLines
            val kind = when {
                END_MARKER.matches(t) || (!c.wholeLine && CLOSERS_ONLY.matches(c.before) && isLabel(t)) -> Kind.END_MARKER
                DRAFT_NOTE.containsMatchIn(t) || FOR_NOW.containsMatchIn(t) -> Kind.DRAFT
                c.wholeLine && COMMENTED_OUT_CODE.matches(t) -> Kind.CODE
                c.wholeLine && standalone && isLabel(t) -> Kind.LABEL
                isUnreferencedTodo(t) -> Kind.TODO
                else -> null
            }
            kind?.let { Finding(c.line, it, t) }
        }
        val fromBlocks = comments.blockLines
            .filter { (_, text) -> isUnreferencedTodo(text) }
            .map { (line, text) -> Finding(line, Kind.TODO, text) }
        return (fromLineComments + fromBlocks).sortedBy { it.line }
    }

    private val mainRoot = repoFile("pollen/src/main/kotlin")

    private fun mainFiles() = mainRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }.toList()

    @Test
    fun `main sources carry no mechanical noise comments`() {
        val report = mainFiles().flatMap { file ->
            val path = file.relativeTo(mainRoot).path
            findings(file.readText()).map { "$path:${it.line} ${it.kind.label}: ${it.text}" }
        }
        assertTrue(
            "Noise comments (rule 4): delete them, or rewrite as a why comment:\n" + report.joinToString("\n"),
            report.isEmpty()
        )
    }

    @Test
    fun `the scan is not vacuous`() {
        val files = mainFiles()
        val commentLines = files.sumOf { commentsOf(it.readText()).lineCount }
        assertTrue("Expected at least 200 main source files, read ${files.size}", files.size >= 200)
        assertTrue("Expected at least 1,000 comment lines, saw $commentLines", commentLines >= 1_000)
    }

    @Test
    fun `each kind is caught`() {
        val sample = """
            |fun f() {
            |    if (x) {
            |        y()
            |    } // end if
            |    z()
            |    } } // end of headerExpanded AnimatedVisibility
            |    })  // Header
            |
            |    // Added isLandscape to keys
            |    // NEW: chips
            |    // temp
            |    val a = 1 // draft: rename later
            |    val b = 2 // keep this for now
            |
            |    // val old = compute(x)
            |    // finalRatio = (overlapRatio * 1000) + overlapCount
            |    // ExportCsvUseCase(repository, diaryEntries)
            |    // if (x) {
            |    // }
            |
            |    // Symptom toggle chip
            |    g()
            |    // --- Calculate Allergy Impacts (New Overlap Logic) ---
            |    h()
            |    // TODO make this faster
            |    /** FIXME: wrong for leap years */
            |}
        """.trimMargin()
        val found = findings(sample)
        assertEquals(
            listOf(
                4 to Kind.END_MARKER, 6 to Kind.END_MARKER, 7 to Kind.END_MARKER,
                9 to Kind.DRAFT, 10 to Kind.DRAFT, 11 to Kind.DRAFT, 12 to Kind.DRAFT, 13 to Kind.DRAFT,
                15 to Kind.CODE, 16 to Kind.CODE, 17 to Kind.CODE, 18 to Kind.CODE, 19 to Kind.CODE,
                21 to Kind.LABEL, 23 to Kind.LABEL,
                25 to Kind.TODO, 26 to Kind.TODO
            ),
            found.map { it.line to it.kind }
        )
    }

    @Test
    fun `why comments, kdoc, markers, banners, referenced todos and urls are not flagged`() {
        val sample = """
            |/**
            | * The old value stays until the end of the sync, for now. Sample:
            | * ```
            | * val x = compute(y)
            | * }
            | * ```
            | */
            |fun f() {
            |    // The in-cell icon is a glyph, so it is sized in dp
            |    // when it has not changed since the last sync.
            |    a()
            |    // Skip rows Room keeps
            |    // for an auto-generated id (see #4).
            |    b()
            |    // preserved (E11): the original order of the sheet's callbacks
            |    c()
            |    // ── Section ──
            |    d()
            |    // TODO(#27): resolve paths through repoFile
            |    val url = "https://example.com//path" // the station feed
            |    /* FIXME #5: two passes */
            |    // Sizes
            |    // Sized in dp, not sp, so the glyph does not grow with the font scale.
            |    e()
            |}
        """.trimMargin()
        assertEquals(emptyList<Finding>(), findings(sample))
    }

    private companion object {
        val END_MARKER = Regex("""^(?i:end)\b(?:\s+(?i:of\s+)?[\w.]+){0,3}$""")

        val CLOSERS_ONLY = Regex("""^[\s})\]]+$""")

        val BARE_LABEL = Regex("""^[A-Za-z]+(?:-[A-Za-z]+)*(?: [A-Za-z]+(?:-[A-Za-z]+)*){0,2}$""")

        val ASCII_RULE_LABEL = Regex("""^(?:-{2,}|={2,}).*(?:-{2,}|={2,})$""")

        val DRAFT_NOTE = Regex("""^(?:Added\b|NEW\b|OLD\b|TEMP\b|(?i:temp|draft|old)(?:\s*[:(]|$))""")

        val FOR_NOW = Regex("""(?i)\bfor now\b""")

        val COMMENTED_OUT_CODE = Regex(
            """^(?:(?:val|var|fun|import|return|private|override|class|object)\s+\S.*|(?:if|when|for|while)\s*\(.*|""" +
                """[\w.]+\s*[-+*/]?=\s*\S.*|[\w.]+\(.*\)\s*[;,]?|[{}]|.*\{)$"""
        )

        val TODO_OR_FIXME = Regex("""\b(?:TODO|FIXME)\b""")

        val ISSUE_ID = Regex("""#\d+""")
    }
}
