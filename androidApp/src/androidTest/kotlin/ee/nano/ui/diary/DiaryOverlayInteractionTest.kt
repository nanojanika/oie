package ee.nano.ui.diary

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.longClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.CoordinatesProvider
import androidx.test.espresso.action.GeneralClickAction
import androidx.test.espresso.action.Press
import androidx.test.espresso.action.Tap
import androidx.test.espresso.matcher.RootMatchers.isDialog as isDialogRoot
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.platform.app.InstrumentationRegistry
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.UserProfile
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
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

        composeRule.onNodeWithTag("custom-medication-name").assertTextContains("Rescue spray", substring = true)
        composeRule.onNodeWithTag("custom-medication-dosage").assertTextContains("two puffs", substring = true)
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
        composeRule.onNodeWithText("Taken days").assertIsDisplayed()
    }

    @Test
    fun manageDosesButtonOpensTakenLogOverlayAndHidesWhenReadOnlyOrEmpty() {
        val entry = MedicationEntry(
            id = 7,
            medicationId = 70,
            startDate = "2026-09-10",
            endDate = "2026-09-12"
        )
        val medication = MedicationRecord(id = 70, name = "Course")
        val manageLabel = AppStrings.get("med.taken_days", AppLanguage.EN)
        val medicationState = symptomCalendarState("2026-09-03", SymptomMark(id = 1, date = "2026-09-03")).copy(
            activeSubTab = DiarySubTab.MEDICATION,
            mergedEntries = listOf(entry),
            mergedMedications = listOf(medication),
            localEntryIds = setOf(entry.id)
        )
        var state by mutableStateOf(medicationState)
        var taps = 0

        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    CalendarSectionView(
                        state = state,
                        actions = noOpCalendarActions().copy(
                            onManageTakenLogsTap = {
                                taps++
                                state = state.copy(showManageTakenLogs = true)
                            },
                            onDismissManageTakenLogs = { state = state.copy(showManageTakenLogs = false) }
                        )
                    )
                }
            }
        }

        composeRule.onNodeWithText(manageLabel).performScrollTo().assertIsDisplayed().performClick()
        composeRule.runOnIdle {
            assertEquals(1, taps)
            assertTrue(state.showManageTakenLogs)
        }
        composeRule.onNodeWithTag("medication-log-select-all").assertExists()

        composeRule.runOnIdle { state = state.copy(isInactive = true) }
        composeRule.onNodeWithTag("medication-log-select-all").assertDoesNotExist()
        composeRule.onNodeWithText(manageLabel).assertDoesNotExist()

        composeRule.runOnIdle { state = medicationState.copy(mergedEntries = emptyList()) }
        composeRule.onNodeWithText(manageLabel).assertDoesNotExist()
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
                        stationId = PollenStation.DEFAULT.id,
                        onStationChange = {},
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
                        stationId = PollenStation.DEFAULT.id,
                        onStationChange = {},
                        onTextChange = {},
                        onSave = {},
                        onDelete = {},
                        onDismiss = { dismissed = true }
                    )
                }
            }
        }

        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)

        composeRule.runOnIdle { assertTrue(dismissed) }
    }

    @Test
    fun scrimDismissesSymptomNoteDialog() {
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
                            stationId = PollenStation.DEFAULT.id,
                            onStationChange = {},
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
        onView(isRoot()).inRoot(isDialogRoot()).perform(
            GeneralClickAction(
                Tap.SINGLE,
                CoordinatesProvider(::outsideDialogCoordinates),
                Press.FINGER,
                InputDevice.SOURCE_TOUCHSCREEN,
                MotionEvent.BUTTON_PRIMARY
            )
        )
        composeRule.waitForIdle()

        composeRule.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun symptomCalendarRestoresInvokerFocusForEveryDialogExit() {
        val date = "2026-09-03"
        var mark by mutableStateOf(SymptomMark(id = 7, date = date, notes = "existing", createdAt = 42))
        var keptNote: String? = null
        var removals = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    SymptomMarkCalendar(
                        state = symptomCalendarState(date, mark),
                        actions = noOpCalendarActions().copy(
                            onUpdateSymptomMarkNote = { _, note, _, ref, _ -> if (ref?.marked == false) keptNote = note },
                            onRemoveSymptomMark = { _, _ -> removals++ }
                        )
                    )
                }
            }
        }

        fun openDialog() {
            composeRule.onNodeWithTag("symptom-day-$date")
                .requestFocus()
                .performTouchInput { longClick() }
            composeRule.onNode(isDialog()).assertIsDisplayed()
        }

        fun assertInvokerFocused() {
            composeRule.waitUntil(timeoutMillis = 5_000) {
                runCatching {
                    composeRule.onNodeWithTag("symptom-day-$date").assertIsFocused()
                }.isSuccess
            }
            composeRule.onNodeWithTag("symptom-day-$date").assertIsFocused()
        }

        openDialog()
        composeRule.onNodeWithTag("symptom-note-save").performClick()
        assertInvokerFocused()

        openDialog()
        composeRule.onNodeWithTag("symptom-note-delete").performClick()
        composeRule.onNode(isDialog()).assertDoesNotExist()
        assertInvokerFocused()
        composeRule.runOnIdle {
            assertEquals("existing", keptNote)
            assertEquals(0, removals)
            mark = mark.copy(notes = "")
        }

        openDialog()
        composeRule.onNodeWithTag("symptom-note-delete").performClick()
        composeRule.onNodeWithTag("symptom-note-delete-confirm").performClick()
        composeRule.onNode(isDialog()).assertDoesNotExist()
        assertInvokerFocused()
        composeRule.runOnIdle { assertEquals(1, removals) }

        openDialog()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        assertInvokerFocused()

        openDialog()
        onView(isRoot()).inRoot(isDialogRoot()).perform(
            GeneralClickAction(
                Tap.SINGLE,
                CoordinatesProvider(::outsideDialogCoordinates),
                Press.FINGER,
                InputDevice.SOURCE_TOUCHSCREEN,
                MotionEvent.BUTTON_PRIMARY
            )
        )
        assertInvokerFocused()
    }

    @Test
    fun symptomCalendarRestoredDraftRetainsLocalUpdateRouting() {
        val date = "2026-09-03"
        val mark = SymptomMark(id = 7, date = date, notes = "existing", createdAt = 42)
        var updatedNote: String? = null
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    SymptomMarkCalendar(
                        state = symptomCalendarState(date, mark),
                        actions = noOpCalendarActions().copy(
                            onUpdateSymptomMarkNote = { updatedDate, note, _, _, onApplied ->
                                if (updatedDate == date) updatedNote = note
                                onApplied(updatedDate == date)
                            }
                        )
                    )
                }
            }
        }

        composeRule.onNodeWithTag("symptom-day-$date").performTouchInput { longClick() }
        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.onNode(hasSetTextAction()).performTextClearance()
        composeRule.onNode(hasSetTextAction()).performTextInput("restored")
        composeRule.onNodeWithTag("symptom-note-save").performClick()

        composeRule.runOnIdle { assertEquals("restored", updatedNote) }
    }

    @Test
    fun symptomCalendarDismissesDraftWhenPersonContextChanges() {
        val date = "2026-09-03"
        val mark = SymptomMark(id = 7, date = date, notes = "existing", createdAt = 42)
        val targetUid = mutableStateOf<String?>(null)
        var mutations = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    SymptomMarkCalendar(
                        state = symptomCalendarState(date, mark).copy(activeTargetUid = targetUid.value),
                        actions = noOpCalendarActions().copy(
                            onSymptomDayTap = { _, _ -> mutations++ },
                            onDeleteRemoteSymptomMark = { _, _, _, _ -> mutations++ },
                            onSymptomDayLongPress = { _, _, _, _ -> mutations++; true },
                            onToggleSymptomMark = { _, _, _ -> mutations++ },
                            onUpdateSymptomMarkNote = { _, _, _, _, _ -> mutations++ },
                            onMarkDay = { _, _, _ -> mutations++ },
                            onRemoveSymptomMark = { _, _ -> mutations++ },
                            onUpdateRemoteOwnMark = { mutations++; true }
                        )
                    )
                }
            }
        }

        composeRule.onNodeWithTag("symptom-day-$date").performTouchInput { longClick() }
        composeRule.runOnIdle { targetUid.value = "child-b" }

        composeRule.onNode(isDialog()).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(0, mutations) }
    }

    @Test
    fun selectedPersonCalendarMarksSymptomDateAndIgnoresUnrelatedDiaryDate() {
        val symptomDate = "2026-09-03"
        val diaryDate = "2026-09-04"
        val symptomMark = SymptomMark(
            id = 7,
            date = symptomDate,
            targetUid = "child"
        )
        val selectedPersonState = symptomCalendarState(symptomDate, symptomMark).copy(
            calendarState = CalendarUiState.Ready(
                year = 2026,
                month = 9,
                monthLabel = "September 2026",
                days = listOf(
                    CalendarDay(dateStr = symptomDate, dayNum = 3),
                    CalendarDay(dateStr = diaryDate, dayNum = 4)
                )
            ),
            activeTargetUid = "child",
            activeChildSymptomMarks = listOf(symptomMark),
            activeRemoteDiaryDates = setOf(diaryDate),
            localMarkedDates = emptySet(),
            localMarks = emptyList()
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    SymptomMarkCalendar(
                        state = selectedPersonState,
                        actions = noOpCalendarActions()
                    )
                }
            }
        }

        composeRule.onNodeWithTag("symptom-day-$symptomDate").assertIsDisplayed()
        composeRule.onNode(
            hasTestTag(MARKED_DAY_DOT_TAG) and hasAnyAncestor(hasTestTag("symptom-day-$symptomDate")),
            useUnmergedTree = true
        ).assertExists()
        composeRule.onNode(
            hasText("3") and hasAnyAncestor(hasTestTag("symptom-day-$symptomDate")),
            useUnmergedTree = true
        ).assertDoesNotExist()
        composeRule.onNodeWithTag("symptom-day-$diaryDate").assertIsDisplayed()
        composeRule.onNode(
            hasTestTag(MARKED_DAY_DOT_TAG) and hasAnyAncestor(hasTestTag("symptom-day-$diaryDate")),
            useUnmergedTree = true
        ).assertDoesNotExist()
        composeRule.onNode(
            hasText("4") and hasAnyAncestor(hasTestTag("symptom-day-$diaryDate")),
            useUnmergedTree = true
        ).assertExists()
    }

    @Test
    fun symptomLegendRemainsBoundedAndPollenLegendReachableAtLargeText() {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.EN,
                LocalDensity provides Density(density = 1f, fontScale = 2f)
            ) {
                MaterialTheme {
                    Box(Modifier.width(240.dp).testTag("legend-root")) {
                        SymptomCalendarLegend()
                    }
                }
            }
        }

        val rootBounds = composeRule.onNodeWithTag("legend-root").fetchSemanticsNode().boundsInRoot
        val labelBounds = composeRule.onNodeWithTag("day-mark-info").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(labelBounds.right <= rootBounds.right)
        listOf(PollenSeverity.LOW, PollenSeverity.MODERATE, PollenSeverity.HIGH).forEach { severity ->
            val pollenBounds = composeRule.onNodeWithTag(pollenLegendTag(severity), useUnmergedTree = true)
                .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue(pollenBounds.right <= rootBounds.right)
            assertTrue(pollenBounds.top >= labelBounds.bottom || pollenBounds.left >= labelBounds.right)
        }
    }

    @Test
    fun calendarLegendShowsAllThreePollenLevelsAndWrapsAtLargeText() {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ET,
                LocalDensity provides Density(density = 1f, fontScale = 2f)
            ) {
                MaterialTheme {
                    Box(Modifier.width(240.dp).testTag("calendar-legend-root")) {
                        CalendarLegend()
                    }
                }
            }
        }

        val rootBounds = composeRule.onNodeWithTag("calendar-legend-root").fetchSemanticsNode().boundsInRoot
        val labelBounds = listOf("pollen_low", "pollen_mod", "pollen_high").map { key ->
            val label = AppStrings.get("calendar.legend.$key", AppLanguage.ET)
            val bounds = composeRule.onNodeWithText(label).assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
            assertTrue("$label overflows the legend", bounds.right <= rootBounds.right)
            assertTrue("$label is squeezed", bounds.width > 0f)
            bounds
        }
        assertTrue(labelBounds.map { it.top }.distinct().size > 1)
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
                                name = "Cetirizine",
                                isCustom = false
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
        composeRule.onNodeWithContentDescription("Cetirizine", substring = true).assertExists()
    }

    @Test
    fun markedPollenDayRemainsVisibleAtLargeTextAndMinimumWidth() {
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 2f)) {
                MaterialTheme {
                    SymptomDayCell(
                        day = CalendarDay(
                            dateStr = "2026-09-03",
                            dayNum = 3,
                            pollenMaxSeverity = PollenSeverity.HIGH
                        ),
                        isMarked = true,
                        modifier = Modifier.width(48.dp),
                        onClick = {},
                        onLongClick = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("symptom-day-2026-09-03").assertIsDisplayed()
        composeRule.onNodeWithTag(MARKED_DAY_DOT_TAG, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun theKeyboardOpensThePersonMenuMovesBetweenRowsAndChooses() {
        val chosen = mutableListOf<String?>()
        showDiaryHeader(noOpCalendarActions().copy(onPersonTargetChanged = { chosen += it }))
        val keys = InstrumentationRegistry.getInstrumentation()
        keys.setInTouchMode(false)

        composeRule.onNodeWithContentDescription("Person 🦊 Mari").requestFocus()
        keys.sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER)
        composeRule.onNodeWithTag("context-menu").assertIsDisplayed()
        moveFocusTo("🐻 Child, linked child, not selected")
        keys.sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER)

        composeRule.onNodeWithTag("context-menu").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(listOf<String?>("child-1"), chosen) }
        composeRule.onNodeWithContentDescription("Person 🦊 Mari").assertIsFocused()

        keys.sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER)
        composeRule.onNodeWithTag("context-menu").assertIsDisplayed()
        keys.sendKeyDownUpSync(KeyEvent.KEYCODE_ESCAPE)
        composeRule.onNodeWithTag("context-menu").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, chosen.size) }
        keys.setInTouchMode(true)
    }

    @Test
    fun aTapOnADayOutsideAnOpenMenuOnlyClosesTheMenu() {
        val touched = mutableListOf<String>()
        showDiaryHeader(
            noOpCalendarActions().copy(
                onSymptomDayTap = { day, _ -> touched += day },
                onToggleSymptomMark = { day, _, _ -> touched += day },
                onPersonTargetChanged = { touched += "person" }
            )
        )
        val day = composeRule.onNodeWithTag("symptom-day-2026-09-03")
        val bounds = day.fetchSemanticsNode().boundsInWindow
        composeRule.onNodeWithContentDescription("Person 🦊 Mari").performClick()
        composeRule.onNodeWithTag("context-menu").assertIsDisplayed()

        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("input tap ${bounds.center.x.toInt()} ${(bounds.bottom - 2).toInt()}").close()
        composeRule.waitUntil(MENU_TIMEOUT_MS) { composeRule.onAllNodesWithTag("context-menu").fetchSemanticsNodes().isEmpty() }
        composeRule.runOnIdle { assertEquals(emptyList<String>(), touched) }

        day.performClick()
        composeRule.runOnIdle { assertEquals(listOf("2026-09-03"), touched) }
    }

    private fun moveFocusTo(row: String) {
        repeat(MENU_ROWS) {
            val focused = composeRule.onNodeWithContentDescription(row).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused)
            if (focused == true) return
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithContentDescription(row).assertIsFocused()
    }

    private fun showDiaryHeader(actions: CalendarSectionActions) = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
            MaterialTheme {
                CalendarSectionView(
                    state = symptomCalendarState("2026-09-03", SymptomMark(date = "2026-09-03")).copy(
                        activeProfile = UserProfile(nickname = "Mari", avatar = "🦊"),
                        linkedChildren = listOf(LinkedChild("child-1", "Child", "🐻", 0))
                    ),
                    actions = actions
                )
            }
        }
    }

    private fun symptomCalendarState(date: String, mark: SymptomMark) = CalendarSectionState(
        calendarState = CalendarUiState.Ready(
            year = 2026,
            month = 9,
            monthLabel = "September 2026",
            days = listOf(CalendarDay(dateStr = date, dayNum = 3))
        ),
        selectedDay = null,
        activeSubTab = DiarySubTab.SYMPTOM,
        isInactive = false,
        isSymptomTabReadOnly = false,
        activeTargetUid = null,
        activeTargetName = null,
        showOwnData = true,
        remoteOwnSymptomDates = emptySet(),
        rawRemoteOwnSymptomMarks = emptyList(),
        activeChildSymptomMarks = emptyList(),
        activeRemoteDiaryDates = emptySet(),
        activeRemoteSymptomIconsByDate = emptyMap(),
        activeRemoteQuickMarksByDate = emptyMap(),
        activeRemoteDiaryDetails = emptyList(),
        activeRemoteQuickMarks = emptyList(),
        activeRemoteMedicationEntries = emptyList(),
        activeRemoteMedicationRecords = emptyList(),
        activeRemoteMedicationTakenLogs = emptyList(),
        mergedEntries = emptyList(),
        mergedMedications = emptyList(),
        mergedRemoteRecordMap = emptyMap(),
        localEntryIds = emptySet(),
        mergedTakenIds = emptySet(),
        currentDay = date,
        useRemoteOwnData = false,
        showMedicationPicker = false,
        editingEntryId = null,
        selectedDateForEntry = null,
        showDayMedicationsDialog = false,
        selectedDateStr = null,
        showManageTakenLogs = false,
        selectedChildUid = null,
        selectedDependentId = null,
        localMarkedDates = setOf(date),
        localMarks = listOf(mark),
        allMedicationDates = emptyList(),
        medicationTakenLogs = emptyList(),
        allSymptoms = emptyList(),
        customIcons = emptyList(),
        linkedChildren = emptyList(),
        dependents = emptyList(),
        activeProfile = UserProfile(),
        selectedContext = SelectedAppContext()
    )

    private fun noOpCalendarActions() = CalendarSectionActions(
        onNavigateMonth = {},
        onNavigateToMonth = { _, _ -> },
        onDayTap = {},
        onSubTabChanged = {},
        onSymptomDayTap = { _, _ -> },
        onDeleteRemoteSymptomMark = { _, _, _, _ -> },
        onSymptomDayLongPress = { _, _, _, _ -> false },
        onToggleSymptomMark = { _, _, _ -> },
        onUpdateSymptomMarkNote = { _, _, _, _, _ -> },
        onUpdateRemoteOwnMark = { false },
        onMarkMedicationTaken = {},
        onMarkMedicationTakenOnDate = { _, _ -> },
        onUnmarkMedicationTaken = {},
        onUnmarkMedicationTakenOnDate = { _, _, _ -> },
        onEditMedicationEntry = { _, _ -> },
        onDeleteMedicationEntry = {},
        onAddMedicationEntry = {},
        onSaveMedicationEntry = {},
        onAddCustomMedication = {},
        onDismissMedicationPicker = {},
        onDayMedicationsTap = {},
        onDismissDayMedications = {},
        onManageTakenLogsTap = {},
        onDismissManageTakenLogs = {},
        onDismissDiarySheet = {},
        onLanguageChanged = {},
        onPersonTargetChanged = {},
        onSelectedStationChanged = {},
        onAddCustomSymptom = { _, _ -> },
        onAddCustomIcon = {},
        onUpdateSymptomRecord = {},
        onDeleteSymptomRecord = {},
        onUpdateMedicationRecord = {},
        onDeleteMedicationRecord = {},
        onSaveDiaryEntry = { _, _, _ -> },
        onDeleteDiaryEntry = {},
        onQuickMarkInserted = {},
        onQuickMarkDeleted = {},
        onQuickMarkUpdated = { _, _, _ -> },
        quickMarkStartHour = { 12 },
        currentPersonKey = { null },
        onDeleteAllTakenLogsInRange = { _, _, _ -> },
        onLoadTakenLogsForEntryInRange = { _, _, _ -> emptyList() }
    )

    private fun outsideDialogCoordinates(view: View): FloatArray {
        val location = IntArray(2).also(view::getLocationOnScreen)
        val display = view.resources.displayMetrics
        return when {
            location[0] > 1 -> floatArrayOf(location[0] - 1f, location[1] + view.height / 2f)
            location[0] + view.width + 1 < display.widthPixels ->
                floatArrayOf(location[0] + view.width + 1f, location[1] + view.height / 2f)
            location[1] > 1 -> floatArrayOf(location[0] + view.width / 2f, location[1] - 1f)
            else -> floatArrayOf(location[0] + view.width / 2f, location[1] + view.height + 1f)
        }
    }

    private companion object {
        const val MENU_TIMEOUT_MS = 5_000L
        const val MENU_ROWS = 3
    }
}
