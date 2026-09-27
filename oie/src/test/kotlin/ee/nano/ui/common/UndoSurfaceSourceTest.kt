package ee.nano.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UndoSurfaceSourceTest {

    @Test
    fun `the diary entry form never raises an undo request`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/diary/DiaryEntrySheet.kt").readText()

        assertFalse(
            "DiaryEntrySheet must not request undo: its location commits on save.",
            source.contains(".request(")
        )
        assertFalse(
            "DiaryEntrySheet must not reach for the controller directly.",
            source.contains("LocalUndoController")
        )
    }

    @Test
    fun `the diary entry form hosts an undo bar for the cards inside it`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/diary/DiaryEntrySheet.kt").readText()

        assertTrue(source.contains("UndoBar("))
    }

    @Test
    fun `the app shell provides one controller and hosts a bar`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/navigation/AppShell.kt").readText()

        assertTrue(source.contains("LocalUndoController provides undoController"))
        assertTrue(source.contains("UndoBar("))
    }

    @Test
    fun `only the app shell constructs a controller`() {
        val mainSources = sourceDir("src/main/kotlin/ee/nano")
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filterNot { it.name == "UndoController.kt" }

        val construction = Regex("""(?<![A-Za-z])UndoController\(""")
        val constructing = mainSources.filter { construction.containsMatchIn(it.readText()) }.toList()

        assertEquals(
            "Expected only AppShell.kt to construct an UndoController, found: " +
                constructing.joinToString { it.name },
            listOf("AppShell.kt"),
            constructing.map { it.name }
        )
    }

    @Test
    fun `the symptom calendar grid keeps both gestures and knows nothing about stations`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/diary/SymptomCalendarGrid.kt").readText()

        assertTrue("The tap/long-press pair must stay intact.", source.contains("combinedClickable"))
        assertFalse(
            "The grid must not reference stations — the location lives on the card, not the cell.",
            source.contains("station") || source.contains("Station")
        )
    }

    @Test
    fun `the quick marks section keeps its add delete and inert tap affordances`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/diary/DiaryEntrySheet.kt").readText()

        assertTrue(
            "Per-chip delete must stay.",
            Regex("""onAction\s*=\s*\{ onDelete\(mark\) \}""").containsMatchIn(source)
        )
        assertTrue("The add button must stay.", source.contains("entry.add_quick_mark"))
        assertTrue("Long press is the new gesture.", source.contains("onLongClick = { onEditRequested(mark) }"))
        assertTrue(
            "The long press must not sit outside a chip that is separately clickable.",
            source.contains("interactionSource = interactionSource")
        )
        assertTrue(
            "The long press needs an accessibility label.",
            source.contains("onLongClickLabel")
        )
    }

    @Test
    fun `undo bar hosts are timer free`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/common/UndoBar.kt").readText()

        assertFalse("UndoBar must not delay: the controller times offers out.", source.contains("delay("))
        assertFalse("UndoBar must not dismiss: the controller times offers out.", source.contains(".dismiss("))
    }

    @Test
    fun `destructive deletes ask for confirmation`() {
        val sheet = sourceFile("src/main/kotlin/ee/nano/ui/diary/DiaryEntrySheet.kt").readText()
        assertTrue(sheet.contains("\"calendar.delete_confirm\""))
        assertTrue(sheet.contains("\"calendar.delete_confirm_body\""))
        assertTrue(sheet.contains("\"entry.quick_mark_delete_title\""))
        assertTrue(
            "The entry Kustuta must open the confirmation, not delete.",
            Regex("""onClick\s*=\s*\{\s*confirmingEntryDeleteId = initialData.existingEntry.id\s*\}""").containsMatchIn(sheet)
        )
        assertTrue(
            "The quick-mark cross must open the confirmation, not delete.",
            Regex("""onDelete\s*=\s*\{\s*mark -> confirmingQuickMarkId = mark.id\s*\}""").containsMatchIn(sheet)
        )

        val settings = sourceFile("src/main/kotlin/ee/nano/ui/settings/SettingsSectionContent.kt").readText()
        assertTrue(settings.contains("\"settings.delete_managed_title\""))
        assertTrue(
            "The managed-person delete must open the confirmation, not delete.",
            Regex("""onDelete\s*=\s*\{\s*dependentToDeleteId = dep.id\s*\}""").containsMatchIn(settings)
        )
    }

    private fun sourceFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("oie/$relativePath"))
        return candidates.firstOrNull { it.isFile }
            ?: error("$relativePath not found from ${File(".").absolutePath}")
    }

    private fun sourceDir(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("oie/$relativePath"))
        return candidates.firstOrNull { it.isDirectory }
            ?: error("$relativePath not found from ${File(".").absolutePath}")
    }
}
