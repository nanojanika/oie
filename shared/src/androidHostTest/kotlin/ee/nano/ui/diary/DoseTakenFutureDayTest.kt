package ee.nano.ui.diary

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.testsupport.RobolectricSdk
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
class DoseTakenFutureDayTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val marked = mutableListOf<Long>()
    private val unmarked = mutableListOf<Long>()

    private fun day(dateStr: String, taken: Set<Long> = emptySet()) = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
            MaterialTheme {
                MedicationDayContent(
                    dateStr = dateStr,
                    entries = listOf(COURSE),
                    medications = mapOf(RAVIM.id to RAVIM),
                    localEntryIds = setOf(COURSE.id),
                    takenEntryIds = taken,
                    onMarkTaken = { marked += it },
                    onUnmarkTaken = { unmarked += it },
                    onEdit = {},
                    onDelete = {},
                    lang = AppLanguage.ET,
                    today = TODAY
                )
            }
        }
    }

    private fun buttons(key: String) =
        composeRule.onAllNodes(hasText(AppStrings.get(key, AppLanguage.ET)) and hasClickAction()).fetchSemanticsNodes().size

    @Test
    fun `a day after today offers no taken button`() {
        day("2026-12-31")

        assertEquals(0, buttons("med.mark_taken"))
    }

    @Test
    fun `today and an earlier day offer the taken button`() {
        day(TODAY)
        assertEquals(1, buttons("med.mark_taken"))

        composeRule.onNode(hasText(AppStrings.get("med.mark_taken", AppLanguage.ET)) and hasClickAction()).performClick()
        assertEquals(listOf(COURSE.id), marked)
    }

    @Test
    fun `a dose wrongly taken on a later day can still be unmarked - in Estonian`() {
        day("2026-12-31", taken = setOf(COURSE.id))

        assertEquals(1, buttons("med.undo_taken"))
        assertTrue(composeRule.onAllNodes(hasText("Undo")).fetchSemanticsNodes().isEmpty())
        composeRule.onNode(hasText(AppStrings.get("med.undo_taken", AppLanguage.ET)) and hasClickAction()).performClick()
        assertEquals(listOf(COURSE.id), unmarked)
    }

    private companion object {
        const val TODAY = "2026-12-07"
        val RAVIM = MedicationRecord(id = 3L, name = "Kromoglitsiinhape", icon = "💊", createdAt = 1L)
        val COURSE = MedicationEntry(id = 9L, medicationId = 3L, startDate = "2026-12-01", endDate = "2027-01-31")
    }
}
