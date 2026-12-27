package ee.nano.ui.diary

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SymptomRecord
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
class DiaryEntrySheetRestorationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.ET
    private val symptom = SymptomRecord(id = 7, nameEt = "Testsümptom", icon = "🧪")
    private val chip = "${symptom.icon} ${symptom.nameEt}"

    @Test
    fun `typed notes, the time slot and picked symptoms survive and are what Save writes`() {
        val saved = mutableListOf<Pair<DiaryEntry, List<DiarySymptom>>>()
        val tester = StateRestorationTester(composeRule)
        tester.setContent { Sheet(day("2026-05-04")) { entry, symptoms -> saved += entry to symptoms } }

        composeRule.onNode(hasSetTextAction()).performScrollTo().performTextInput("Silmad sügelesid")
        composeRule.onNodeWithText(TimeSlot.EVENING.label(lang)).performScrollTo().performClick()
        composeRule.onNode(hasText(chip) and hasClickAction()).performScrollTo().performClick()

        tester.emulateSavedInstanceStateRestore()

        composeRule.onNode(hasSetTextAction()).assertTextContains("Silmad sügelesid")
        composeRule.onNodeWithText(TimeSlot.EVENING.label(lang)).assertIsSelected()
        composeRule.onNode(hasText(chip) and hasClickAction()).assertIsSelected()
        composeRule.onNodeWithText(AppStrings.get("entry.save", lang)).performClick()

        composeRule.runOnIdle {
            val (entry, symptoms) = saved.single()
            assertEquals("2026-05-04", entry.date)
            assertEquals("Silmad sügelesid", entry.notes)
            assertEquals(TimeSlot.EVENING, entry.timeSlot)
            assertEquals(listOf(symptom.id), symptoms.map { it.symptomId })
            assertEquals(3, symptoms.single().severity)
        }
    }

    @Test
    fun `a draft saved on one day is not restored onto another day's sheet`() {
        var shownDay = day("2026-05-04")
        val tester = StateRestorationTester(composeRule)
        tester.setContent { Sheet(shownDay) { _, _ -> } }

        composeRule.onNode(hasSetTextAction()).performScrollTo().performTextInput("Vale päev")
        composeRule.onNode(hasText(chip) and hasClickAction()).performScrollTo().performClick()

        shownDay = day("2026-05-05")
        tester.emulateSavedInstanceStateRestore()

        composeRule.onNode(hasSetTextAction()).assert(!hasText("Vale päev", substring = true))
        composeRule.onNode(hasText(chip) and hasClickAction()).assertIsNotSelected()
    }

    @Test
    fun `the symptom saver keeps pick order and unrated symptoms`() {
        val picked = linkedMapOf<Long, Int?>(9L to null, 2L to 4, 5L to 1)
        val saved = with(SelectedSymptomsSaver) { SaverScope { true }.save(mutableStateOf<Map<Long, Int?>>(picked)) }!!

        val restored = SelectedSymptomsSaver.restore(saved)!!.value

        assertEquals(picked.toList(), restored.toList())
    }

    @Composable
    private fun Sheet(data: DiaryInitialData, onSave: (DiaryEntry, List<DiarySymptom>) -> Unit) {
        CompositionLocalProvider(LocalAppLanguage provides lang) {
            MaterialTheme {
                DiaryEntrySheet(
                    initialData = data,
                    allSymptoms = listOf(symptom),
                    customIcons = emptyList(),
                    onSave = { entry, symptoms, _ -> onSave(entry, symptoms) },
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
                    onDismiss = {}
                )
            }
        }
    }

    private fun day(date: String) = DiaryInitialData(
        dateStr = date,
        displayDate = date,
        existingEntry = null,
        initialSelectedSymptoms = emptyMap(),
        initialAllergens = emptyList(),
        pollenSummary = emptyList()
    )
}
