package ee.nano.ui.diary

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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
class CalendarGridEntryMarkerTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun day(n: Int, hasEntry: Boolean = false, icons: List<String> = emptyList()) =
        CalendarDay(dateStr = "2026-10-%02d".format(n), dayNum = n, hasDiaryEntry = hasEntry, symptomIcons = icons)

    private fun show(days: List<CalendarDay>, extraDiaryDates: Set<String> = emptySet(), extraIcons: Map<String, List<String>> = emptyMap()) =
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    CalendarGrid(
                        state = CalendarUiState.Ready(2026, 10, "Oktoober 2026", days),
                        extraDiaryDates = extraDiaryDates,
                        extraSymptomIcons = extraIcons,
                        onPrev = {},
                        onNext = {},
                        onDayTap = {}
                    )
                }
            }
        }

    @Test
    fun `a room entry and a synced entry of the shown person are both marked and read`() {
        show(
            days = listOf(day(16, hasEntry = true), day(17, icons = listOf("🤧")), day(18)),
            extraDiaryDates = setOf("2026-10-17"),
            extraIcons = mapOf("2026-10-17" to listOf("🤧"))
        )

        composeRule.onAllNodesWithText("📝").assertCountEquals(1)
        composeRule.onAllNodesWithText("🤧").assertCountEquals(1)
        entryCells("Päevikusissekanne").assertCountEquals(2)
    }

    @Test
    fun `a day without an entry has no marker`() {
        show(days = listOf(day(18)))

        composeRule.onAllNodesWithText("📝").assertCountEquals(0)
        entryCells("Päevikusissekanne").assertCountEquals(0)
    }

    private fun entryCells(text: String) =
        composeRule.onAllNodes(hasContentDescription(text, substring = true), useUnmergedTree = true)
}
