package ee.nano.quality

import ee.nano.testsupport.repoFile
import org.junit.Assert.assertTrue
import org.junit.Test

class SurfaceInventorySourceTest {

    @Test
    fun `every inventoried surface still has its production entry point`() {
        val productionSurfaceContracts = listOf(
            Triple("screen setup", "src/commonMain/kotlin/ee/nano/ui/settings/SetupScreen.kt", "fun SetupScreen("),
            Triple("screen pollen", "src/commonMain/kotlin/ee/nano/ui/pollen/PollenSectionContent.kt", "fun PollenRoute("),
            Triple("screen forecast", "src/commonMain/kotlin/ee/nano/ui/forecast/PollenForecastSectionContent.kt", "fun ForecastRoute("),
            Triple("screen diary symptom", "src/commonMain/kotlin/ee/nano/ui/diary/SymptomMarkCalendar.kt", "fun SymptomMarkCalendar("),
            Triple("screen diary allergy", "src/commonMain/kotlin/ee/nano/ui/diary/CalendarSectionView.kt", "DiarySubTab.ALLERGY"),
            Triple("screen diary medication", "src/commonMain/kotlin/ee/nano/ui/diary/MedicationListSection.kt", "fun MedicationListSection("),
            Triple("screen diary unified", "src/commonMain/kotlin/ee/nano/ui/diary/UnifiedDiaryCalendar.kt", "fun UnifiedDiaryCalendar("),
            Triple("screen diary catalog", "src/commonMain/kotlin/ee/nano/ui/diary/CatalogTabContent.kt", "fun MedicationCatalogSection("),
            Triple("screen analysis patterns", "src/commonMain/kotlin/ee/nano/ui/analysis/CorrelationContent.kt", "fun CorrelationContent("),
            Triple("screen analysis table", "src/commonMain/kotlin/ee/nano/ui/analysis/AnalysisTableView.kt", "fun AnalysisDataTable("),
            Triple("screen analysis trends", "src/commonMain/kotlin/ee/nano/ui/analysis/AnalysisDataScreen.kt", "fun AnalysisDataContent("),
            Triple("screen settings", "src/commonMain/kotlin/ee/nano/ui/settings/SettingsSectionContent.kt", "fun SettingsRoute("),
            Triple("overlay medication log", "src/commonMain/kotlin/ee/nano/ui/diary/MedicationTakenLogManagementOverlay.kt", "fun MedicationTakenLogManagementOverlay("),
            Triple("sheet diary entry", "src/commonMain/kotlin/ee/nano/ui/diary/DiaryEntrySheet.kt", "fun DiaryEntrySheet("),
            Triple("sheet unified entry", "src/commonMain/kotlin/ee/nano/ui/diary/UnifiedEntrySheet.kt", "fun UnifiedEntrySheet("),
            Triple("sheet medication day", "src/commonMain/kotlin/ee/nano/ui/diary/MedicationDayBottomSheet.kt", "fun MedicationDayBottomSheet("),
            Triple("sheet medication picker", "src/commonMain/kotlin/ee/nano/ui/diary/MedicationPickerSheet.kt", "fun MedicationPickerSheet("),
            Triple("sheet daily summary", "src/commonMain/kotlin/ee/nano/ui/analysis/components/DailySummaryBottomSheet.kt", "fun DailySummaryBottomSheet("),
            Triple("sheet export", "src/commonMain/kotlin/ee/nano/ui/analysis/ExportSheet.kt", "fun ExportSetupSheet("),
            Triple("dialog symptom note", "src/commonMain/kotlin/ee/nano/ui/diary/SymptomMarkNoteDialog.kt", "fun SymptomMarkNoteDialog("),
            Triple("dialog quick mark", "src/commonMain/kotlin/ee/nano/ui/diary/QuickMarkPicker.kt", "fun QuickMarkPicker("),
            Triple("dialog custom quick mark", "src/commonMain/kotlin/ee/nano/ui/diary/QuickMarkPicker.kt", "fun CustomIconDialog("),
            Triple("dialog custom medication", "src/commonMain/kotlin/ee/nano/ui/diary/AddCustomMedicationDialog.kt", "fun AddCustomMedicationDialog("),
            Triple("dialog date", "src/commonMain/kotlin/ee/nano/ui/common/DatePickerUtils.kt", "fun DateInputDialog("),
            Triple("dialog month year", "src/commonMain/kotlin/ee/nano/ui/common/DatePickerUtils.kt", "fun MonthYearPickerDialog("),
            Triple("dialog catalog medication", "src/commonMain/kotlin/ee/nano/ui/diary/CatalogTabContent.kt", "fun MedicationCatalogEditDialog("),
            Triple("dialog catalog symptom", "src/commonMain/kotlin/ee/nano/ui/diary/CatalogTabContent.kt", "fun SymptomCatalogEditDialog("),
            Triple("dialog system message", "src/commonMain/kotlin/ee/nano/ui/navigation/SystemMessageDialog.kt", "fun SystemMessageDialog("),
            Triple("menu language", "src/commonMain/kotlin/ee/nano/ui/common/LanguageSwitcher.kt", "fun LanguageSwitcher("),
            Triple("menu person", "src/commonMain/kotlin/ee/nano/ui/common/SharedContextExpandedControls.kt", "fun SharedContextExpandedControls("),
            Triple("menu diary context", "src/commonMain/kotlin/ee/nano/ui/common/SharedContextMenus.kt", "fun SharedContextMenus("),
            Triple("menu indicator", "src/commonMain/kotlin/ee/nano/ui/analysis/AnalysisDataScreen.kt", "fun IndicatorSelector(")
        )

        productionSurfaceContracts.forEach { (id, path, entryPoint) ->
            assertTrue(
                "Production entry point for $id is missing: '$entryPoint' in $path",
                repoFile("shared/$path").readText().contains(entryPoint)
            )
        }
    }
}
