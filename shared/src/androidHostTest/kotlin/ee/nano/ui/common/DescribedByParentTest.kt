package ee.nano.ui.common

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.PollenSeverity
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.analysis.ExportSaveButton
import ee.nano.ui.analysis.ExportShareButton
import ee.nano.ui.diary.CalendarDay
import ee.nano.ui.diary.DayCell
import ee.nano.ui.diary.MedicationDayCell
import ee.nano.ui.diary.MedicationDayInfo
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.ui.pollen.SpeciesLevelChip
import ee.nano.ui.theme.PollenTheme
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
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class DescribedByParentTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `a species chip is read by its sentence alone`() {
        show { Box(Modifier.width(240.dp)) { SpeciesLevelChip(icon = "🍄", name = "Alternaria", value = "2", severity = PollenSeverity.LOW) } }
        assertChildrenDescribedByParent("Alternaria 2, Madal", texts = 4)
    }

    @Test
    fun `a calendar day is read by its description alone, its number and marks hidden`() {
        val day = CalendarDay(dateStr = "2026-10-21", dayNum = 21, hasDiaryEntry = true, symptomIcons = listOf("🤧", "🤒"))
        show { Box(Modifier.width(64.dp)) { DayCell(day = day, onClick = {}) } }
        val cell = composeRule.onNodeWithContentDescription("21. oktoober 2026", substring = true).fetchSemanticsNode()
        assertChildrenDescribedByParent(cell, minTexts = 2)
    }

    @Test
    fun `a medication calendar day is read by its description alone`() {
        val med =
            MedicationDayInfo(entryId = 1, category = MedicationCategory.ANTIHISTAMINE, status = MedicationStatus.ACTIVE, name = "Loratadiin", isCustom = false)
        val day = CalendarDay(dateStr = "2026-10-23", dayNum = 23, activeMedications = listOf(med))
        show { Box(Modifier.width(64.dp)) { MedicationDayCell(day = day, onClick = {}) } }
        val cell = composeRule.onNodeWithContentDescription("23. oktoober 2026", substring = true).fetchSemanticsNode()
        assertChildrenDescribedByParent(cell, minTexts = 2)
    }

    @Test
    fun `the export buttons are read by their descriptions alone`() {
        show { ExportSaveButton(onClick = {}) }
        assertChildrenDescribedByParent(AppStrings.get("analysis.export_save_cd", AppLanguage.ET), texts = 1)
    }

    @Test
    fun `the share button too`() {
        show { ExportShareButton(onClick = {}) }
        assertChildrenDescribedByParent(AppStrings.get("analysis.export_share_cd", AppLanguage.ET), texts = 1)
    }

    private fun assertChildrenDescribedByParent(description: String, texts: Int) {
        val node = composeRule.onNodeWithContentDescription(description).fetchSemanticsNode()
        assertEquals(listOf(description), node.config.getOrNull(SemanticsProperties.ContentDescription))
        assertEquals("the visible texts stay in the tree", texts, textDescendants(node).size)
        assertChildrenDescribedByParent(node, minTexts = texts)
    }

    private fun assertChildrenDescribedByParent(node: SemanticsNode, minTexts: Int) {
        val inner = textDescendants(node)
        assertTrue("found ${inner.size} texts", inner.size >= minTexts)
        inner.forEach { child ->
            assertTrue(
                "${child.config.getOrNull(SemanticsProperties.Text)} is read again after the description",
                child.config.contains(SemanticsProperties.HideFromAccessibility)
            )
        }
    }

    private fun textDescendants(node: SemanticsNode): List<SemanticsNode> {
        val out = mutableListOf<SemanticsNode>()
        fun walk(n: SemanticsNode) {
            n.children.forEach { c ->
                if (c.config.contains(SemanticsProperties.Text)) out += c
                walk(c)
            }
        }
        walk(
            composeRule.onNodeWithContentDescription(
                node.config.getOrNull(SemanticsProperties.ContentDescription)!!.first(),
                useUnmergedTree = true
            ).fetchSemanticsNode()
        )
        return out
    }

    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) { PollenTheme { content() } }
        }
    }
}
