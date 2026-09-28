package ee.nano.ui.common

import ee.nano.testsupport.repoFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TalkBackLabelSourceTest {

    private fun source(path: String) = repoFile("oie/src/main/kotlin/ee/nano/$path").readText()

    private fun String.containsCode(snippet: String): Boolean =
        Regex(snippet.trim().split(Regex("""\s+""")).joinToString("""\s*""") { Regex.escape(it) }).containsMatchIn(this)

    @Test
    fun `the reminder-time button says it opens a picker`() {
        val sheet = source("ui/diary/MedicationPickerSheet.kt")
        assertTrue(sheet.containsCode("""onClickLabel = AppStrings.get("med.picker.pick_time", lang)"""))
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
    fun `only the season banner source line is a link`() {
        val banner = source("ui/oie/SeasonBanner.kt")
        assertTrue(banner.contains("    Card("))
        val card = banner.substringAfter("    Card(").substringBefore("shape")
        assertFalse(card.contains("clickable"))
        assertTrue(banner.containsCode("""clickLabel = AppStrings.get("oie.source.open_site", lang)"""))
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
        assertTrue(shell.contains("LocalAccessibilityManager.current"))
        assertTrue(shell.contains("undoTimeoutMillis(accessibilityManager)"))
    }
}
