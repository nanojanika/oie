package ee.nano.ui.diary

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.TestClock
import ee.nano.ui.common.LocalAppClock
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp-port")
class MedicationStatusDisplayTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val clock = TestClock("2026-05-15T09:00:00Z")
    private val saved = mutableListOf<MedicationEntry>()

    private fun text(key: String) = AppStrings.get(key, AppLanguage.ET)

    private fun show(initialEntry: MedicationEntry) = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET, LocalAppClock provides clock) {
            PollenPreviewTheme {
                ProvideAppWindow {
                    MedicationPickerSheet(
                        medications = listOf(RAVIM),
                        initialEntry = initialEntry,
                        onSave = { saved += it },
                        onAddCustomMedication = {},
                        onDismiss = {}
                    )
                }
            }
        }
    }

    private fun course(start: String, end: String?, status: MedicationStatus = MedicationStatus.ACTIVE) =
        MedicationEntry(id = 5L, medicationId = RAVIM.id, startDate = start, endDate = end, status = status)

    private fun badgeText(): String =
        composeRule.onNode(hasAnyAncestor(hasTestTag(MEDICATION_STATUS_BADGE_TAG)), useUnmergedTree = true).performScrollTo()
            .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

    private fun statusOptionsTappable(): Int = MedicationStatus.entries.sumOf { status ->
        composeRule.onAllNodes(hasText(status.label(AppLanguage.ET)) and hasClickAction()).fetchSemanticsNodes().size
    }

    private fun action(key: String) = composeRule.onNode(hasText(text(key)) and hasClickAction())

    private fun actionShown(key: String) =
        composeRule.onAllNodes(hasText(text(key)) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()

    private fun save() {
        composeRule.onNode(hasText(text("action.save")) and hasClickAction()).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `the status follows the dates in every case`() {
        val cases = listOf(
            Triple("2026-05-01", "2026-05-30", MedicationStatus.ACTIVE),
            Triple("2026-05-01", null, MedicationStatus.ACTIVE),
            Triple("2026-05-01", "2026-05-15", MedicationStatus.ACTIVE),
            Triple("2026-04-01", "2026-05-14", MedicationStatus.COMPLETED),
            Triple("2026-06-01", "2026-06-10", MedicationStatus.PLANNED)
        )
        cases.forEach { (start, end, expected) ->
            val state = pickerState(clock, RAVIM.id, start, end)
            assertEquals("$start..$end", expected, state.statusToSave(state.today()))
            assertFalse("$start..$end", state.isEndedByHand(state.today()))
            assertEquals("$start..$end", expected == MedicationStatus.ACTIVE, state.canEndToday(state.today()))
        }
    }

    @Test
    fun `ending the course today sets the end date to today and completes it and resuming undoes the completion`() {
        val state = pickerState(clock, RAVIM.id, "2026-05-01", "2026-05-30")
        val today = state.today()

        state.endToday(today)

        assertEquals("15.05.2026", state.endDate.value)
        assertEquals(MedicationStatus.COMPLETED, state.statusToSave(today))
        assertTrue(state.isEndedByHand(today))
        assertFalse(state.canEndToday(today))
        assertTrue(state.canResume(today))

        state.resume()

        assertEquals(MedicationStatus.ACTIVE, state.statusToSave(today))
        assertFalse(state.isEndedByHand(today))
        assertEquals("15.05.2026", state.endDate.value)
    }

    @Test
    fun `a single day has neither an end nor a resume action`() {
        val state = pickerState(clock, RAVIM.id, "2026-05-15", "2026-05-15", isSingleDay = true)
        assertFalse(state.canEndToday(state.today()))
        state.status.value = MedicationStatus.COMPLETED
        assertFalse(state.canResume(state.today()))
    }

    @Test
    fun `the sheet shows the status as text that cannot be tapped`() {
        show(course("2026-05-01", "2026-05-30"))

        assertEquals(text("med.status.active"), badgeText())
        assertEquals("no status option is a button", 0, statusOptionsTappable())
        listOf(hasTestTag(MEDICATION_STATUS_BADGE_TAG), hasAnyAncestor(hasTestTag(MEDICATION_STATUS_BADGE_TAG))).forEach { matcher ->
            val node = composeRule.onNode(matcher, useUnmergedTree = true).fetchSemanticsNode()
            assertNull(node.config.getOrNull(SemanticsProperties.Role))
            assertNull(node.config.getOrNull(SemanticsProperties.Selected))
            assertNull(node.config.getOrNull(SemanticsProperties.ToggleableState))
            assertNull(node.config.getOrNull(SemanticsActions.OnClick))
        }
    }

    @Test
    fun `the screen reader reads the label and status and reason as one line of text`() {
        show(course("2026-05-01", "2026-05-30"))

        val merged = composeRule.onNode(hasText(text("med.picker.status")) and hasText(text("med.status.active")))
            .performScrollTo().fetchSemanticsNode()
        assertEquals(
            listOf(text("med.picker.status"), text("med.status.active"), text("med.picker.status_from_dates")),
            merged.config[SemanticsProperties.Text].map { it.text }
        )
        assertNull(merged.config.getOrNull(SemanticsActions.OnClick))
        assertNull(merged.config.getOrNull(SemanticsProperties.Role))
    }

    @Test
    fun `a past end date shows completed with no action`() {
        show(course("2026-04-01", "2026-05-10"))

        assertEquals(text("med.status.completed"), badgeText())
        assertFalse(actionShown("med.picker.end_today"))
        assertFalse(actionShown("med.picker.resume"))
    }

    @Test
    fun `a later start shows planned with no action`() {
        show(course("2026-06-01", "2026-06-10"))

        assertEquals(text("med.status.planned"), badgeText())
        assertFalse(actionShown("med.picker.end_today"))
    }

    @Test
    fun `ending an active course today saves it completed with today as the end`() {
        show(course("2026-05-01", null))

        action("med.picker.end_today").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(text("med.status.completed"), badgeText())
        assertTrue(actionShown("med.picker.resume"))
        save()
        assertEquals(listOf("2026-05-15" to MedicationStatus.COMPLETED), saved.map { it.endDate to it.status })
    }

    @Test
    fun `a course ended by hand says so and can be resumed`() {
        show(course("2026-05-01", "2026-05-30", MedicationStatus.COMPLETED))

        assertEquals(text("med.status.completed"), badgeText())
        composeRule.onNode(hasText(text("med.picker.status_ended_by_hand")), useUnmergedTree = true).assertExists()
        action("med.picker.resume").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(text("med.status.active"), badgeText())
        save()
        assertEquals(listOf("2026-05-30" to MedicationStatus.ACTIVE), saved.map { it.endDate to it.status })
    }

    private companion object {
        val RAVIM = MedicationRecord(id = 21L, name = "Ravim A", icon = "💊", createdAt = 1L)
    }
}
