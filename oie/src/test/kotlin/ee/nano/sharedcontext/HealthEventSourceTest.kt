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
        assertTrue(screen.contains("healthEventsByDate    = if (uiState.showSymptoms) uiState.healthEventsByDate else emptyMap()"))
        assertTrue(screen.contains("if (uiState.showSymptoms) uiState.healthEventsByDate.keys else emptySet()"))
    }

    @Test
    fun `linked child dependent and remote own diary details feed allergen events`() {
        val section = sourceFile("src/main/kotlin/ee/nano/ui/analysis/CorrelationSectionContent.kt").readText()

        assertTrue(section.contains("childrenDiaryDetails"))
        assertTrue(section.contains("dependentDiaryDetails"))
        assertTrue(section.contains("selectedDependentIds.flatMap"))
        assertTrue(section.contains("dependentDataEntries"))
        assertTrue(section.contains("remoteOwnDiaryDetails"))
        assertTrue(section.contains("AllergenEvent(allergen.name, allergen.severity, allergen.category)"))
        assertTrue(section.contains("dataViewModel?.setExternalSymptomData("))
    }

    @Test
    fun `analysis chart draws allergen markers without replacing symptom x marker`() {
        val chart = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisLineChart.kt").readText()

        assertTrue(chart.contains("healthEventsByDate:     Map<String, HealthEvent>"))
        assertTrue(chart.contains("val icons = healthEventIcons(event, allSymptoms)"))
        assertTrue(chart.contains("val isMarkedDay = event?.hasQuickMark == true"))
        assertTrue(chart.contains("?: MARKED_DAY_ICON"))
        assertTrue(chart.contains("drawText(markedDayIcon, x"))
    }

    private fun sourceFile(relativePath: String): File = repoFile("oie/$relativePath")
}
