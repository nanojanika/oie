package ee.nano.ui.common

import ee.nano.testsupport.repoFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TalkBackLabelSourceTest {

    private fun source(path: String) = repoFile("shared/src/commonMain/kotlin/ee/nano/$path").readText()

    private fun String.containsCode(snippet: String): Boolean =
        Regex(snippet.trim().split(Regex("""\s+""")).joinToString("""\s*""") { Regex.escape(it) }).containsMatchIn(this)

    @Test
    fun `the reminder-time button says it opens a picker`() {
        val sheet = source("ui/diary/MedicationPickerSheet.kt")
        assertTrue(sheet.containsCode("""clickLabel = AppStrings.get("med.picker.pick_time", lang)"""))
        val button = source("ui/diary/ReminderTimePickerDialog.kt")
        assertTrue(button.containsCode("""clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick)"""))
    }

    @Test
    fun `a failed save re-announces and scrolls instead of relying on a live region`() {
        val sheet = source("ui/diary/MedicationPickerSheet.kt")
        assertTrue(sheet.contains("failedSaves++"))
        assertTrue(sheet.contains(".bringIntoView()"))
        assertTrue(sheet.contains("announceForAccessibility(errorLine)"))
        assertFalse(sheet.contains("liveRegion"))
    }

    @Test
    fun `the reminder-time dialog can switch between the dial and keyboard entry`() {
        val dialog = source("ui/diary/ReminderTimePickerDialog.kt")
        assertTrue(dialog.containsCode("if (keyboardEntry) TimeInput(state = pickerState) else TimePicker(state = pickerState)"))
        assertTrue(dialog.containsCode("chosenKeyboardEntry = !keyboardEntry"))
        assertTrue(dialog.containsCode("val keyboardEntry = compactHeight || chosenKeyboardEntry"))
        assertTrue(dialog.contains("\"med.picker.time_keyboard\""))
        assertTrue(dialog.contains("\"med.picker.time_dial\""))
    }

    @Test
    fun `the custom-symptom chip only adds a long press and names it for TalkBack`() {
        val picker = source("ui/diary/SymptomPicker.kt")
        assertTrue(picker.containsCode("awaitFirstDown(requireUnconsumed = false)"))
        assertTrue(picker.containsCode("if (longPressed) { longPressed = false }"))
        assertTrue(picker.containsCode("""onLongClick(label = AppStrings.get("symptom.edit_dialog", lang))"""))
        assertFalse(picker.contains("onTap ="))
    }

    @Test
    fun `every quick-mark label goes through the shared label function`() {
        listOf("ui/diary/DiaryEntrySheet.kt", "ui/diary/QuickMarkLocationDialog.kt", "ui/analysis/AnalysisDataViewModel.kt")
            .forEach { assertFalse(it, source(it).contains("timeSlot.label(lang)")) }
    }

    @Test
    fun `only the season banner source line is a link`() {
        val banner = source("ui/pollen/SeasonBanner.kt")
        assertTrue(banner.contains("    Card("))
        val card = banner.substringAfter("    Card(").substringBefore("shape")
        assertFalse(card.contains("clickable"))
        assertTrue(banner.containsCode("""clickLabel = AppStrings.get("pollen.source.open_site", lang)"""))
    }

    @Test
    fun `the symptom sliders share one info button`() {
        val picker = source("ui/diary/SymptomPicker.kt")
        assertTrue(Regex("allergen\\.level_info_button").findAll(picker).count() == 1)
        val sliderLoop = picker.substringAfter("selectedSymptoms.forEach")
        assertFalse(sliderLoop.contains("level_info_button"))
    }

    @Test
    fun `the app shell stretches the undo timeout for accessibility`() {
        val shell = source("ui/navigation/AppShell.kt")
        assertTrue(shell.contains("rememberAppUndoController()"))
        val undo = source("ui/common/UndoController.kt")
        assertTrue(undo.contains("LocalAccessibilityManager.current"))
        assertTrue(undo.contains("undoTimeoutMillis(accessibilityManager)"))
    }
}
