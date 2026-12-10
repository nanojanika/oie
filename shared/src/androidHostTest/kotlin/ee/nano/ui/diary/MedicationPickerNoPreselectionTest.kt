package ee.nano.ui.diary

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp-port")
class MedicationPickerNoPreselectionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val saved = mutableListOf<MedicationEntry>()

    private fun show(initialEntry: MedicationEntry? = null) = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET, LocalAppClock provides TestClock("2026-05-15T09:00:00Z")) {
            PollenPreviewTheme {
                ProvideAppWindow {
                    MedicationPickerSheet(
                        medications = listOf(RAVIM_A, RAVIM_B),
                        initialEntry = initialEntry,
                        initialDate = "2026-05-04".takeIf { initialEntry == null },
                        onSave = { saved += it },
                        onAddCustomMedication = {},
                        onDismiss = {}
                    )
                }
            }
        }
    }

    private fun chip(name: String) = composeRule.onNode(hasText(name, substring = true) and hasClickAction())

    private fun save() {
        composeRule.onNode(hasText(AppStrings.get("action.save", AppLanguage.ET)) and hasClickAction()).performClick()
        composeRule.waitForIdle()
    }

    private fun choiceShown() =
        composeRule.onAllNodes(hasText("Vali ravim")).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `a new course starts with no medication chosen and asks for one`() {
        show()

        chip("Ravim A").assertIsNotSelected()
        chip("Ravim B").assertIsNotSelected()
        assertTrue("the picker says to choose a medication", choiceShown())
    }

    @Test
    fun `saving a new course without a medication saves nothing and asks for a medication`() {
        show()

        save()

        assertTrue("saved $saved", saved.isEmpty())
        assertTrue(choiceShown())
        chip("Ravim B").performScrollTo().performClick()
        save()
        assertEquals(listOf(RAVIM_B.id), saved.map { it.medicationId })
    }

    @Test
    fun `editing a course keeps its saved medication chosen`() {
        show(MedicationEntry(id = 5L, medicationId = RAVIM_B.id, startDate = "2026-05-01", endDate = "2026-05-20"))

        chip("Ravim B").assertIsSelected()
        chip("Ravim A").assertIsNotSelected()
        save()
        assertEquals(listOf(RAVIM_B.id), saved.map { it.medicationId })
    }

    @Test
    fun `the add new button comes before every medication`() {
        show()

        val add = composeRule.onNode(hasText(AppStrings.get("med.picker.add_new", AppLanguage.ET)) and hasClickAction())
            .fetchSemanticsNode().boundsInRoot
        val first = chip("Ravim A").fetchSemanticsNode().boundsInRoot
        assertTrue("add $add, first medication $first", add.top < first.top || (add.top == first.top && add.left < first.left))
    }

    @Test
    fun `the opening medication is the saved one or none`() {
        assertEquals(NO_MEDICATION_CHOSEN, openingMedicationId(null))
        assertEquals(22L, openingMedicationId(MedicationEntry(id = 1L, medicationId = 22L, startDate = "2026-05-01")))
    }

    private companion object {
        val RAVIM_A = MedicationRecord(id = 21L, name = "Ravim A", icon = "💊", createdAt = 1L)
        val RAVIM_B = MedicationRecord(id = 22L, name = "Ravim B", icon = "💊", createdAt = 1L)
    }
}
