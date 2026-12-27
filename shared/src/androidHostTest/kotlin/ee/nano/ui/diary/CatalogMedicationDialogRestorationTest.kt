package ee.nano.ui.diary

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.model.MedicationRecord
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class CatalogMedicationDialogRestorationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.EN
    private val first = MedicationRecord(id = 1, name = "Esimene", isCustom = true)
    private val second = MedicationRecord(id = 2, name = "Teine", dosage = "1 tab", isCustom = true)

    @Test
    fun `the add dialog's typed name, dosage and category survive and are what Save adds`() {
        val added = mutableListOf<MedicationRecord>()
        val tester = StateRestorationTester(composeRule)
        tester.setContent { Catalog(listOf(first), onAdd = { added += it }) }

        composeRule.onNodeWithText(s("catalog.add_medication")).performClick()
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Ninasprei")
        composeRule.onAllNodes(hasSetTextAction())[1].performTextInput("2 pihustust")
        composeRule.onNodeWithText(categoryChip(MedicationCategory.CORTICOSTEROID)).performClick()

        tester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText(s("med.custom.title")).assertExists()
        composeRule.onAllNodes(hasSetTextAction())[0].assertTextContains("Ninasprei")
        composeRule.onAllNodes(hasSetTextAction())[1].assertTextContains("2 pihustust")
        composeRule.onNodeWithText(categoryChip(MedicationCategory.CORTICOSTEROID)).assertIsSelected()
        composeRule.onNodeWithText(s("action.save")).performClick()

        composeRule.runOnIdle {
            val record = added.single()
            assertEquals("Ninasprei", record.name)
            assertEquals("2 pihustust", record.dosage)
            assertEquals(MedicationCategory.CORTICOSTEROID, record.category)
        }
    }

    @Test
    fun `an open edit dialog reopens for the same record with the typed name`() {
        val updated = mutableListOf<MedicationRecord>()
        val tester = StateRestorationTester(composeRule)
        tester.setContent { Catalog(listOf(first, second), onUpdate = { updated += it }) }

        composeRule.onNode(hasClickAction() and hasText(second.name, substring = true)).performClick()
        composeRule.onAllNodes(hasSetTextAction())[0].performTextClearance()
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Teine uus")

        tester.emulateSavedInstanceStateRestore()

        composeRule.onAllNodes(hasSetTextAction())[0].assertTextContains("Teine uus")
        composeRule.onAllNodes(hasSetTextAction())[1].assertTextContains("1 tab")
        composeRule.onNodeWithText(s("action.save")).performClick()

        composeRule.runOnIdle {
            val record = updated.single()
            assertEquals(second.id, record.id)
            assertEquals("Teine uus", record.name)
        }
    }

    @Test
    fun `a restored edit id whose record is gone shows no dialog`() {
        var shown = listOf(first, second)
        val tester = StateRestorationTester(composeRule)
        tester.setContent { Catalog(shown) }

        composeRule.onNode(hasClickAction() and hasText(second.name, substring = true)).performClick()
        composeRule.onNodeWithText(s("action.save")).assertExists()

        shown = listOf(first)
        tester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText(s("action.save")).assertDoesNotExist()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
    }

    @Composable
    private fun Catalog(
        medications: List<MedicationRecord>,
        onAdd: (MedicationRecord) -> Unit = {},
        onUpdate: (MedicationRecord) -> Unit = {}
    ) {
        CompositionLocalProvider(LocalAppLanguage provides lang) {
            MaterialTheme {
                MedicationCatalogSection(
                    medications = medications,
                    onAdd = onAdd,
                    onUpdate = onUpdate,
                    onDelete = {}
                )
            }
        }
    }

    private fun categoryChip(category: MedicationCategory) = "${category.icon} ${category.label(lang)}"

    private fun s(key: String) = AppStrings.get(key, lang)
}
