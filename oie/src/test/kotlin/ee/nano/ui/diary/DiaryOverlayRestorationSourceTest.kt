package ee.nano.ui.diary

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DiaryOverlayRestorationSourceTest {

    @Test
    fun `medication overlay preserves mandatory restoration state`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/diary/MedicationTakenLogManagementOverlay.kt").readText()

        assertTrue(source.contains("var selectedEntryId by rememberSaveable"))
        assertTrue(source.contains("var overlayYear  by rememberSaveable"))
        assertTrue(source.contains("var overlayMonth by rememberSaveable"))
    }

    @Test
    fun `medication picker sheet preserves mandatory restoration state`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/diary/MedicationPickerState.kt").readText()

        assertTrue(source.contains("val selectedMedicationId = rememberSaveable"))
        assertTrue(source.contains("val startDate = rememberSaveable"))
        assertTrue(source.contains("val endDate = rememberSaveable"))
        assertTrue(source.contains("val status = rememberSaveable"))
        assertTrue(source.contains("val dosage = rememberSaveable"))
        assertTrue(source.contains("val showCustomMedicationDialog = rememberSaveable"))
        assertTrue(source.contains("val showConfirmDelete = rememberSaveable"))
        assertTrue(source.contains("val isSingleDay = rememberSaveable"))
        assertTrue(source.contains("val showStartDatePicker = rememberSaveable"))
        assertTrue(source.contains("val showEndDatePicker = rememberSaveable"))
        assertTrue(source.contains("val reminderEnabled = rememberSaveable"))
        assertTrue(source.contains("val reminderTime = rememberSaveable"))
        assertTrue(source.contains("val reminderIntervalDays = rememberSaveable"))
        assertTrue(source.contains("val reminderType = rememberSaveable"))
        assertTrue(source.contains("val reminderWeekdays = rememberSaveable"))
    }

    @Test
    fun `symptom mark calendar preserves mandatory restoration state`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/diary/SymptomMarkCalendar.kt").readText()

        listOf("noteDialogDate", "noteDialogText", "noteDialogIsChildContext").forEach { stateName ->
            assertTrue(
                "$stateName must remain saveable",
                Regex("var\\s+$stateName\\s+by rememberSaveable").containsMatchIn(source)
            )
        }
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
