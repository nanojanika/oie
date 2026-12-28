package ee.nano.ui.common

import android.app.Application
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import ee.nano.domain.enum.DiarySubTab
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.diary.DiaryTabRow
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w309dp-h686dp-port")
class TabLabelTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun layoutOf(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val _ = composeRule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single()
    }

    private fun assertWhole(text: String) {
        val layout = layoutOf(text)
        assertTrue(
            "$text: ${layout.lineCount} lines, ellipsized ${layout.isLineEllipsized(0)}, overflow ${layout.hasVisualOverflow}",
            layout.lineCount == 1 && !layout.isLineEllipsized(0) && !layout.hasVisualOverflow
        )
    }

    @Test
    fun `the Paevik tabs show their whole names at 309 dp`() {
        composeRule.setContent { PollenPreviewTheme { DiaryTabRow(DiarySubTab.SYMPTOM, {}) } }
        listOf("Päevamärge", "Sümptom", "Ravim").forEach(::assertWhole)
    }

    @Test
    fun `the Analuus tabs show their whole names at 309 dp`() {
        val keys = listOf("analysis.overlaps_tab", "analysis.table_tab", "analysis.trends_tab")
        composeRule.setContent {
            PollenPreviewTheme {
                SecondaryTabRow(selectedTabIndex = 0) {
                    keys.forEachIndexed { i, key -> Tab(selected = i == 0, onClick = {}, text = { TabLabel(AppStrings.get(key, AppLanguage.ET)) }) }
                }
            }
        }
        keys.forEach { assertWhole(AppStrings.get(it, AppLanguage.ET)) }
    }
}
