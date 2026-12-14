package ee.nano.ui.common

import ee.nano.testsupport.repoFile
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
            "DiaryEntrySheet must not request undo: its location commits on save (AC #6).",
            source.contains(".request(")
        )
        assertFalse(
            "DiaryEntrySheet must not reach for the controller directly.",
            source.contains("LocalUndoController")
        )
    }

    @Test
    fun `the unified entry form never raises an undo request`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/diary/UnifiedEntrySheet.kt").readText()
        val save = sourceFile("src/main/kotlin/ee/nano/ui/diary/UnifiedEntrySave.kt").readText()

        listOf(source, save).forEach { text ->
            assertFalse("Form B must not request undo: the removal is offered after it closes.", text.contains(".request"))
            assertFalse("Form B must not reach for the controller directly.", text.contains("LocalUndoController"))
            assertFalse("Form B must not build the offer itself.", text.contains("offerDayMarkRestore"))
        }
    }

    @Test
    fun `form B's removal is offered by its host only once no form is open`() {
        val host = sourceFile("src/main/kotlin/ee/nano/ui/diary/UnifiedDiaryCalendar.kt").readText()
            .substringAfter("fun UnifiedDiaryEntryHost(")

        assertTrue(host.containsCode("if (formOpen) return@LaunchedEffect"))
        assertTrue(host.containsCode("offerDayMarkRestore(undoController, removed, lang, currentActions.currentPersonKey, currentActions.onRestoreDayMark)"))
        val gate = host.indexOf("if (formOpen) return@LaunchedEffect")
        assertTrue(gate >= 0 && gate < host.indexOf("offerDayMarkRestore("))
        assertTrue(host.containsCode("onMarkRemoved   = { pendingRemoval = it }"))
    }

    @Test
    fun `form B saves the marked day through A's tap actions`() {
        val save = sourceFile("src/main/kotlin/ee/nano/ui/diary/UnifiedEntrySave.kt").readText()

        assertTrue(save.containsCode("SymptomDayTapAction.DELEGATE -> actions.onSymptomDayTap(date, onMarkRemoved)"))
        assertTrue(save.containsCode("SymptomDayTapAction.TOGGLE_LOCAL -> actions.onToggleSymptomMark(date, null, onMarkRemoved)"))
        assertTrue(save.containsCode("actions.onSaveDiaryEntry("))
        assertTrue(save.containsCode("?.let(actions.onSaveMedicationEntry)"))
        val check = save.indexOf("if (errors.isNotEmpty()) return UnifiedSaveResult.Invalid(errors)")
        val firstWrite = save.indexOf("applyMarkedDay(request, wanted, actions, onMarkRemoved)")
        assertTrue("The course is checked before the first write.", check >= 0 && firstWrite >= 0 && check < firstWrite)
    }

    @Test
    fun `the diary entry form hosts an undo bar for the cards inside it`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/diary/DiaryEntrySheet.kt").readText()

        assertTrue(source.contains("UndoBar("))
    }

    @Test
    fun `the app shell provides one controller and hosts a bar`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/navigation/AppShell.kt").readText()

        assertTrue(source.containsCode("LocalUndoController provides undoController"))
        assertTrue(source.contains("UndoBar("))
    }

    @Test
    fun `only the undo view model constructs a controller`() {
        val mainSources = MAIN_SOURCE_ROOTS
            .flatMap { root -> sourceDir(root).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }

        val construction = Regex("""(?<![A-Za-z])UndoController\(""")
        val constructing = mainSources.filter { construction.containsMatchIn(it.readText()) }.map { it.name }
        assertEquals(
            "Expected only UndoController.kt (UndoViewModel and the preview default) to construct an UndoController, found: $constructing",
            listOf("UndoController.kt"),
            constructing
        )

        val declaration = mainSources.single { it.name == "UndoController.kt" }.readText()
        assertEquals(2, construction.findAll(declaration.replace("class UndoController(", "")).count())
        assertTrue(declaration.containsCode("val controller = UndoController(viewModelScope, { announce(it) }) { timeoutMillis() }"))

        val shell = sourceFile("src/main/kotlin/ee/nano/ui/navigation/AppShell.kt").readText()
        assertTrue(shell.containsCode("val undoController = rememberAppUndoController()"))
        assertFalse(shell.contains("remember { UndoController"))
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
        assertTrue("Long press is the new gesture.", source.containsCode("onLongClick = { onEditRequested(mark) }"))
        assertTrue(
            "The long press must not sit outside a chip that is separately clickable.",
            source.containsCode("interactionSource = interactionSource")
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

        val settings = sourceFile("src/main/kotlin/ee/nano/ui/settings/SettingsDependentsSection.kt").readText()
        assertTrue(settings.contains("\"settings.delete_managed_title\""))
        assertTrue(
            "The managed-person delete must open the confirmation, not delete.",
            Regex("""onDelete\s*=\s*\{\s*state.dependentToDeleteId = it\s*\}""").containsMatchIn(settings) &&
                Regex("""onDelete\s*=\s*\{\s*onDelete\(dep.id\)\s*\}""").containsMatchIn(settings)
        )

        val dayCard = sourceFile("src/main/kotlin/ee/nano/ui/diary/SymptomMarkNoteDialog.kt").readText()
        assertTrue(dayCard.contains("\"symmark.delete_confirm_body\""))
        assertTrue(
            "The day card's delete must open the confirmation, not delete; only a mark whose note stays is removed at once.",
            dayCard.containsCode("if (!noteOnly && text.isNotBlank()) onRemoveMark(text.trim()) else confirmingDelete = true")
        )
        val beforeQuestion = dayCard.substringAfter("val lang").substringBefore("SymptomNoteDeleteQuestion(")
        assertFalse(
            "Only the confirmation may reach onDelete.",
            Regex("""\bonDelete\b""").containsMatchIn(beforeQuestion)
        )
        val picker = sourceFile("src/main/kotlin/ee/nano/ui/diary/SymptomPicker.kt").readText()
        assertTrue(picker.contains("\"catalog.delete_sym_body\""))
        assertTrue(
            "Kustuta sümptom must open the confirmation, not delete.",
            picker.containsCode("onDelete = { symptomToDeleteId = symptom.id }")
        )
        val deleteCall = Regex("""\bonDeleteCustom\(""")
        assertEquals("onDeleteCustom is called once.", 1, deleteCall.findAll(picker).count())
        assertEquals(
            "…and that call is inside the confirmation.",
            1,
            deleteCall.findAll(picker.substringAfter("DeleteConfirmDialog(")).count()
        )

        val overlay = sourceFile("src/main/kotlin/ee/nano/ui/diary/MedicationTakenLogManagementOverlay.kt").readText()
        assertTrue(overlay.contains("\"med.unmark_all_month_doses\""))
        assertTrue(
            "Tühjenda kuu must open the confirmation, not remove.",
            overlay.containsCode("pendingLogUnmark = PendingLogDeletion(entry.id, range, monthLabel)")
        )
        val deselectAllClick = overlay.substringAfter("\"medication-log-select-all\"")
            .substringBefore("\"medication-log-deselect-all\"")
        assertFalse(
            "Tühjenda kuu removes only from its confirmation.",
            deselectAllClick.contains("onUnmarkTaken(") || deselectAllClick.contains("onDeleteAllLogsInRange(")
        )
    }

    @Test
    fun `the quick mark location undo is guarded by the person it was raised for`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/diary/QuickMarkLocationDialog.kt").readText()
        val onConfirm = source.substringAfter("fun QuickMarkLocationCard(")

        assertTrue(onConfirm.containsCode("val personAtRequest = currentPersonKey()"))
        assertTrue(onConfirm.containsCode("guard = { currentPersonKey() == personAtRequest }"))
        assertTrue(
            "The person is captured before the write, as the day card does.",
            onConfirm.indexOf("val personAtRequest") < onConfirm.indexOf("onUpdated(target.copy(")
        )
    }

    @Test
    fun `a tap that removes a day mark offers it back and the confirmed card delete does not`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/diary/SymptomMarkCalendar.kt").readText()
        val onDayTap = source.substringAfter("onDayTap    = { date ->").substringBefore("onDayLongPress")
        val tapDay = source.substringAfter("fun tapSymptomDay(").substringBefore("fun noteRemovedByTap(")
        val cardDelete = source.substringAfter("onDelete           = {").substringBefore("onDismiss")

        assertTrue(onDayTap.containsCode("tapSymptomDay(date)"))
        assertTrue(tapDay.containsCode("actions.onSymptomDayTap(date, offerRestore)"))
        assertTrue(tapDay.containsCode("actions.onToggleSymptomMark(date, null, offerRestore)"))
        assertTrue(cardDelete.containsCode("actions.onDeleteRemoteSymptomMark(homeAtOpen, date, markIdAtOpen, seenMarkIdsAtOpen)"))
        assertFalse(cardDelete.contains("onSymptomDayTap"))
        assertFalse(cardDelete.contains("offerRestore"))
    }

    private fun sourceFile(relativePath: String): File =
        repoFile(relativePath.replace("src/main/kotlin/", "shared/src/commonMain/kotlin/"))

    @Test
    fun `the symptom card undo replays with the mark id captured when the card opened`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/diary/SymptomMarkCalendar.kt").readText()
        val applySave = source.substringAfter("fun applySave(").substringBefore("SymptomMarkNoteDialog(")

        assertTrue(source.containsCode("val markIdAtOpen = noteDialogMarkId"))
        assertTrue(applySave.containsCode("DayMarkRef(markIdAtOpen, marked)"))
        assertFalse(applySave.contains("noteDialogMarkId"))
    }

    private fun String.containsCode(snippet: String): Boolean =
        Regex(snippet.trim().split(Regex("""\s+""")).joinToString("""\s*""") { Regex.escape(it) }).containsMatchIn(this)

    private fun sourceDir(relativePath: String): File = repoFile(relativePath)

    private companion object {
        val MAIN_SOURCE_ROOTS = listOf(
            "shared/src/commonMain/kotlin/ee/nano",
            "shared/src/androidMain/kotlin/ee/nano",
            "shared/src/iosMain/kotlin/ee/nano",
            "androidApp/src/main/kotlin/ee/nano",
        )
    }
}
