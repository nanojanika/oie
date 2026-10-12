package ee.nano.ui.diary

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class MedicationDayBottomSheetPagesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var allDates by mutableStateOf(emptyList<String>())

    private fun sheet(initialDate: String) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    MedicationDayBottomSheet(
                        allDates = allDates,
                        initialDate = initialDate,
                        mergedEntries = emptyList(),
                        medications = emptyMap(),
                        localEntryIds = emptySet(),
                        medicationTakenLogs = emptyList(),
                        activeRemoteMedicationTakenLogs = emptyList(),
                        selectedChildUid = null,
                        onMarkTaken = { _, _ -> },
                        onUnmarkTaken = { _, _, _ -> },
                        onEdit = { _, _ -> },
                        onDelete = {},
                        onLanguageChanged = {},
                        onDismiss = {},
                        today = initialDate
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun assertShows(display: String) {
        composeRule.onNodeWithText(display).assertIsDisplayed()
    }

    @Test
    fun `a tapped day without courses is a page of its own`() {
        sheet("2026-10-08")
        assertShows("08.10.2026")
        composeRule.onNodeWithText("Ravimeid pole lisatud.").assertIsDisplayed()
    }

    @Test
    fun `a tapped day outside the course days is not replaced by another day`() {
        allDates = listOf("2026-10-01", "2026-10-02")
        sheet("2026-10-08")
        assertShows("08.10.2026")
    }

    @Test
    fun `course days arriving before the shown day keep the pager on that day`() {
        allDates = listOf("2026-10-10")
        sheet("2026-10-10")
        allDates = listOf("2026-10-05", "2026-10-06", "2026-10-10")
        composeRule.waitForIdle()
        assertShows("10.10.2026")
    }

    @Test
    fun `a shown day that leaves the course days moves to the next day still there`() {
        allDates = listOf("2026-10-05", "2026-10-10", "2026-10-12")
        sheet("2026-10-05")
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
        composeRule.waitForIdle()
        assertShows("10.10.2026")

        allDates = listOf("2026-10-05", "2026-10-12")
        composeRule.waitForIdle()
        assertShows("12.10.2026")
    }
}
