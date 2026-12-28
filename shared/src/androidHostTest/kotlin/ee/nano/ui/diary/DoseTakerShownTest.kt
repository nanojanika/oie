package ee.nano.ui.diary

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.testsupport.RobolectricSdk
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
class DoseTakerShownTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val course = MedicationEntry(id = 9L, medicationId = 7L, startDate = "2026-06-01", remoteId = 900L)
    private val medicine = MedicationRecord(id = 7L, name = "Proovirohi", isCustom = true)
    private val parents = listOf(LinkedParent(PARENT_A, "Ema", "👩"), LinkedParent(PARENT_B, "Isa", "👨"))
    private val kid = LinkedChild(uid = CHILD, nickname = "Mari", avatar = "🧒", colorIndex = 0)

    private val parentAOnChild = EntryAuthors.of(PARENT_A, "Ema", listOf(kid), parents)
    private val childOnOwn = EntryAuthors.of(CHILD, "Mari", emptyList(), parents)
    private val caregiverOnDependent = EntryAuthors.of(PARENT_A, "Ema", emptyList(), emptyList())

    private fun syncedDose(takenByUid: String?, date: String = TODAY) =
        MedicationTakenLog(id = 1L, medicationEntryId = 900L, date = date, takenByUid = takenByUid)

    private fun show(authors: EntryAuthors, takers: DoseTakers, content: @Composable () -> Unit) = composeRule.setContent {
        CompositionLocalProvider(
            LocalAppLanguage provides AppLanguage.ET,
            LocalEntryAuthors provides authors,
            LocalDoseTakers provides takers
        ) { MaterialTheme { content() } }
    }

    private fun showList(authors: EntryAuthors, takers: DoseTakers, taken: Boolean = true) = show(authors, takers) {
        MedicationListSection(
            entries = listOf(course),
            medications = listOf(medicine),
            onEdit = {},
            onDelete = {},
            onAdd = {},
            today = TODAY,
            takenToday = if (taken) setOf(9L) else emptySet(),
            onMarkTaken = {},
            onUnmarkTaken = {}
        )
    }

    private fun showDay(authors: EntryAuthors, takers: DoseTakers, date: String) = show(authors, takers) {
        MedicationDayContent(
            dateStr = date,
            entries = listOf(course),
            medications = mapOf(7L to medicine),
            localEntryIds = setOf(9L),
            takenEntryIds = setOf(9L),
            onMarkTaken = {},
            onUnmarkTaken = {},
            onEdit = {},
            onDelete = {},
            lang = AppLanguage.ET,
            today = TODAY
        )
    }

    private fun takerLine() = composeRule.onNodeWithTag(ENTRY_AUTHOR_TAG, useUnmergedTree = true)

    private fun noTakerLine() {
        assertEquals(0, composeRule.onAllNodesWithTag(ENTRY_AUTHOR_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Sisestas:", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    fun `one's own dose taken today names oneself under the taken line`() {
        showList(caregiverOnDependent, DoseTakers(today = TODAY, takenTodayBy = mapOf(9L to PARENT_A)))

        composeRule.onNodeWithText("✓ Võetud täna").assertExists()
        takerLine().assertTextEquals("Sisestas: Ema")
    }

    @Test
    fun `a dose a parent marked for a child names the parent on the parent's device`() {
        showList(parentAOnChild, DoseTakers(today = TODAY, syncedLogs = listOf(syncedDose(PARENT_A)), courses = listOf(course)))

        takerLine().assertTextEquals("Sisestas: Ema")
    }

    @Test
    fun `the same dose names the parent on the child's device`() {
        showList(childOnOwn, DoseTakers(today = TODAY, syncedLogs = listOf(syncedDose(PARENT_A)), courses = listOf(course)))

        takerLine().assertTextEquals("Sisestas: Ema")
    }

    @Test
    fun `a dose the other parent marked names that parent to the first parent and to the child`() {
        val takers = DoseTakers(today = TODAY, syncedLogs = listOf(syncedDose(PARENT_B)), courses = listOf(course))

        showList(parentAOnChild, takers)

        takerLine().assertTextEquals("Sisestas: Isa")
        assertEquals("Sisestas: Isa", childOnOwn.lineFor(takers.takerOf(9L, TODAY), AppLanguage.ET))
    }

    @Test
    fun `a dependent's dose names the caregiver`() {
        showList(caregiverOnDependent, DoseTakers(today = TODAY, syncedLogs = listOf(syncedDose(PARENT_A)), courses = listOf(course)))

        takerLine().assertTextEquals("Sisestas: Ema")
    }

    @Test
    fun `an existing log whose taker cannot be named reads teadmata`() {
        showList(parentAOnChild, DoseTakers(today = TODAY, syncedLogs = listOf(syncedDose("former-parent")), courses = listOf(course)))

        takerLine().assertTextEquals("Sisestas: teadmata")
    }

    @Test
    fun `a log without a taker shows no line`() {
        showList(parentAOnChild, DoseTakers(today = TODAY, takenTodayBy = mapOf(9L to null), syncedLogs = listOf(syncedDose(null)), courses = listOf(course)))

        composeRule.onNodeWithText("✓ Võetud täna").assertExists()
        noTakerLine()
    }

    @Test
    fun `a dose that is not taken shows no line`() {
        showList(parentAOnChild, DoseTakers(today = TODAY, takenTodayBy = mapOf(9L to PARENT_A)), taken = false)

        composeRule.onNodeWithText("Märgi võetuks").assertExists()
        noTakerLine()
    }

    @Test
    fun `the day sheet names who marked the dose of an earlier day`() {
        val takers = DoseTakers(
            today = TODAY,
            takenTodayBy = mapOf(9L to PARENT_A),
            localLogs = listOf(MedicationTakenLog(medicationEntryId = 9L, date = EARLIER, takenByUid = PARENT_B))
        )

        showDay(parentAOnChild, takers, EARLIER)

        composeRule.onNodeWithText("✓ Võetud").assertExists()
        takerLine().assertTextEquals("Sisestas: Isa")
    }

    private companion object {
        const val TODAY = "2026-06-15"
        const val EARLIER = "2026-06-10"
        const val CHILD = "kid"
        const val PARENT_A = "pa"
        const val PARENT_B = "pb"
    }
}
