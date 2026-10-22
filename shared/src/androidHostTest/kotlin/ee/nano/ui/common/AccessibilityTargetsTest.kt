package ee.nano.ui.common

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.model.PREDEFINED_QUICK_MARK_ICONS
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.analysis.ActionBar
import ee.nano.ui.analysis.AnalysisDataUiState
import ee.nano.ui.analysis.EXPORT_SELF_KEY
import ee.nano.ui.analysis.ExportPersonOption
import ee.nano.ui.analysis.ExportSetupSheet
import ee.nano.ui.diary.MedicationCatalogItem
import ee.nano.ui.diary.MedicationListSection
import ee.nano.ui.diary.SingleDayRow
import ee.nano.ui.diary.QuickMarkPicker
import ee.nano.ui.diary.SymptomCatalogItem
import ee.nano.ui.diary.rememberMedicationPickerState
import ee.nano.ui.diary.MedicationPickerState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.hasClickAction
import ee.nano.domain.enum.PollenIndicator
import ee.nano.ui.diary.MedicationDayContent
import ee.nano.ui.diary.NotificationPermissionState
import ee.nano.ui.diary.ReminderPlatformStatus
import ee.nano.ui.diary.ReminderSection
import ee.nano.ui.diary.SYMPTOM_EMOJIS
import ee.nano.ui.diary.SymptomPicker
import ee.nano.ui.diary.courseA11yName
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AccessibilityTargetsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.EN
    private fun text(key: String) = AppStrings.get(key, lang)

    private fun show(content: @Composable () -> Unit) = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides lang) { MaterialTheme { content() } }
    }

    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    @Test
    fun `export person rows are checkboxes named by the person and toggled by a tap on the name`() {
        val toggled = mutableListOf<String>()
        show {
            ExportSetupSheet(
                uiState = AnalysisDataUiState(startDate = "2026-06-01", endDate = "2026-06-07"),
                people = listOf(
                    ExportPersonOption(EXPORT_SELF_KEY, "Ann", isActive = true),
                    ExportPersonOption("child:kid", "Kid", isActive = false)
                ),
                selectedKeys = setOf(EXPORT_SELF_KEY),
                selectedNames = listOf("Ann"),
                fileName = "f.csv",
                exportReady = true,
                onTogglePerson = { toggled += it },
                onDismiss = {},
                onSave = {},
                onShare = {}
            )
        }
        composeRule.onNodeWithText(text("analysis.export_show_advanced")).performClick()

        composeRule.onAllNodes(isToggleable()).assertCountEquals(2)
        composeRule.onNodeWithTag("export-person-$EXPORT_SELF_KEY")
            .assert(hasRole(Role.Checkbox))
            .assert(hasText("Ann", substring = true))
            .assertIsOn()
            .assertHeightIsAtLeast(MIN_TOUCH_TARGET)
        composeRule.onNodeWithText("Kid").performScrollTo().assert(hasRole(Role.Checkbox)).assertIsOff().performClick()

        composeRule.runOnIdle { assertEquals(listOf("child:kid"), toggled) }
    }

    @Test
    fun `the single-day row is a switch named by its label and keeps the end date and status rule`() {
        lateinit var state: MedicationPickerState
        show {
            state = rememberMedicationPickerState(emptyList())
            Column { SingleDayRow(state) }
        }
        val row = composeRule.onNodeWithText(text("med.picker.single_day"))
        row.assert(hasRole(Role.Switch)).assertIsOff().assertHeightIsAtLeast(MIN_TOUCH_TARGET)
        composeRule.onAllNodes(isToggleable()).assertCountEquals(1)

        row.performClick()
        composeRule.runOnIdle {
            assertTrue(state.isSingleDay.value)
            assertEquals(state.startDate.value, state.endDate.value)
            assertEquals(MedicationStatus.ACTIVE, state.status.value)
        }
        row.assertIsOn().performClick()
        composeRule.runOnIdle {
            assertEquals(false, state.isSingleDay.value)
            assertEquals(null, state.endDate.value)
        }
    }

    @Test
    fun `catalog row buttons are 48 dp and named after their row`() {
        show {
            Column {
                MedicationCatalogItem(MedicationRecord(id = 1, name = "Mymed", isCustom = true), onEdit = {}, onDelete = {})
                SymptomCatalogItem(SymptomRecord(id = 2, nameEt = "Mysym", icon = "🌀", isCustom = true), onEdit = {}, onDelete = {})
            }
        }
        listOf(
            "${text("catalog.edit_medication")}: Mymed",
            "${text("action.delete")}: Mymed",
            "${text("catalog.edit_symptom")}: Mysym",
            "${text("action.delete")}: Mysym"
        ).forEach { label -> composeRule.onNodeWithContentDescription(label).assertIconButtonTarget() }
        assertPitchAtLeastTarget("${text("catalog.edit_medication")}: Mymed", "${text("action.delete")}: Mymed")
        assertPitchAtLeastTarget("${text("catalog.edit_symptom")}: Mysym", "${text("action.delete")}: Mysym")
    }

    @Test
    fun `course row buttons are 48 dp and name the course`() {
        val med = MedicationRecord(id = 1, name = "Mymed", isCustom = true)
        val entry = MedicationEntry(id = 5, medicationId = 1, startDate = "2026-05-01")
        show {
            MedicationListSection(entries = listOf(entry), medications = listOf(med), onEdit = {}, onDelete = {}, onAdd = {}, today = "2026-05-03")
        }
        val course = courseA11yName("Mymed", entry, MedicationStatus.ACTIVE, lang)
        assertEquals("Mymed, ${MedicationStatus.ACTIVE.label(lang)}, ${DateUtils.formatFullDate("2026-05-01", lang)}", course)
        composeRule.onNodeWithContentDescription("${text("action.delete")}: $course").assertIconButtonTarget()
        composeRule.onNodeWithContentDescription("${text("action.edit")}: $course").assertIconButtonTarget()
        assertPitchAtLeastTarget("${text("action.delete")}: $course", "${text("action.edit")}: $course")
    }

    @Test
    fun `compact chart buttons keep 48 dp`() {
        show { ActionBar(onExport = {}, zoomLevel = 2f, compactHeight = true) }
        listOf("analysis.zoom_out", "analysis.zoom_in", "analysis.csv_export").forEach { key ->
            composeRule.onAllNodesWithContentDescription(text(key)).assertCountEquals(1)
            composeRule.onNodeWithContentDescription(text(key)).assertIconButtonTarget()
        }
        composeRule.onNodeWithText("×2.0").assertHeightIsAtLeast(40.dp).assertTouchTargetIsAtLeast(MIN_TOUCH_TARGET)
    }

    @Test
    fun `quick-mark emojis are radio buttons with 48 dp targets that do not overlap`() {
        show { QuickMarkPicker(customIcons = emptyList(), onAddCustomIcon = {}, onPick = { _, _, _ -> }, onDismiss = {}, startHour = { 12 }) }
        val first = composeRule.onNodeWithTag("quickmark-emoji-${PREDEFINED_QUICK_MARK_ICONS[0]}")
        val second = composeRule.onNodeWithTag("quickmark-emoji-${PREDEFINED_QUICK_MARK_ICONS[1]}")
        first.assert(hasRole(Role.RadioButton)).assertIsNotSelected().assertTouchTargetIsAtLeast(MIN_TOUCH_TARGET)
        val pitch = second.fetchSemanticsNode().boundsInRoot.left - first.fetchSemanticsNode().boundsInRoot.left
        assertTrue("emoji pitch ${pitch}px", pitch >= with(composeRule.density) { MIN_TOUCH_TARGET.toPx() } - 0.5f)
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)).assertExists()

        first.performClick()
        first.assertIsSelected()
        first.performClick()
        first.assertIsSelected()
    }

    @Test
    fun `symptom emojis are a radio group of 48 dp targets`() {
        show {
            SymptomPicker(
                allSymptoms = listOf(SymptomRecord(id = 7, nameEt = "Minu", icon = "🌀", isCustom = true)),
                selectedSymptoms = emptyMap(),
                onToggle = { _, _ -> },
                onAddCustom = { _, _ -> },
                onEditCustom = {},
                onDeleteCustom = {}
            )
        }
        composeRule.onNodeWithTag("symptom-edit-7").performClick()
        val first = composeRule.onNodeWithTag("symptom-emoji-${SYMPTOM_EMOJIS[0]}")
        val second = composeRule.onNodeWithTag("symptom-emoji-${SYMPTOM_EMOJIS[1]}")
        first.assert(hasRole(Role.RadioButton)).assertIsNotSelected().assertTouchTargetIsAtLeast(MIN_TOUCH_TARGET)
        val pitch = second.fetchSemanticsNode().boundsInRoot.left - first.fetchSemanticsNode().boundsInRoot.left
        assertTrue("emoji pitch ${pitch}px", pitch >= with(composeRule.density) { MIN_TOUCH_TARGET.toPx() } - 0.5f)
        first.performClick()
        first.assertIsSelected()
    }

    @Test
    fun `the reminder row is a switch named by its label, and a tap on the label asks for permission`() {
        var requests = 0
        val platform = ReminderPlatformStatus(false, false, false, true)
        show {
            Column {
                ReminderSection(
                    state = rememberMedicationPickerState(emptyList()),
                    permission = NotificationPermissionState(remember { mutableStateOf(false) }) { platform },
                    onRequestPermission = { requests++ },
                    onShowRationale = {},
                    onOpenNotificationSettings = {},
                    onOpenAlarmSettings = {}
                )
            }
        }
        composeRule.onAllNodes(isToggleable()).assertCountEquals(1)
        composeRule.onNodeWithText(text("med.picker.enable_reminder"))
            .assert(hasRole(Role.Switch)).assertIsOff().assertHeightIsAtLeast(MIN_TOUCH_TARGET)
            .performClick()
        composeRule.runOnIdle { assertEquals(1, requests) }
    }

    @Test
    fun `day-sheet course buttons are 48 dp and name the course`() {
        val med = MedicationRecord(id = 1, name = "Mymed", isCustom = true)
        val entry = MedicationEntry(id = 5, medicationId = 1, startDate = "2026-05-01", endDate = "2026-05-10")
        show {
            MedicationDayContent(
                dateStr = "2026-05-03", entries = listOf(entry), medications = mapOf(1L to med),
                localEntryIds = setOf(5L), takenEntryIds = emptySet(), onMarkTaken = {}, onUnmarkTaken = {},
                onEdit = {}, onDelete = {}, lang = lang, today = "2026-05-03"
            )
        }
        val course = courseA11yName("Mymed", entry, MedicationStatus.ACTIVE, lang)
        composeRule.onNodeWithContentDescription("${text("action.delete")}: $course").assertIconButtonTarget()
        composeRule.onNodeWithContentDescription("${text("action.edit")}: $course").assertIconButtonTarget()
        assertPitchAtLeastTarget("${text("action.delete")}: $course", "${text("action.edit")}: $course")
        composeRule.onNodeWithText(text("med.mark_taken"), substring = true).assertHeightIsAtLeast(40.dp)
    }

    @Test
    fun `species and sum menu items read as checkboxes with their state`() {
        val toggled = mutableListOf<String>()
        show {
            Column {
                CheckboxMenuItem(PollenIndicator.BIRCH.displayName(lang), checked = true) { toggled += "birch" }
                CheckboxMenuItem(PollenIndicator.GRASS.displayName(lang), checked = false) { toggled += "grass" }
                CheckboxMenuItem(text("analysis.sum_total"), checked = false) { toggled += "sum" }
            }
        }
        val menuItem = hasRole(Role.Checkbox) and SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)
        composeRule.onNode(hasText(PollenIndicator.BIRCH.displayName(lang), substring = true) and menuItem)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
        composeRule.onNode(hasText(PollenIndicator.GRASS.displayName(lang), substring = true) and menuItem)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off))
        composeRule.onNode(hasText(text("analysis.sum_total")) and menuItem)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off))
            .performClick()
        composeRule.onAllNodes(isToggleable()).assertCountEquals(3)
        composeRule.runOnIdle { assertEquals(listOf("sum"), toggled) }
    }

    @Test
    fun `checkable symptom menu items read as checkboxes with their state`() {
        show {
            MonitoredSymptomSelector(
                monitoredSymptomIds = setOf(MARKED_DAY_SYMPTOM_ID),
                allSymptoms = listOf(SymptomRecord(id = 3, nameEt = "Nohu", icon = "🤧")),
                onToggleSymptom = {},
                onClearAll = {}
            )
        }
        composeRule.onNodeWithText(text("pollen.marked_day_default")).performClick()

        val menuItem = hasRole(Role.Checkbox) and SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)
        composeRule.onNode(hasText(text("pollen.marked_day_default")) and menuItem)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
        composeRule.onNode(hasText(text("pollen.all_symptoms")) and hasClickAction())
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ToggleableState))
            .assertIsNotSelected()
    }

    private fun SemanticsNodeInteraction.assertIconButtonTarget(): SemanticsNodeInteraction =
        assertWidthIsAtLeast(40.dp).assertHeightIsAtLeast(40.dp).assertTouchTargetIsAtLeast(MIN_TOUCH_TARGET)

    private fun assertPitchAtLeastTarget(firstLabel: String, secondLabel: String) {
        val first = composeRule.onNodeWithContentDescription(firstLabel).fetchSemanticsNode().boundsInRoot
        val second = composeRule.onNodeWithContentDescription(secondLabel).fetchSemanticsNode().boundsInRoot
        val pitch = second.center.x - first.center.x
        assertTrue("button pitch ${pitch}px", pitch >= with(composeRule.density) { MIN_TOUCH_TARGET.toPx() } - 0.5f)
    }

    private fun SemanticsNodeInteraction.assertTouchTargetIsAtLeast(min: Dp): SemanticsNodeInteraction {
        val bounds = fetchSemanticsNode().touchBoundsInRoot
        val minPx = with(composeRule.density) { min.toPx() }
        assertTrue("touch width ${bounds.width}px < $minPx px", bounds.width >= minPx - 0.5f)
        assertTrue("touch height ${bounds.height}px < $minPx px", bounds.height >= minPx - 0.5f)
        return this
    }
}
