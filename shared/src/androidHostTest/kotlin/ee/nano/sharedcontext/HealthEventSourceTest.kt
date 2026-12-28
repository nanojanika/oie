package ee.nano.sharedcontext

import ee.nano.testsupport.repoFile
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HealthEventSourceTest {

    @Test
    fun `analysis state exposes shared health events to graph table and csv`() {
        val viewModel = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisDataViewModel.kt").readText()
        val loader = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisDataLoader.kt").readText()
        val screen = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisDataScreen.kt").readText()

        assertTrue(viewModel.contains("val healthEventsByDate: Map<String, HealthEvent>"))
        assertTrue(loader.contains("HealthEventAggregator.build("))
        assertTrue(loader.contains("allergensByDate ="))
        assertTrue(viewModel.contains("exportCsvUseCase(input, lang)"))
        assertTrue(screen.contains("healthEventsByDate = if (uiState.showSymptoms) uiState.healthEventsByDate else emptyMap()"))
        assertTrue(screen.contains("if (uiState.showSymptoms) uiState.healthEventsByDate.keys else emptySet()"))
    }

    @Test
    fun `linked child and remote own diary details feed allergen events`() {
        val feed = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisScreenState.kt").readText()
        val viewModel = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisDataViewModel.kt").readText()

        assertTrue(feed.contains("childrenDiaryDetails"))
        assertTrue(feed.contains("remoteOwnDiaryDetails"))
        assertTrue(feed.contains("AllergenEvent(allergen.name, allergen.severity, allergen.category)"))
        assertTrue(viewModel.contains("setExternalSymptomData("))
        assertTrue(viewModel.replace(Regex("""\s+"""), " ").contains("data.externalMarks, data.externalEntries, data.childAllergensByDate"))
    }

    @Test
    fun `analysis chart draws allergen markers without replacing symptom x marker`() {
        val chart = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisLineChart.kt").readText()

        assertTrue(chart.contains("healthEventsByDate: Map<String, HealthEvent>"))
        assertTrue(chart.contains("val icons = healthEventIcons(event, allSymptoms)"))
        assertTrue(chart.contains("val isMarkedDay = event?.hasMarkedDay == true"))
        assertTrue(chart.contains("?: MARKED_DAY_ICON"))
        assertTrue(chart.contains("drawChartText(drawContext.canvas, markedDayIcon, x"))
    }

    private fun sourceFile(relativePath: String): File =
        repoFile("shared/src/commonMain/kotlin/" + relativePath.removePrefix("src/main/kotlin/"))
}
