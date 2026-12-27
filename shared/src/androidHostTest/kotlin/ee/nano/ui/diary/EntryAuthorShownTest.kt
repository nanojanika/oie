package ee.nano.ui.diary

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp-port")
class EntryAuthorShownTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val childView = EntryAuthors.of(
        ownUid = CHILD, ownNickname = "Mari", children = emptyList(),
        parents = listOf(LinkedParent(uid = PARENT, nickname = "Ema", avatar = "👩"))
    )

    private fun show(content: @Composable () -> Unit) = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET, LocalEntryAuthors provides childView) {
            PollenPreviewTheme { ProvideAppWindow { content() } }
        }
    }

    private fun authorLine() = composeRule.onNodeWithTag(ENTRY_AUTHOR_TAG, useUnmergedTree = true)

    private fun noAuthorLine() {
        assertEquals(0, composeRule.onAllNodesWithTag(ENTRY_AUTHOR_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Sisestas:", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    private fun showEntry(existing: DiaryEntry?) = show {
        DiaryEntrySheet(
            initialData = DiaryInitialData(
                dateStr = DAY, displayDate = "17.10.2026", existingEntry = existing,
                initialSelectedSymptoms = emptyMap(), initialAllergens = emptyList(), pollenSummary = emptyList()
            ),
            allSymptoms = emptyList(), customIcons = emptyList(), onSave = { _, _, _ -> }, onDelete = {},
            onQuickMarkInserted = {}, onQuickMarkDeleted = {}, onQuickMarkUpdated = { _, _, _ -> },
            currentPersonKey = { null }, quickMarkStartHour = { 12 }, onAddCustomSymptom = { _, _ -> }, onAddCustomIcon = {},
            onUpdateSymptomRecord = {}, onDeleteSymptomRecord = {}, onDismiss = {},
            personLabel = "Mari"
        )
    }

    private fun showCourse(initial: MedicationEntry?) = show {
        MedicationPickerSheet(
            medications = listOf(MedicationRecord(id = 7L, name = "Proovirohi", isCustom = true)),
            initialEntry = initial, targetPersonName = "Mari",
            onSave = {}, onAddCustomMedication = {}, onDismiss = {}
        )
    }

    @Test
    fun `the diary entry dialog shows who made the entry`() {
        showEntry(DiaryEntry(id = 3L, date = DAY, authorUid = PARENT))

        authorLine().assertTextEquals("Sisestas: Ema")
    }

    @Test
    fun `a new diary entry and one from before the change show no author`() {
        showEntry(null)
        noAuthorLine()
    }

    @Test
    fun `an old diary entry shows no author`() {
        showEntry(DiaryEntry(id = 3L, date = DAY))

        noAuthorLine()
    }

    @Test
    fun `the course form shows who made the course when it is opened for editing`() {
        showCourse(MedicationEntry(id = 9L, medicationId = 7L, startDate = DAY, authorUid = PARENT))

        authorLine().assertTextEquals("Sisestas: Ema")
    }

    @Test
    fun `a new course and one from before the change show no author`() {
        showCourse(null)
        noAuthorLine()
    }

    @Test
    fun `an old course shows no author`() {
        showCourse(MedicationEntry(id = 9L, medicationId = 7L, startDate = DAY))

        noAuthorLine()
    }

    private companion object {
        const val CHILD = "kid"
        const val PARENT = "parent"
        const val DAY = "2026-10-17"
    }
}
