package ee.nano.ui.common

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.diary.MedicationCatalogItem
import ee.nano.ui.diary.MedicationDayContent
import ee.nano.ui.diary.MedicationListSection
import ee.nano.ui.diary.SymptomCatalogItem
import ee.nano.ui.settings.DependentPersonRow
import ee.nano.ui.settings.LinkedChildRow
import ee.nano.ui.theme.PollenPreviewTheme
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
class RowOpensOnTapTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.ET
    private val med = MedicationRecord(id = 1, name = "Mymed", isCustom = true)
    private val course = MedicationEntry(id = 5, medicationId = 1, startDate = "2026-05-01", endDate = "2026-05-10")
    private var opened = 0
    private var deleted = 0
    private var taken = 0

    private fun show(content: @Composable () -> Unit) = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides lang) { PollenPreviewTheme { Column { content() } } }
    }

    private fun assertRowOpens(name: String, actionKey: String) {
        composeRule.onNodeWithText(name, substring = true, useUnmergedTree = true).performClick()
        composeRule.runOnIdle { assertEquals("a tap on the name", 1, opened) }
        val row = composeRule.onNode(hasClickAction() and hasText(name, substring = true))
        row.performTouchInput { click(centerLeft.copy(x = left + 2f)) }
        composeRule.runOnIdle { assertEquals("a tap at the row's edge", 2, opened) }
        val semantics = row.fetchSemanticsNode().config
        assertEquals(Role.Button, semantics.getOrNull(SemanticsProperties.Role))
        assertEquals(AppStrings.get(actionKey, lang), semantics.getOrNull(SemanticsActions.OnClick)?.label)
        assertEquals(0, deleted)
    }

    private fun assertDeleteOnlyDeletes(label: String) {
        composeRule.onNodeWithContentDescription(label, substring = true).performClick()
        composeRule.runOnIdle { assertEquals(2 to 1, opened to deleted) }
    }

    private fun assertInert(name: String) =
        composeRule.onAllNodes(hasClickAction() and hasText(name, substring = true)).assertCountEquals(0)

    @Test
    fun `a course in the list opens from its whole row, and marking a dose does not open it`() {
        show {
            MedicationListSection(
                entries = listOf(course),
                medications = listOf(med),
                onEdit = { opened++ },
                onDelete = {},
                onAdd = {},
                today = "2026-05-03",
                onMarkTaken = { taken++ }
            )
        }
        assertRowOpens("Mymed", "action.edit")
        composeRule.onNodeWithText(AppStrings.get("med.mark_taken", lang), substring = true).performClick()
        composeRule.runOnIdle { assertEquals(2 to 1, opened to taken) }
        composeRule.onAllNodesWithContentDescription(AppStrings.get("action.delete", lang), substring = true)[0].performClick()
        composeRule.onNodeWithText(AppStrings.get("med.delete_course_title", lang)).assertExists()
        composeRule.runOnIdle { assertEquals(2, opened) }
    }

    @Test
    fun `a course in the day sheet opens from its whole row, and marking a dose does not open it`() {
        show {
            MedicationDayContent(
                dateStr = "2026-05-03",
                entries = listOf(course),
                medications = mapOf(1L to med),
                localEntryIds = setOf(5L),
                takenEntryIds = emptySet(),
                onMarkTaken = { taken++ },
                onUnmarkTaken = {},
                onEdit = { opened++ },
                onDelete = { deleted++ },
                lang = lang,
                today = "2026-05-03"
            )
        }
        assertRowOpens("Mymed", "action.edit")
        composeRule.onNodeWithText(AppStrings.get("med.mark_taken", lang), substring = true).performClick()
        composeRule.runOnIdle { assertEquals(2 to 1, opened to taken) }
    }

    @Test
    fun `a medicine opens from its whole row and delete only deletes`() {
        show { MedicationCatalogItem(med, onEdit = { opened++ }, onDelete = { deleted++ }) }
        assertRowOpens("Mymed", "catalog.edit_medication")
        assertDeleteOnlyDeletes(AppStrings.get("action.delete", lang))
    }

    @Test
    fun `an own symptom opens from its whole row and delete only deletes`() {
        show { SymptomCatalogItem(SymptomRecord(id = 2, nameEt = "Mysym", icon = "🌀", isCustom = true), { opened++ }, { deleted++ }) }
        assertRowOpens("Mysym", "catalog.edit_symptom")
        assertDeleteOnlyDeletes(AppStrings.get("action.delete", lang))
    }

    @Test
    fun `a managed person opens from the whole row and remove only removes`() {
        show { DependentPersonRow(DependentPerson(id = "d", nickname = "Vanaema", avatar = "🐻", colorIndex = 0), { opened++ }, { deleted++ }) }
        assertRowOpens("Vanaema", "action.edit")
        assertDeleteOnlyDeletes(AppStrings.get("settings.remove", lang))
    }

    @Test
    fun `rows with nothing to edit do not react to a tap`() {
        show {
            SymptomCatalogItem(SymptomRecord(id = 3, nameEt = "Defsym", icon = "🤧"), { opened++ }, { deleted++ })
            SymptomCatalogItem(SymptomRecord(id = 2, nameEt = "Mysym", icon = "🌀", isCustom = true), { opened++ }, { deleted++ }, readOnly = true)
            MedicationCatalogItem(med, onEdit = { opened++ }, onDelete = { deleted++ }, readOnly = true)
            LinkedChildRow(LinkedChild(uid = "c", nickname = "Mari", avatar = "🦋", colorIndex = 0)) { deleted++ }
        }
        listOf("Defsym", "Mysym", "Mymed", "Mari").forEach { name ->
            assertInert(name)
            composeRule.onNodeWithText(name, substring = true).performTouchInput { click() }
        }
        composeRule.runOnIdle { assertEquals(0 to 0, opened to deleted) }
    }

    @Test
    fun `a read-only course does not react to a tap`() {
        show {
            MedicationListSection(
                entries = listOf(course),
                medications = listOf(med),
                onEdit = { opened++ },
                onDelete = {},
                onAdd = {},
                today = "2026-05-03",
                readOnly = true
            )
        }
        assertInert("Mymed")
    }
}
