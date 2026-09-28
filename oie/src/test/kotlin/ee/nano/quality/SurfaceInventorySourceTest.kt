package ee.nano.quality

import ee.nano.testsupport.repoFile
import org.junit.Assert.assertTrue
import org.junit.Test

class SurfaceInventorySourceTest {

    @Test
    fun `every inventoried surface still has its production entry point`() {
        val productionSurfaceContracts = listOf(
            Triple("screen setup", "src/main/kotlin/ee/nano/ui/settings/SetupScreen.kt", "fun SetupScreen("),
            Triple("screen oie", "src/main/kotlin/ee/nano/ui/oie/OieSectionContent.kt", "fun OieSectionContent("),
            Triple("screen forecast", "src/main/kotlin/ee/nano/ui/forecast/OieForecastSectionContent.kt", "fun OieForecastSectionContent("),
            Triple("screen diary symptom", "src/main/kotlin/ee/nano/ui/diary/SymptomMarkCalendar.kt", "fun SymptomMarkCalendar("),
            Triple("screen diary allergy", "src/main/kotlin/ee/nano/ui/diary/CalendarSectionView.kt", "DiarySubTab.ALLERGY"),
            Triple("screen diary medication", "src/main/kotlin/ee/nano/ui/diary/MedicationListSection.kt", "fun MedicationListSection("),
            Triple("screen diary catalog", "src/main/kotlin/ee/nano/ui/diary/CatalogTabContent.kt", "fun MedicationCatalogSection("),
            Triple("screen analysis patterns", "src/main/kotlin/ee/nano/ui/analysis/CorrelationContent.kt", "fun CorrelationContent("),
            Triple("screen analysis table", "src/main/kotlin/ee/nano/ui/analysis/AnalysisTableView.kt", "fun AnalysisDataTable("),
            Triple("screen analysis trends", "src/main/kotlin/ee/nano/ui/analysis/AnalysisDataScreen.kt", "fun AnalysisDataContent("),
            Triple("screen settings", "src/main/kotlin/ee/nano/ui/settings/SettingsSectionContent.kt", "fun SettingsSectionContent("),
            Triple("overlay medication log", "src/main/kotlin/ee/nano/ui/diary/MedicationTakenLogManagementOverlay.kt", "fun MedicationTakenLogManagementOverlay("),
            Triple("sheet diary entry", "src/main/kotlin/ee/nano/ui/diary/DiaryEntrySheet.kt", "fun DiaryEntrySheet("),
            Triple("sheet medication day", "src/main/kotlin/ee/nano/ui/diary/MedicationDayBottomSheet.kt", "fun MedicationDayBottomSheet("),
            Triple("sheet medication picker", "src/main/kotlin/ee/nano/ui/diary/MedicationPickerSheet.kt", "fun MedicationPickerSheet("),
            Triple("sheet daily summary", "src/main/kotlin/ee/nano/ui/analysis/components/DailySummaryBottomSheet.kt", "fun DailySummaryBottomSheet("),
            Triple("sheet export", "src/main/kotlin/ee/nano/ui/analysis/ExportSheet.kt", "fun ExportSetupSheet("),
            Triple("dialog symptom note", "src/main/kotlin/ee/nano/ui/diary/SymptomMarkNoteDialog.kt", "fun SymptomMarkNoteDialog("),
            Triple("dialog quick mark", "src/main/kotlin/ee/nano/ui/diary/QuickMarkPicker.kt", "fun QuickMarkPicker("),
            Triple("dialog custom quick mark", "src/main/kotlin/ee/nano/ui/diary/QuickMarkPicker.kt", "fun CustomIconDialog("),
            Triple("dialog custom medication", "src/main/kotlin/ee/nano/ui/diary/AddCustomMedicationDialog.kt", "fun AddCustomMedicationDialog("),
            Triple("dialog date", "src/main/kotlin/ee/nano/ui/common/DatePickerUtils.kt", "fun DateInputDialog("),
            Triple("dialog month year", "src/main/kotlin/ee/nano/ui/common/DatePickerUtils.kt", "fun MonthYearPickerDialog("),
            Triple("dialog catalog medication", "src/main/kotlin/ee/nano/ui/diary/CatalogTabContent.kt", "fun MedicationCatalogEditDialog("),
            Triple("dialog catalog symptom", "src/main/kotlin/ee/nano/ui/diary/CatalogTabContent.kt", "fun SymptomCatalogEditDialog("),
            Triple("dialog system message", "src/main/kotlin/ee/nano/ui/navigation/AppShell.kt", "systemMessages.firstOrNull { it.type in ee.nano.sync.DIALOG_MESSAGE_TYPES }"),
            Triple("menu language", "src/main/kotlin/ee/nano/ui/common/LanguageSwitcher.kt", "fun LanguageSwitcher("),
            Triple("menu person", "src/main/kotlin/ee/nano/ui/common/SharedContextExpandedControls.kt", "fun SharedContextExpandedControls("),
            Triple("menu indicator", "src/main/kotlin/ee/nano/ui/analysis/AnalysisDataScreen.kt", "fun IndicatorSelector(")
        )

        productionSurfaceContracts.forEach { (id, path, entryPoint) ->
            assertTrue(
                "Production entry point for $id is missing: '$entryPoint' in $path",
                repoFile("oie/$path").readText().contains(entryPoint)
            )
        }
    }
}
