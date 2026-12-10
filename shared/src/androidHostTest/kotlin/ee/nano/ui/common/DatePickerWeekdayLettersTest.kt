package ee.nano.ui.common

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.repoFile
import ee.nano.util.AppLanguage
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
class DatePickerWeekdayLettersTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun open(lang: AppLanguage) {
        composeRule.setContent {
            MaterialTheme {
                DateInputDialog(title = "Vali", initialIso = "2026-12-07", lang = lang, onConfirm = {}, onDismiss = {})
            }
        }
    }

    private fun weekdayRow(): List<Pair<String, String?>> =
        composeRule.onAllNodes(hasAnyAncestor(hasTestTag(DATE_PICKER_WEEKDAY_ROW_TAG)), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .sortedBy { it.boundsInRoot.left }
            .map { node ->
                node.config[SemanticsProperties.Text].joinToString { it.text } to
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            }

    @Test
    fun `the estonian weekday row shows the app's capital letters and reads the full lowercase names`() {
        open(AppLanguage.ET)

        assertEquals(
            listOf(
                "E" to "esmaspäev", "T" to "teisipäev", "K" to "kolmapäev", "N" to "neljapäev",
                "R" to "reede", "L" to "laupäev", "P" to "pühapäev"
            ),
            weekdayRow()
        )
    }

    @Test
    fun `the english weekday row starts on monday with the app's capital letters`() {
        open(AppLanguage.EN)

        assertEquals(
            listOf(
                "M" to "Monday", "T" to "Tuesday", "W" to "Wednesday", "T" to "Thursday",
                "F" to "Friday", "S" to "Saturday", "S" to "Sunday"
            ),
            weekdayRow()
        )
    }

    @Test
    fun `the month row keeps a capital only on the first letter`() {
        open(AppLanguage.ET)

        assertTrue(composeRule.onAllNodes(hasText("Detsember 2026"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodes(hasText("DETSEMBER 2026"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `the date picker draws no letters through small capitals`() {
        listOf("DatePickerUtils.kt", "DatePickerCalendar.kt", "DatePickerFrame.kt").forEach { name ->
            val source = repoFile("shared/src/commonMain/kotlin/ee/nano/ui/common/$name").readText()
            assertFalse("$name sets font features", source.contains("fontFeatureSettings") || source.contains("smcp"))
        }
    }
}
