package ee.nano.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import ee.nano.domain.enum.PollenSeverity
import ee.nano.testsupport.contrastRatio
import ee.nano.testsupport.repoFile
import ee.nano.ui.analysis.components.timelineBadgeColors
import ee.nano.ui.analysis.components.unknownBadgeColors
import ee.nano.ui.diary.SymptomCalendarDefaults
import ee.nano.ui.settings.avatarOptionBorderColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeContrastTest {

    private val scheme = LightColors

    private val backdrops = mapOf("surface" to scheme.surface, "background" to scheme.background)

    @Test
    fun `the LOW timeline badge edge clears 3 to 1 on the card and the page`() {
        val border = timelineBadgeColors(PollenSeverity.LOW, scheme).border
            ?: error("LOW badge must have an edge")
        backdrops.forEach { (name, bg) -> assertAtLeast(3f, border, bg, "LOW edge on $name") }
    }

    @Test
    fun `NONE is the lightest timeline badge and has no edge`() {
        val none = timelineBadgeColors(PollenSeverity.NONE, scheme)
        assertNull(none.border)
        listOf(PollenSeverity.LOW, PollenSeverity.MODERATE, PollenSeverity.HIGH).forEach { level ->
            val fill = timelineBadgeColors(level, scheme).fill
            assertTrue("NONE must be lighter than $level", none.fill.luminance() > fill.luminance())
        }
    }

    @Test
    fun `the unknown badge stays apart from the NONE and LOW badges`() {
        val unknown = unknownBadgeColors(scheme)
        val low = timelineBadgeColors(PollenSeverity.LOW, scheme)
        val none = timelineBadgeColors(PollenSeverity.NONE, scheme)
        val edge = unknown.border ?: error("the unknown badge must have an edge")
        assertNotEquals("unknown and LOW edges must differ", low.border, edge)
        assertNotEquals("unknown and LOW fills must differ", low.fill, unknown.fill)
        assertNull("NONE has no edge, so the edged unknown badge reads differently", none.border)
        backdrops.forEach { (name, bg) -> assertAtLeast(3f, edge, bg, "unknown edge on $name") }
    }

    @Test
    fun `badge content colours stay readable on their fills`() {
        PollenSeverity.entries.forEach { level ->
            val c = timelineBadgeColors(level, scheme)
            assertAtLeast(4.5f, c.content, c.fill, "$level content")
        }
        unknownBadgeColors(scheme).let { assertAtLeast(4.5f, it.content, it.fill, "unknown content") }
    }

    @Test
    fun `an unselected avatar ring clears 3 to 1 on its fill and on the page`() {
        val ring = avatarOptionBorderColor(selected = false, scheme = scheme)
        assertEquals(scheme.outline, ring)
        (backdrops + ("surfaceVariant" to scheme.surfaceVariant)).forEach { (name, bg) ->
            assertAtLeast(3f, ring, bg, "unselected ring on $name")
        }
        assertEquals(scheme.primary, avatarOptionBorderColor(selected = true, scheme = scheme))
    }

    @Test
    fun `the marked-day colour clears 3 to 1 on its own cell and badge tints in both themes`() {
        val tints = mapOf(
            "calendar cell tint" to SymptomCalendarDefaults.ALPHA_MARK_BACKGROUND,
            "day card badge tint" to MarkedDayBadgeTintAlpha,
        )
        mapOf("light" to LightColors, "dark" to DarkColors).forEach { (theme, s) ->
            tints.forEach { (name, alpha) ->
                val bg = s.symptomMark.copy(alpha = alpha).compositeOver(s.surface)
                assertAtLeast(3f, s.symptomMark, bg, "mark on the $name ($theme)")
            }
        }
    }

    @Test
    fun `the marked-day colour is not one of the medication colours`() {
        listOf(LightColors, DarkColors).forEach { s ->
            (MedicationDistinctColors + MedicationBlue).forEach { med ->
                assertNotEquals(med, s.symptomMark)
            }
        }
    }

    @Test
    fun `the sheet container is the plain surface`() {
        assertEquals(scheme.surface, scheme.sheetContainer)
    }

    @Test
    fun `every ModalBottomSheet passes the shared sheet container`() {
        val roots = SHEET_SOURCE_ROOTS.map(::repoFile)
        val call = Regex("""\bModalBottomSheet\s*\(""")
        val comments = Regex("""/\*[\s\S]*?\*/|//[^\n]*""")
        val sheetColour = Regex("""containerColor\s*=\s*MaterialTheme\.colorScheme\.sheetContainer""")
        val offenders = mutableListOf<String>()
        var calls = 0
        roots.forEach { root ->
            root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
                val code = comments.replace(file.readText(), "")
                call.findAll(code).forEach { match ->
                    calls++
                    if (!sheetColour.containsMatchIn(argumentList(code, match.range.last))) {
                        offenders += file.relativeTo(root).invariantSeparatorsPath
                    }
                }
            }
        }
        assertTrue("No ModalBottomSheet call found under $roots", calls > 0)
        assertTrue("Pass containerColor = MaterialTheme.colorScheme.sheetContainer in:\n$offenders", offenders.isEmpty())
    }

    private fun argumentList(code: String, open: Int): String {
        var depth = 0
        for (i in open until code.length) {
            when (code[i]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return code.substring(open + 1, i)
            }
        }
        error("Unclosed argument list at offset $open")
    }

    @Test
    fun `the feeling badge digit reads at 4,5 to 1 on each of the five steps in both schemes`() {
        listOf(LightColors, DarkColors).forEach { scheme ->
            (1..SymptomFeelingColors.size).forEach { feeling ->
                assertAtLeast(
                    4.5f,
                    symptomFeelingTextColor(feeling),
                    symptomFeelingColor(feeling),
                    "${if (scheme.isDark) "dark" else "light"} feeling $feeling digit"
                )
            }
        }
    }

    private fun assertAtLeast(min: Float, fg: Color, bg: Color, what: String) {
        val ratio = contrastRatio(fg, bg)
        assertTrue("$what: ${"%.2f".format(ratio)}:1 is below $min:1", ratio >= min)
    }
}

private val SHEET_SOURCE_ROOTS = listOf(
    "shared/src/commonMain/kotlin",
    "shared/src/androidMain/kotlin",
    "shared/src/iosMain/kotlin",
    "androidApp/src/main/kotlin",
)
