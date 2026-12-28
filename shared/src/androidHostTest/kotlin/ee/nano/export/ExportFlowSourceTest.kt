package ee.nano.export

import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExportFlowSourceTest {

    @Test
    fun `analysis export screen uses setup sheet document save and fileprovider share`() {
        val screen = sourceFile("commonMain/kotlin/ee/nano/ui/analysis/AnalysisDataScreen.kt").readText()
        val androidPlatform = sourceFile("androidMain/kotlin/ee/nano/ui/analysis/CsvExportPlatform.android.kt").readText()

        assertTrue(screen.contains("ExportSetupSheet("))
        assertTrue(androidPlatform.contains("ActivityResultContracts.CreateDocument(\"text/csv\")"))
        assertTrue(screen.contains("CsvExportEvent.Save"))
        assertTrue(screen.contains("CsvExportEvent.Share"))
        assertTrue(screen.contains("CsvExportEvent.Failed"))
        assertTrue(screen.contains("CsvExportEvent.ShareFailed"))
        assertTrue(screen.contains("event.contentUri"))
        assertTrue(screen.contains("rememberCsvExportPlatform"))
        assertTrue(androidPlatform.contains("Intent.ACTION_SEND"))
        assertTrue(screen.contains("analysis.export_save_success"))
        assertTrue(screen.contains("analysis.export_save_cancelled"))
        assertTrue(screen.contains("analysis.export_save_failed"))
        assertTrue(screen.contains("analysis.export_share_failed"))
        assertTrue(screen.contains("viewModel.settleSave(destination, outcome)"))
        assertTrue(screen.contains("viewModel.exportFileName(uiState.startDate, uiState.endDate, exportKeys, lang)"))
        assertTrue(screen.contains("viewModel.exportCsv(SAVE, lang, exportKeys)"))
        assertTrue(screen.contains("viewModel.exportCsv(SHARE, lang, exportKeys)"))
    }

    @Test
    fun `the export screen leaves every file write to the writer the view model calls`() {
        val screenFiles = listOf(
            "commonMain/kotlin/ee/nano/ui/analysis/AnalysisDataScreen.kt",
            "androidMain/kotlin/ee/nano/ui/analysis/CsvExportPlatform.android.kt",
            "iosMain/kotlin/ee/nano/ui/analysis/CsvExportPlatform.ios.kt",
            "iosMain/kotlin/ee/nano/ui/analysis/IosShareSheet.kt",
        )
        val writer = sourceFile("commonMain/kotlin/ee/nano/data/repository/CsvFileWriterImpl.kt").readText() +
            "\n" + sourceFile("androidMain/kotlin/ee/nano/data/repository/AndroidCsvFilePlatform.kt").readText()

        for (path in screenFiles) {
            val screen = kotlinWithoutComments(sourceFile(path).readText())
            val name = path.substringAfterLast('/')
            for (call in listOf(
                "writeText",
                "writeBytes",
                "openOutputStream",
                "outputStream",
                "FileOutputStream",
                "contentResolver",
                "deleteDocument",
                "FileProvider",
                "java.io",
                "Dispatchers"
            )) {
                assertFalse("$name still calls $call", screen.contains(call))
            }
            assertFalse("$name still builds a File", Regex("""\bFile\s*\(""").containsMatchIn(screen))
        }
        assertTrue(writer.contains("FileProvider.getUriForFile"))
    }

    @Test
    fun `ios hands both share and save to an anchored share sheet`() {
        val iosPlatform = kotlinWithoutComments(sourceFile("iosMain/kotlin/ee/nano/ui/analysis/CsvExportPlatform.ios.kt").readText())
        val sheet = kotlinWithoutComments(sourceFile("iosMain/kotlin/ee/nano/ui/analysis/IosShareSheet.kt").readText())

        assertTrue(sheet.contains("UIActivityViewController(activityItems = "))
        assertTrue(sheet.contains("anchor(it, presenter.view)"))
        assertTrue(sheet.contains("popover.sourceView = view"))
        assertTrue(sheet.contains("popover.sourceRect = bottomCentre(view)"))
        assertTrue(sheet.contains("it.delegate = repositioning"))
        assertTrue(sheet.contains("repositioning.retainedBySheet()"))
        assertTrue(sheet.contains("willRepositionPopoverToRect: CPointer<CGRect>?"))
        assertTrue(sheet.contains("IosShareSheet.bottomCentre(view).useContents"))
        assertTrue(iosPlatform.contains("IosShareSheet.present(host, contentUri, subject)"))
        assertTrue(iosPlatform.contains("IosShareSheet.present(host, documentUri, subject = null)"))
        assertTrue(iosPlatform.contains("saveOutcomeOf(finish)"))
    }

    @Test
    fun `analysis viewmodel delegates csv generation to export use case`() {
        val viewModel = sourceFile("commonMain/kotlin/ee/nano/ui/analysis/AnalysisDataViewModel.kt").readText()
        val personBlocks = sourceFile("commonMain/kotlin/ee/nano/domain/usecase/BuildPersonExportBlockUseCase.kt").readText()
        val personRecords = sourceFile("commonMain/kotlin/ee/nano/domain/usecase/PersonRecords.kt").readText()
        val recordsReader = sourceFile("commonMain/kotlin/ee/nano/domain/usecase/PersonRecordsReader.kt").readText()

        assertTrue(viewModel.contains("private val exportCsvUseCase: ExportCsvUseCase"))
        assertFalse(viewModel.contains("ExportCsvUseCase()"))
        assertTrue(viewModel.contains("buildPersonExportBlock(key, state.startDate, state.endDate, monitoredSymptomIds, lang)"))
        assertTrue(personBlocks.contains("PersonExportBlock"))
        assertTrue(personBlocks.contains("toExportBlock("))
        assertTrue(personRecords.contains("MedicationTakenFact"))
        assertTrue(viewModel.contains("CsvExportAction.SAVE"))
        assertTrue(viewModel.contains("CsvExportAction.SHARE"))
        assertTrue(recordsReader.contains("getMedicationTakenLogsInRange"))
    }

    private fun sourceFile(relative: String): File = repoFile("shared/src/$relative")
}
