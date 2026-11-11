package ee.nano.ui.analysis

import ee.nano.testsupport.kotlinWithoutCommentsAndLiterals
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AnalysisSubtabRestorationSourceTest {

    @Test
    fun `trends and table subtabs force their established view modes`() {
        val section = sourceFile(
            "src/main/kotlin/ee/nano/ui/analysis/CorrelationSectionContent.kt"
        ).readText()

        val trendsBranch = section.substringAfter("2 -> {").substringBefore("}")
        val tableBranch = section.substringAfter("1 -> {").substringBefore("2 -> {")

        assertTrue(trendsBranch.contains("viewMode = AnalysisViewMode.GRAPH"))
        assertFalse(trendsBranch.contains("viewMode = AnalysisViewMode.TABLE"))
        assertTrue(tableBranch.contains("viewMode = AnalysisViewMode.TABLE"))
        assertFalse(tableBranch.contains("viewMode = AnalysisViewMode.GRAPH"))
    }

    @Test
    fun `analysis data content retains the full graph table controls and export`() {
        val screen = sourceFile(
            "src/main/kotlin/ee/nano/ui/analysis/AnalysisDataScreen.kt"
        ).readText()

        assertTrue(screen.contains("MonitoredSymptomSelector("))
        assertTrue(screen.contains("IndicatorSelector("))
        assertTrue(screen.contains("viewMode == AnalysisViewMode.GRAPH"))
        assertTrue(screen.contains("AnalysisLineChart("))
        assertTrue(screen.contains("else -> AnalysisDataTable("))
        assertTrue(screen.contains("showZoomControls = viewMode == AnalysisViewMode.GRAPH"))
        assertTrue(screen.contains("ActionBar("))
        assertTrue(screen.contains("ExportSetupSheet("))

        val tableSource = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisTableView.kt").readText()
        assertTrue(tableSource.contains("horizontalScroll(hScrollState)"))
    }

    @Test
    fun `analysis data content does not compose timeline or daily summary interactions`() {
        val screen = sourceFile(
            "src/main/kotlin/ee/nano/ui/analysis/AnalysisDataScreen.kt"
        ).readText()

        assertFalse(screen.contains("EffectivenessTimeline"))
        assertFalse(screen.contains("DailySummaryBottomSheet"))
        assertFalse(screen.contains("metroViewModel"))
        assertFalse(screen.contains("DailyEffectiveness"))
        assertFalse(screen.contains("onDayClick"))

        val table = TABLE_FILES.joinToString("\n") { kotlinWithoutCommentsAndLiterals(sourceFile(it).readText()) }
        assertTrue(table.contains("fun AnalysisDataTable("))
        assertEquals(emptyList<String>(), TAP_HANDLER.findAll(table).map { it.value }.toList())
        val tableCall = callArguments(kotlinWithoutCommentsAndLiterals(screen), "AnalysisDataTable(")
        assertEquals(emptyList<String>(), TAP_HANDLER.findAll(tableCall).map { it.value }.toList())
    }

    private fun callArguments(code: String, opening: String): String {
        val start = code.indexOf(opening)
        assertTrue("no call $opening", start >= 0)
        var depth = 0
        for (i in start + opening.length - 1 until code.length) {
            when (code[i]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return code.substring(start + opening.length, i)
            }
        }
        error("unclosed call $opening")
    }

    private fun sourceFile(relativePath: String): File =
        repoFile("shared/" + relativePath.replaceFirst("src/main/kotlin/", "src/commonMain/kotlin/"))

    private companion object {
        val TAP_HANDLER = Regex(
            """\b(?:clickable|combinedClickable|selectable|toggleable|triStateToggleable|pointerInput|draggable|""" +
                """onClick|onLongClick|onDoubleClick|onCheckedChange|onValueChange)\b"""
        )

        val TABLE_FILES = listOf(
            "src/main/kotlin/ee/nano/ui/analysis/AnalysisTableView.kt",
            "src/main/kotlin/ee/nano/ui/analysis/TableFeelingCell.kt",
        )
    }
}
