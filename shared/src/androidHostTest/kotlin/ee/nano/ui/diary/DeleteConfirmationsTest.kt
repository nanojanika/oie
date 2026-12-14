package ee.nano.ui.diary

import android.app.Application
import ee.nano.testsupport.today
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.LocalUndoController
import ee.nano.ui.common.UndoController
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class DeleteConfirmationsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.EN
    private fun s(key: String) = AppStrings.get(key, lang)

    @Composable
    private fun Themed(content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalAppLanguage provides lang) { MaterialTheme { content() } }
    }

    private var dayCardDeletes = 0

    private val shownMarkId = mutableLongStateOf(7L)

    private val marksRemoved = mutableListOf<String>()

    @Composable
    private fun DayCard(note: String = "", marked: Boolean = true) = Themed {
        SymptomMarkNoteDialog(
            date               = DATE,
            text               = note,
            existingLocalMark  = SymptomMark(id = shownMarkId.longValue, date = DATE, notes = note, createdAt = 1, marked = marked),
            existingRemoteMark = null,
            isChildContext     = false,
            stationId          = PollenStation.DEFAULT.id,
            onStationChange    = {},
            onTextChange       = {},
            onSave             = {},
            onDelete           = { dayCardDeletes++ },
            onDismiss          = {},
            marked             = marked,
            onRemoveMark       = { marksRemoved += it }
        )
    }

    @Test
    fun `removing a mark that has a note asks nothing and keeps the note`() {
        composeRule.setContent { DayCard(note = "köhib") }

        composeRule.onNodeWithTag("symptom-note-delete").performClick()

        composeRule.onNodeWithText(s("symmark.delete_confirm_title")).assertDoesNotExist()
        composeRule.runOnIdle {
            assertEquals(listOf("köhib"), marksRemoved)
            assertEquals(0, dayCardDeletes)
        }
    }

    @Test
    fun `deleting a note-only day's note asks first and deletes only on confirm`() {
        composeRule.setContent { DayCard(note = "köhib", marked = false) }

        composeRule.onNodeWithTag("symptom-note-delete").assertTextEquals(s("symmark.delete_note")).performClick()
        composeRule.onNodeWithText(s("symmark.delete_note_confirm_title")).assertExists()
        composeRule.onNodeWithText(s("symmark.delete_note_confirm_body")).assertExists()
        composeRule.runOnIdle { assertEquals(0, dayCardDeletes) }

        composeRule.onNodeWithTag("symptom-note-delete-confirm").performClick()
        composeRule.runOnIdle {
            assertEquals(1, dayCardDeletes)
            assertEquals(emptyList<String>(), marksRemoved)
        }
    }

    @Test
    fun `the day card delete asks first and deletes only on confirm`() {
        composeRule.setContent { DayCard() }

        composeRule.onNodeWithTag("symptom-note-delete").performClick()
        composeRule.onNodeWithText(s("symmark.delete_confirm_title")).assertExists()
        composeRule.onNodeWithText(s("symmark.delete_confirm_body")).assertExists()
        composeRule.runOnIdle { assertEquals(0, dayCardDeletes) }

        composeRule.onNodeWithTag("symptom-note-delete-confirm").performClick()
        composeRule.runOnIdle { assertEquals(1, dayCardDeletes) }
    }

    @Test
    fun `cancelling the day card question returns to the card`() {
        composeRule.setContent { DayCard() }

        composeRule.onNodeWithTag("symptom-note-delete").performClick()
        composeRule.onNodeWithTag("symptom-note-delete-cancel").performClick()

        composeRule.onNodeWithText(s("symmark.delete_confirm_title")).assertDoesNotExist()
        composeRule.onNodeWithTag("symptom-note-save").assertExists()
        composeRule.runOnIdle { assertEquals(0, dayCardDeletes) }
    }

    @Test
    fun `a restored day card keeps its question on top`() {
        val tester = StateRestorationTester(composeRule)
        tester.setContent { DayCard() }

        composeRule.onNodeWithTag("symptom-note-delete").performClick()
        tester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText(s("symmark.delete_confirm_title")).assertExists()
        composeRule.onNodeWithTag("symptom-note-delete-confirm").performClick()
        composeRule.runOnIdle { assertEquals(1, dayCardDeletes) }
    }

    @Test
    fun `the day card question does not carry over to another mark`() {
        composeRule.setContent { DayCard() }

        composeRule.onNodeWithTag("symptom-note-delete").performClick()
        composeRule.onNodeWithText(s("symmark.delete_confirm_title")).assertExists()
        composeRule.runOnIdle { shownMarkId.longValue = 8L }

        composeRule.onNodeWithText(s("symmark.delete_confirm_title")).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(0, dayCardDeletes) }
    }

    private val deletedSymptoms = mutableListOf<Long>()

    @Composable
    private fun Picker() = Themed {
        SymptomPicker(
            allSymptoms      = listOf(SymptomRecord(id = 7, nameEt = "Minu sümptom", icon = "🌀", isCustom = true)),
            selectedSymptoms = emptyMap(),
            onToggle         = { _, _ -> },
            onAddCustom      = { _, _ -> },
            onEditCustom     = {},
            onDeleteCustom   = { deletedSymptoms += it.id }
        )
    }

    private fun openSymptomDelete() {
        composeRule.onNodeWithTag("symptom-edit-7").performClick()
        composeRule.onNodeWithText(s("symptom.delete")).performScrollTo().performClick()
    }

    @Test
    fun `the picker symptom delete asks first and says past entries lose it too`() {
        composeRule.setContent { Picker() }

        openSymptomDelete()
        composeRule.onNodeWithText(s("catalog.delete_sym_title")).assertExists()
        composeRule.onNodeWithText(s("catalog.delete_sym_body")).assertExists()
        composeRule.runOnIdle { assertEquals(emptyList<Long>(), deletedSymptoms) }

        composeRule.onNodeWithTag("symptom-delete-confirm").performClick()
        composeRule.runOnIdle { assertEquals(listOf(7L), deletedSymptoms) }
        composeRule.onNodeWithText("Minu sümptom").assertDoesNotExist()
    }

    @Test
    fun `cancelling the symptom question returns to the edit dialog`() {
        composeRule.setContent { Picker() }

        openSymptomDelete()
        composeRule.onNodeWithTag("symptom-delete-cancel").performClick()

        composeRule.onNodeWithText(s("catalog.delete_sym_title")).assertDoesNotExist()
        composeRule.onNodeWithText("Minu sümptom").assertExists()
        composeRule.runOnIdle { assertEquals(emptyList<Long>(), deletedSymptoms) }
    }

    @Test
    fun `a restored symptom question stays on top of the edit dialog`() {
        val tester = StateRestorationTester(composeRule)
        tester.setContent { Picker() }

        openSymptomDelete()
        tester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText(s("catalog.delete_sym_title")).assertExists()
        composeRule.onNodeWithTag("symptom-delete-confirm").performClick()
        composeRule.runOnIdle { assertEquals(listOf(7L), deletedSymptoms) }
    }

    private val writes = mutableListOf<Pair<QuickMark, String?>>()
    private var shownPerson: String? = PERSON_A
    private var restoreApplies = true
    private lateinit var undo: UndoController

    private val mark = QuickMark(id = 3, date = DATE, icon = "🤧", stationId = PollenStation.TALLINN.id)

    private fun correctToTartu() {
        composeRule.setContent {
            val scope = rememberCoroutineScope()
            undo = remember { UndoController(scope) }
            CompositionLocalProvider(LocalUndoController provides undo) {
                Themed {
                    QuickMarkLocationCard(
                        mark             = mark,
                        onDismiss        = {},
                        currentPersonKey = { shownPerson },
                        onUpdated        = { updated, person, onApplied ->
                            writes += updated to person
                            onApplied(writes.size == 1 || restoreApplies)
                        }
                    )
                }
            }
        }
        composeRule.onNodeWithText(PollenStation.TARTU.name(lang)).performClick()
        composeRule.onNodeWithTag("quick-mark-location-save").performClick()
        composeRule.runOnIdle {
            assertEquals(listOf(mark.copy(stationId = PollenStation.TARTU.id) to PERSON_A), writes)
            assertNotNull(undo.pending.value)
        }
    }

    private fun pressUndo() = composeRule.runOnIdle { runBlocking { undo.undo() } }

    @Test
    fun `the quick mark undo restores for the same person`() {
        correctToTartu()

        pressUndo()

        composeRule.runOnIdle {
            assertEquals(mark to PERSON_A, writes.last())
            assertEquals(2, writes.size)
        }
    }

    @Test
    fun `the quick mark undo writes nothing after a person switch`() {
        correctToTartu()

        shownPerson = PERSON_B
        pressUndo()

        composeRule.runOnIdle {
            assertEquals(1, writes.size)
            assertNull(undo.pending.value)
        }
    }

    @Test
    fun `the quick mark undo restores for the owner too`() {
        shownPerson = null
        composeRule.setContent {
            val scope = rememberCoroutineScope()
            undo = remember { UndoController(scope) }
            CompositionLocalProvider(LocalUndoController provides undo) {
                Themed {
                    QuickMarkLocationCard(
                        mark             = mark,
                        onDismiss        = {},
                        currentPersonKey = { shownPerson },
                        onUpdated        = { updated, person, onApplied ->
                            writes += updated to person
                            onApplied(true)
                        }
                    )
                }
            }
        }
        composeRule.onNodeWithText(PollenStation.TARTU.name(lang)).performClick()
        composeRule.onNodeWithTag("quick-mark-location-save").performClick()

        pressUndo()

        composeRule.runOnIdle { assertEquals(listOf<String?>(null, null), writes.map { it.second }) }
    }

    @Test
    fun `a quick mark undo that writes nothing says so`() {
        restoreApplies = false
        correctToTartu()

        pressUndo()

        composeRule.runOnIdle {
            assertEquals(2, writes.size)
            assertEquals(s("undo.nothing_restored"), undo.pending.value?.message)
        }
    }

    private val unmarked = mutableListOf<String>()
    private val loads = mutableListOf<CompletableDeferred<Unit>>()

    @Composable
    private fun DoseManager(logDates: List<String>) = Themed {
        MedicationTakenLogManagementOverlay(
            entries                         = listOf(MedicationEntry(id = 4L, medicationId = 5L, startDate = "2000-01-01")),
            medications                     = listOf(MedicationRecord(id = 5L, name = "Zyrtec")),
            calendarState                   = CalendarUiState.Loading,
            localEntryIds                   = setOf(4L),
            activeTargetUid                 = null,
            selectedChildUid                = null,
            activeRemoteMedicationTakenLogs = emptyList(),
            onMarkTaken                     = { _, _ -> },
            onUnmarkTaken                   = { _, _, date -> unmarked += date },
            onDismiss                       = {},
            onDeleteAllLogsInRange          = { _, start, end -> unmarked += logDates.filter { it in start..end } },
            onLoadTakenLogsForEntryInRange  = { entryId, _, _ ->
                CompletableDeferred<Unit>().also { loads += it }.await()
                logDates.map { MedicationTakenLog(id = it.takeLast(2).toLong(), medicationEntryId = entryId, date = it) }
            }
        )
    }

    @Test
    fun `a restored Tuhjenda kuu question waits for the month's logs before it can act`() {
        val month = DateUtils.today().take(8)
        val logDates = listOf("${month}01", "${month}02")
        val tester = StateRestorationTester(composeRule)
        tester.setContent { DoseManager(logDates) }
        composeRule.runOnIdle { loads.last().complete(Unit) }

        composeRule.onNodeWithTag("medication-log-deselect-all").performClick()
        composeRule.onNodeWithTag("medication-log-deselect-all-confirm").assertExists()

        tester.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithTag("medication-log-deselect-all-confirm").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(emptyList<String>(), unmarked) }

        composeRule.runOnIdle { loads.last().complete(Unit) }
        composeRule.onNodeWithTag("medication-log-deselect-all-confirm").performClick()
        composeRule.runOnIdle { assertEquals(logDates, unmarked.sorted()) }
    }

    @Test
    fun `the taken days screen says what a tap does and offers no clearing in a month without taken days`() {
        composeRule.setContent { DoseManager(emptyList()) }
        composeRule.runOnIdle { loads.last().complete(Unit) }

        composeRule.onNodeWithText(s("med.taken_days_hint")).assertExists()
        composeRule.onNodeWithText(s("med.legend_taken")).assertExists()
        composeRule.onNodeWithText(s("med.legend_not_taken")).assertExists()
        composeRule.onNodeWithTag("medication-log-deselect-all").assertIsNotEnabled()
    }

    @Test
    fun `Tuhjenda kuu removes nothing until confirmed and nothing when cancelled`() {
        val month = DateUtils.today().take(8)
        composeRule.setContent { DoseManager(listOf("${month}01")) }
        composeRule.runOnIdle { loads.last().complete(Unit) }

        composeRule.onNodeWithTag("medication-log-deselect-all").performClick()
        composeRule.onNodeWithText(s("med.unmark_all_month_doses")).assertExists()
        composeRule.onNodeWithTag("medication-log-deselect-all-cancel").performClick()

        composeRule.onNodeWithTag("medication-log-deselect-all-confirm").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(emptyList<String>(), unmarked) }
    }

    private companion object {
        const val DATE = "2026-09-03"
        const val PERSON_A = "child-a"
        const val PERSON_B = "child-b"
    }
}
