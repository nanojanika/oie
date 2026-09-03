package ee.nano.ui.diary

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.pressBack
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DiaryOverlayInteractionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun customMedicationDraftSurvivesStateRestorationAndSaves() {
        var saved: MedicationRecord? = null
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    AddCustomMedicationDialog(onSave = { saved = it }, onDismiss = {})
                }
            }
        }

        composeRule.onNodeWithTag("custom-medication-name").performTextInput("  Rescue spray  ")
        composeRule.onNodeWithTag("custom-medication-dosage").performTextInput("  two puffs  ")
        composeRule.onNodeWithTag("custom-medication-category-CORTICOSTEROID").performClick()

        restorationTester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithTag("custom-medication-name").assertTextContains("Rescue spray")
        composeRule.onNodeWithTag("custom-medication-dosage").assertTextContains("two puffs")
        composeRule.onNodeWithTag("custom-medication-category-CORTICOSTEROID").assertIsSelected()
        composeRule.onNodeWithTag("custom-medication-save").performClick()

        composeRule.runOnIdle {
            assertEquals("Rescue spray", saved?.name)
            assertEquals("two puffs", saved?.dosage)
            assertEquals(MedicationCategory.CORTICOSTEROID, saved?.category)
            assertEquals(MedicationCategory.CORTICOSTEROID.icon, saved?.icon)
        }
    }

    @Test
    fun takenLogOverlayScrollsAtLargeTextAndMutatesOnlyCourseIntersection() {
        val marked = mutableListOf<Pair<Long, String>>()
        val entry = MedicationEntry(
            id = 7,
            medicationId = 70,
            startDate = "2026-09-10",
            endDate = "2026-09-12"
        )
        val medication = MedicationRecord(id = 70, name = "Course")

        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.EN,
                LocalDensity provides Density(density = 1f, fontScale = 2f)
            ) {
                MaterialTheme {
                    Box(Modifier.width(320.dp).height(280.dp)) {
                        MedicationTakenLogManagementOverlay(
                            entries = listOf(entry),
                            medications = listOf(medication),
                            calendarState = CalendarUiState.Ready(2026, 9, "September 2026", emptyList()),
                            localEntryIds = setOf(entry.id),
                            activeTargetUid = null,
                            selectedChildUid = null,
                            activeRemoteMedicationTakenLogs = emptyList(),
                            onMarkTaken = { id, date -> marked += id to date },
                            onUnmarkTaken = { _, _, _ -> },
                            onEntryDelete = {},
                            onDismiss = {},
                            onDeleteAllLogsInRange = { _, _, _ -> },
                            onLoadTakenLogsForEntryInRange = { _, _, _ -> emptyList() }
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("medication-log-select-all").performScrollTo().performClick()
        composeRule.runOnIdle {
            assertEquals(
                listOf("2026-09-10", "2026-09-11", "2026-09-12"),
                marked.map { it.second }
            )
            assertTrue(marked.all { it.first == entry.id })
        }

        composeRule.onNodeWithTag("medication-log-day-2026-09-09").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(3, marked.size) }
        composeRule.onNodeWithText("Manage doses").assertIsDisplayed()
    }

    @Test
    fun symptomNoteDraftSurvivesStateRestorationAndSaves() {
        var saved = ""
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent {
            var text by rememberSaveable { mutableStateOf("initial") }
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    SymptomMarkNoteDialog(
                        date = "2026-09-03",
                        text = text,
                        existingLocalMark = null,
                        existingRemoteMark = null,
                        isChildContext = false,
                        onTextChange = { text = it },
                        onSave = { saved = it },
                        onDelete = {},
                        onDismiss = {}
                    )
                }
            }
        }

        composeRule.onNode(hasSetTextAction()).performTextClearance()
        composeRule.onNode(hasSetTextAction()).performTextInput("restored draft")
        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("restored draft").assertIsDisplayed()
        composeRule.onNodeWithTag("symptom-note-save").performClick()

        composeRule.runOnIdle { assertEquals("restored draft", saved) }
    }

    @Test
    fun backDismissesSymptomNoteDialog() {
        var dismissed = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    SymptomMarkNoteDialog(
                        date = "2026-09-03",
                        text = "",
                        existingLocalMark = null,
                        existingRemoteMark = null,
                        isChildContext = false,
                        onTextChange = {},
                        onSave = {},
                        onDelete = {},
                        onDismiss = { dismissed = true }
                    )
                }
            }
        }

        pressBack()

        composeRule.runOnIdle { assertTrue(dismissed) }
    }

    @Test
    fun scrimDismissesDialogAndRestoresInvokerFocus() {
        composeRule.setContent {
            var showDialog by rememberSaveable { mutableStateOf(false) }
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    Button(
                        onClick = { showDialog = true },
                        modifier = Modifier.testTag("note-dialog-invoker")
                    ) { Text("Open note") }
                    if (showDialog) {
                        SymptomMarkNoteDialog(
                            date = "2026-09-03",
                            text = "",
                            existingLocalMark = null,
                            existingRemoteMark = null,
                            isChildContext = false,
                            onTextChange = {},
                            onSave = {},
                            onDelete = {},
                            onDismiss = { showDialog = false }
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("note-dialog-invoker").requestFocus().performClick()
        composeRule.onNode(isDialog()).performTouchInput { click(Offset(1f, 1f)) }

        composeRule.onNode(isDialog()).assertDoesNotExist()
        composeRule.onNodeWithTag("note-dialog-invoker").assertIsFocused()
    }

    @Test
    fun longLegendRemainsBoundedAndOieLegendReachableAtLargeText() {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.EN,
                LocalDensity provides Density(density = 1f, fontScale = 2f)
            ) {
                MaterialTheme {
                    Box(Modifier.width(240.dp).testTag("legend-root")) {
                        SymptomCalendarLegend(
                            "A very long monitored symptom label that must not hide adjacent content"
                        )
                    }
                }
            }
        }

        val rootBounds = composeRule.onNodeWithTag("legend-root").fetchSemanticsNode().boundsInRoot
        val labelBounds = composeRule.onNodeWithTag("symptom-legend-label").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val oieBounds = composeRule.onNodeWithTag("symptom-oie-legend").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot

        assertTrue(labelBounds.right <= oieBounds.left)
        assertTrue(oieBounds.right <= rootBounds.right)
    }

    @Test
    fun symptomDayRetainsMedicationIndicatorAndAccessibleClickAction() {
        composeRule.setContent {
            MaterialTheme {
                SymptomDayCell(
                    day = CalendarDay(
                        dateStr = "2026-09-03",
                        dayNum = 3,
                        activeMedications = listOf(
                            MedicationDayInfo(
                                entryId = 1,
                                category = MedicationCategory.ANTIHISTAMINE,
                                status = MedicationStatus.ACTIVE,
                                name = "Cetirizine"
                            )
                        )
                    ),
                    isMarked = false,
                    modifier = Modifier.width(48.dp),
                    onClick = {},
                    onLongClick = {}
                )
            }
        }

        composeRule.onNodeWithTag("symptom-day-2026-09-03").assertHasClickAction()
        composeRule.onNodeWithTag(
            "symptom-medication-strip-2026-09-03",
            useUnmergedTree = true
        ).assertExists()
        composeRule.onNodeWithContentDescription("Cetirizine", useUnmergedTree = true).assertExists()
    }
}
