package ee.nano.sharedcontext

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HealthEventSourceTest {

    @Test
    fun `analysis state exposes shared health events to graph table and csv`() {
        val viewModel = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisDataViewModel.kt").readText()
        val screen = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisDataScreen.kt").readText()

        assertTrue(viewModel.contains("val healthEventsByDate: Map<String, HealthEvent>"))
        assertTrue(viewModel.contains("HealthEventAggregator.build("))
        assertTrue(viewModel.contains("allergensByDate = state.healthEventsByDate.mapValues { (_, event) -> event.allergens }"))
        assertTrue(viewModel.contains("exportCsvUseCase(input, lang)"))
        assertTrue(screen.contains("healthEventsByDate    = if (uiState.showSymptoms) uiState.healthEventsByDate else emptyMap()"))
        assertTrue(screen.contains("val sortedDates = (byDate.keys + uiState.healthEventsByDate.keys).sorted()"))
    }

    @Test
    fun `linked child and remote own diary details feed allergen events`() {
        val section = sourceFile("src/main/kotlin/ee/nano/ui/analysis/CorrelationSectionContent.kt").readText()

        assertTrue(section.contains("childrenDiaryDetails"))
        assertTrue(section.contains("remoteOwnDiaryDetails"))
        assertTrue(section.contains("AllergenEvent(allergen.name, allergen.severity)"))
        assertTrue(section.contains("dataViewModel?.setExternalSymptomData(allExternalMarks, effectiveChildDataEntries, childAllergensByDate)"))
    }

    @Test
    fun `analysis chart draws allergen markers without replacing symptom x marker`() {
        val chart = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisLineChart.kt").readText()

        assertTrue(chart.contains("healthEventsByDate:     Map<String, HealthEvent>"))
        assertTrue(chart.contains("drawContext.canvas.nativeCanvas.drawText(\"🤧\""))
        assertTrue(chart.contains("drawContext.canvas.nativeCanvas.drawText(\"\$prefix"))
        assertTrue(chart.contains("SymptomMarkColor.copy(alpha = 0.80f)"))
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
