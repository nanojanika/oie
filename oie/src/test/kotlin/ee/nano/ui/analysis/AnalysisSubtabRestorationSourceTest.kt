package ee.nano.ui.analysis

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

        assertTrue(trendsBranch.contains("forcedViewMode = AnalysisViewMode.GRAPH"))
        assertFalse(trendsBranch.contains("forcedViewMode = AnalysisViewMode.TABLE"))
        assertTrue(tableBranch.contains("forcedViewMode = AnalysisViewMode.TABLE"))
        assertFalse(tableBranch.contains("forcedViewMode = AnalysisViewMode.GRAPH"))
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
        assertFalse(screen.contains("koinViewModel"))
        assertFalse(screen.contains("DailyEffectiveness"))
        assertFalse(screen.contains("onDayClick"))

        val table = screen.substringAfter("private fun AnalysisDataTable")
        assertFalse(table.contains(".clickable"))
    }

    private fun sourceFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("oie/$relativePath")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("$relativePath not found from ${File(".").absolutePath}")
    }
}
