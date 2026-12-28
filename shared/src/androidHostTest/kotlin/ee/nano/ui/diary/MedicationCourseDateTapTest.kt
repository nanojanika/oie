package ee.nano.ui.diary

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp-port")
class MedicationCourseDateTapTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val saved = mutableListOf<MedicationEntry>()

    private fun showCourse() = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET, LocalAppClock provides TestClock("2026-05-15T09:00:00Z")) {
            PollenPreviewTheme {
                ProvideAppWindow {
                    MedicationPickerSheet(
                        medications = listOf(RAVIM_A),
                        initialDate = "2026-05-04",
                        onSave = { saved += it },
                        onAddCustomMedication = {},
                        onDismiss = {}
                    )
                }
            }
        }
    }

    private fun openPicker(index: Int) {
        composeRule.onAllNodes(hasContentDescription(AppStrings.get("med.picker.pick_date", AppLanguage.ET)))[index]
            .performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun tapDay(text: String) {
        composeRule.onNode(hasContentDescription(", $text", substring = true) and hasClickAction() and !hasSetTextAction()).performClick()
        composeRule.waitForIdle()
    }

    private fun fieldShows(display: String) = composeRule.onAllNodes(hasSetTextAction() and hasText(display)).fetchSemanticsNodes().size == 1

    private fun pickerOpen() =
        composeRule.onAllNodes(hasText(AppStrings.get("datepicker.cancel", AppLanguage.ET))).fetchSemanticsNodes().isNotEmpty()

    private fun okShown() =
        composeRule.onAllNodes(hasText(AppStrings.get("datepicker.ok", AppLanguage.ET)) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()

    private fun chooseMedication() {
        composeRule.onNode(hasText("Ravim A", substring = true) and hasClickAction()).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun save() {
        composeRule.onNode(hasText(AppStrings.get("action.save", AppLanguage.ET)) and hasClickAction()).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `a course from one day to another takes one day tap per date and nothing is saved before save`() {
        showCourse()

        openPicker(0)
        assertTrue(pickerOpen())
        assertFalse("no ok in the calendar", okShown())
        tapDay("6. mai 2026")
        assertTrue(fieldShows("06.05.2026"))
        assertFalse(pickerOpen())

        openPicker(1)
        tapDay("20. mai 2026")
        assertTrue(fieldShows("20.05.2026"))
        assertFalse(pickerOpen())
        assertTrue("a date tap saved $saved", saved.isEmpty())

        chooseMedication()
        save()
        assertEquals(listOf("2026-05-06" to "2026-05-20"), saved.map { it.startDate to it.endDate })
        val defaults = pickerState(TestClock("2026-05-15T09:00:00Z"), RAVIM_A.id, "2026-05-06", "2026-05-20")
        assertEquals(inlineCourseEntry(defaults, null).copy(createdAt = 0L), saved.single().copy(createdAt = 0L))
    }

    @Test
    fun `a single-day course takes one day tap and ends on that day`() {
        showCourse()
        composeRule.onNode(hasText(AppStrings.get("med.picker.single_day", AppLanguage.ET)) and hasClickAction()).performScrollTo().performClick()

        openPicker(0)
        tapDay("10. mai 2026")
        assertTrue(fieldShows("10.05.2026"))
        assertTrue(saved.isEmpty())

        chooseMedication()
        save()
        assertEquals(listOf("2026-05-10" to "2026-05-10"), saved.map { it.startDate to it.endDate })
    }

    private companion object {
        val RAVIM_A = MedicationRecord(id = 21L, name = "Ravim A", icon = "💊", createdAt = 1L)
    }
}
