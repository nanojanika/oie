package ee.nano.ui.diary

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.DefaultClock
import ee.nano.util.LocalAppLanguage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MedicationListSectionReadOnlyTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.ET
    private val takenEntry = MedicationEntry(id = 1L, medicationId = 10L, startDate = DateUtils.daysAgo(DefaultClock(), 2))
    private val openEntry = MedicationEntry(id = 2L, medicationId = 11L, startDate = DateUtils.daysAgo(DefaultClock(), 2))

    @Test
    fun readOnlyListHidesAddDeleteEditAndTakenControls() {
        show(readOnly = true)

        composeRule.onNodeWithText(AppStrings.get("med.add_course", lang)).assertDoesNotExist()
        composeRule.onNodeWithText(AppStrings.get("med.mark_taken", lang)).assertDoesNotExist()
        composeRule.onNodeWithText(AppStrings.get("med.undo_taken", lang)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(AppStrings.get("action.delete", lang), substring = true).assertDoesNotExist()
        composeRule.onAllNodes(hasClickAction() and hasText("Zyrtec", substring = true)).assertCountEquals(0)
        composeRule.onNodeWithText(AppStrings.get("med.taken_today", lang)).assertIsDisplayed()
    }

    @Test
    fun writableListKeepsItsControls() {
        show(readOnly = false)

        composeRule.onNodeWithText(AppStrings.get("med.add_course", lang)).assertIsDisplayed()
        composeRule.onNodeWithText(AppStrings.get("med.mark_taken", lang)).assertIsDisplayed()
        composeRule.onNodeWithText(AppStrings.get("med.undo_taken", lang)).assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription(AppStrings.get("action.delete", lang), substring = true).assertCountEquals(2)
        listOf("Zyrtec", "Aerius").forEach { composeRule.onNode(hasClickAction() and hasText(it, substring = true)).assertIsDisplayed() }
    }

    private fun show(readOnly: Boolean) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    MedicationListSection(
                        entries       = listOf(takenEntry, openEntry),
                        medications   = listOf(
                            MedicationRecord(id = 10L, name = "Zyrtec"),
                            MedicationRecord(id = 11L, name = "Aerius")
                        ),
                        onEdit        = {},
                        onDelete      = {},
                        onAdd         = {},
                        today         = DateUtils.today(DefaultClock()),
                        takenToday    = setOf(takenEntry.id),
                        onMarkTaken   = {},
                        onUnmarkTaken = {},
                        readOnly      = readOnly
                    )
                }
            }
        }
    }
}
