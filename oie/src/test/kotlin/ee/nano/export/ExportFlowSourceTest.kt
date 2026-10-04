package ee.nano.export

import ee.nano.testsupport.repoFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExportFlowSourceTest {

    @Test
    fun `analysis export screen uses setup sheet document save and fileprovider share`() {
        val screen = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisDataScreen.kt").readText()

        assertTrue(screen.contains("ExportSetupSheet("))
        assertTrue(screen.contains("ActivityResultContracts.CreateDocument(\"text/csv\")"))
        assertTrue(screen.contains("CsvExportEvent.Save"))
        assertTrue(screen.contains("CsvExportEvent.Share"))
        assertTrue(screen.contains("CsvExportEvent.Failed"))
        assertTrue(screen.contains("FileProvider.getUriForFile"))
        assertTrue(screen.contains("Intent.ACTION_SEND"))
        assertTrue(screen.contains("analysis.export_save_success"))
        assertTrue(screen.contains("analysis.export_save_cancelled"))
        assertTrue(screen.contains("analysis.export_save_failed"))
        assertTrue(screen.contains("analysis.export_share_failed"))
    }

    @Test
    fun `analysis viewmodel delegates csv generation to export use case`() {
        val viewModel = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisDataViewModel.kt").readText()
        val personBlocks = sourceFile("src/main/kotlin/ee/nano/domain/usecase/BuildPersonExportBlockUseCase.kt").readText()

        assertTrue(viewModel.contains("private val exportCsvUseCase: ExportCsvUseCase"))
        assertFalse(viewModel.contains("ExportCsvUseCase()"))
        assertTrue(viewModel.contains("buildPersonExportBlock(key, state.startDate, state.endDate, monitoredSymptomIds, lang)"))
        assertTrue(personBlocks.contains("PersonExportBlock"))
        assertTrue(personBlocks.contains("MedicationTakenFact"))
        assertTrue(viewModel.contains("CsvExportAction.SAVE"))
        assertTrue(viewModel.contains("CsvExportAction.SHARE"))
        assertTrue(personBlocks.contains("getMedicationTakenLogsInRange"))
    }

    private fun sourceFile(relative: String): File = repoFile("oie/$relative")
}
