package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WindowSizeLayoutSourceTest {

    @Test
    fun `no non-test source picks a layout by orientation or reads the window outside AdaptiveLayout`() {
        val root = repoFile("pollen/src")
        val sources = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { file -> file.relativeTo(root).path.substringBefore(File.separatorChar).let { it != "test" && it != "androidTest" } }
            .toList()
        assertTrue("Scanned only ${sources.size} files under $root", sources.size > 100)

        val offenders = sources.flatMap { file ->
            violations(file.name, file.readText()).map { "${file.relativeTo(root).path}:$it" }
        }

        assertTrue(
            "Use rememberIsCompactHeight(), rememberIsLargeWindow(), the width class or BoxWithConstraints: $offenders",
            offenders.isEmpty()
        )
    }

    @Test
    fun `the scan finds every forbidden form and honours the allow-lists`() {
        val source = """
            val a = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
            val b = config.screenWidthDp
            val c = rememberIsLandscape()
            // val d = config.screenHeightDp
            val e = rememberIsActualTablet()
            val f = rememberIsWiderThanTall()
            val g = currentWindowAdaptiveInfo().windowSizeClass
            val h = rememberIsCompactHeight()
            val i = config.smallestScreenWidthDp
            val isLandscape = true
            val j = LocalWindowInfo.current.containerSize
            val k = WindowMetricsCalculator.getOrCreate()
            val l = listState.layoutInfo.orientation
            val m = resources.configuration.orientation
            val n = window.isWiderThanTall
            val o = rememberAppWindow()
            val p = currentWindowAdaptiveInfoV2().windowSizeClass
        """.trimIndent()

        assertEquals(listOf(1, 1, 2, 3, 5, 6, 7, 9, 10, 11, 12, 14, 15, 16, 17), violations("Other.kt", source))
        assertEquals(listOf(1, 1, 2, 3, 5, 9, 10, 14), violations("AdaptiveLayout.kt", source))
        assertEquals(listOf(1, 1, 2, 3, 5, 7, 9, 10, 11, 12, 14, 17), violations("SymptomCalendarDefaults.kt", source))
        assertEquals(listOf(1, 1, 2, 3, 5, 7, 9, 10, 11, 12, 14, 16, 17), violations("AnalysisDataScreen.kt", source))
    }

    @Test
    fun `each calendar day cell reads the window once, through rememberCalendarCellLayout`() {
        DAY_CELL_FILES.forEach { name ->
            val code = kotlinWithoutComments(repoFile("pollen/src/main/kotlin/ee/nano/ui/diary/$name").readText())
            assertEquals("$name: rememberCalendarCellLayout() calls", 1, Regex("""\brememberCalendarCellLayout\(\)""").findAll(code).count())
            assertEquals("$name: other window reads", emptyList<String>(), windowHelpers.findAll(code).map { it.value }.toList())
        }
    }

    private fun violations(name: String, text: String): List<Int> {
        val code = kotlinWithoutComments(text)
        val rules = forbidden +
            (if (name == ADAPTIVE_LAYOUT) emptyList() else listOf(windowRead)) +
            (if (name in ASPECT_ALLOW_LIST) emptyList() else listOf(aspect)) +
            (if (name in APP_WINDOW_ALLOW_LIST) emptyList() else listOf(appWindowRead))
        return rules.flatMap { pattern -> pattern.findAll(code).map { lineOf(code, it.range.first) } }.sorted()
    }

    private fun lineOf(code: String, offset: Int): Int = code.substring(0, offset).count { it == '\n' } + 1

    private companion object {
        const val ADAPTIVE_LAYOUT = "AdaptiveLayout.kt"

        val ASPECT_ALLOW_LIST = setOf(ADAPTIVE_LAYOUT, "SymptomCalendarDefaults.kt", "AnalysisDataScreen.kt")

        val APP_WINDOW_ALLOW_LIST = setOf(ADAPTIVE_LAYOUT, "SymptomCalendarDefaults.kt")

        val DAY_CELL_FILES = listOf("CalendarDayCell.kt", "MedicationCalendarGrid.kt", "SymptomCalendarGrid.kt")

        val forbidden = listOf(
            Regex("""\b(?:LocalConfiguration\.current|[cC]onfig(?:uration)?)\.orientation\b"""),
            Regex("""\bORIENTATION_(?:LANDSCAPE|PORTRAIT)\b"""),
            Regex("""\b(?:smallestScreenWidthDp|screenWidthDp|screenHeightDp)\b"""),
            Regex("""\b(?:rememberIsLandscape|rememberIsActualTablet|isLandscape|isActualTablet)\b""")
        )
        val windowRead = Regex("""\b(?:currentWindowAdaptiveInfo(?:V2)?|currentWindowSize|currentWindowDpSize|LocalWindowInfo|WindowMetricsCalculator)\b""")
        val aspect = Regex("""\b(?:rememberIsWiderThanTall|isWiderThanTall)\b""")
        val appWindowRead = Regex("""\brememberAppWindow\b""")
        val windowHelpers = Regex("""\b(?:rememberWindowSizeClass|rememberIsCompactHeight|rememberIsLargeWindow|rememberIsWiderThanTall|rememberWindowHeight|rememberAppWindow)\b""")
    }
}
