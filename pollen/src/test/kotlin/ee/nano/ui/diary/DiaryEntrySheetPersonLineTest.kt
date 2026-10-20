package ee.nano.ui.diary

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class DiaryEntrySheetPersonLineTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun show(lang: AppLanguage, personLabel: String?) = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides lang) {
            MaterialTheme {
                DiaryEntrySheet(
                    initialData = DiaryInitialData(
                        dateStr = "2026-10-17",
                        displayDate = "17.10.2026",
                        existingEntry = null,
                        initialSelectedSymptoms = emptyMap(),
                        initialAllergens = emptyList(),
                        pollenSummary = emptyList()
                    ),
                    allSymptoms = emptyList(),
                    customIcons = emptyList(),
                    onSave = { _, _, _ -> },
                    onDelete = {},
                    onQuickMarkInserted = {},
                    onQuickMarkDeleted = {},
                    onQuickMarkUpdated = { _, _, _ -> },
                    currentPersonKey = { null },
                    quickMarkStartHour = { 12 },
                    onAddCustomSymptom = { _, _ -> },
                    onAddCustomIcon = {},
                    onUpdateSymptomRecord = {},
                    onDeleteSymptomRecord = {},
                    onDismiss = {},
                    personLabel = personLabel
                )
            }
        }
    }

    @Test
    fun `the header names the person the entry is for, in Estonian`() {
        show(AppLanguage.ET, "Mari")

        composeRule.onNodeWithText("Päevikusissekanne").assertIsDisplayed()
        composeRule.onNodeWithText("Sisestus: Mari").assertIsDisplayed()
        composeRule.onNodeWithText("17.10.2026").assertIsDisplayed()
    }

    @Test
    fun `the header names the person in English`() {
        show(AppLanguage.EN, "Vanaema")

        composeRule.onNodeWithText("Entry: Vanaema").assertIsDisplayed()
    }

    @Test
    fun `without a label the header has no person line`() {
        show(AppLanguage.ET, null)

        assertTrue(composeRule.onAllNodesWithText("Sisestus:", substring = true).fetchSemanticsNodes().isEmpty())
    }
}
