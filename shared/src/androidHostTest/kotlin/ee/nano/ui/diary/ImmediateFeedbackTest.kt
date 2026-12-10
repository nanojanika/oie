package ee.nano.ui.diary

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.model.MedicationRecord
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakePollenRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.calendarViewModel
import ee.nano.testsupport.remoteWriteRouter
import ee.nano.testsupport.selectedContextRepository
import ee.nano.ui.common.LocalAppClock
import ee.nano.ui.common.LocalUndoController
import ee.nano.ui.common.NoSharedSelection
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.common.UndoController
import ee.nano.ui.theme.PollenPreviewTheme
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp-port")
class ImmediateFeedbackTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val clock = TestClock("2026-05-15T09:00:00Z")
    private val sync = FakeSyncRoles().apply {
        currentUid.value = "me"
        dependentsSettled.value = true
        linkedChildrenLoaded.value = true
    }
    private val profiles = FakeUserProfileRepository()
    private val dayMarks = FakeDayMarkRepository()
    private val diary = FakeDiaryEntryRepository(dayMarks = dayMarks)
    private val medications = FakeMedicationRepository(
        records = listOf(MedicationRecord(id = MEDICINE_ID, name = MEDICINE, category = MedicationCategory.OTHER, isCustom = true))
    )
    private val viewModel = calendarViewModel(
        diaryEntries = diary,
        dayMarks = dayMarks,
        medications = medications,
        pollenRepo = FakePollenRepository(emptyList()),
        reminderScheduler = FakeMedicationReminderScheduler(),
        profileStore = profiles,
        sync = sync,
        remoteWrites = remoteWriteRouter(sync, profiles, clock = clock),
        contextRepo = selectedContextRepository(profiles),
        writeClock = clock,
        todayProvider = { TODAY }
    )

    private fun show(subTab: DiarySubTab) {
        composeRule.setContent {
            CompositionLocalProvider(LocalUndoController provides UndoController(TestScope()), LocalAppClock provides clock) {
                PollenPreviewTheme {
                    ProvideAppWindow {
                        CalendarRoute(
                            viewModel = viewModel,
                            selection = NoSharedSelection,
                            activeSubTab = subTab,
                            onSubTabChanged = {},
                            onLanguageChanged = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun SemanticsNodeInteraction.tap() {
        performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun spoken(tag: String): String =
        composeRule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString(" ")

    private fun chooseMedicine() = composeRule.onNode(hasText(MEDICINE, substring = true) and hasClickAction()).tap()

    private fun shown(text: String): Int = composeRule.onAllNodesWithText(text).fetchSemanticsNodes().size

    @Test
    fun `a tap on a date in the marked day tab shows the day as marked at once without a dialog`() {
        show(DiarySubTab.SYMPTOM)
        assertTrue(spoken(SYMPTOM_DAY).let { "Päevamärge" !in it })

        composeRule.onNodeWithTag(SYMPTOM_DAY).tap()

        assertTrue("the day reads as marked: ${spoken(SYMPTOM_DAY)}", "Päevamärge" in spoken(SYMPTOM_DAY))
        assertEquals(listOf(TODAY), dayMarks.symptomMarks.map { it.date })
        assertEquals(0, composeRule.onAllNodesWithTag("symptom-note-save").fetchSemanticsNodes().size)
    }

    @Test
    fun `a second tap removes the mark at once`() {
        show(DiarySubTab.SYMPTOM)
        composeRule.onNodeWithTag(SYMPTOM_DAY).tap()

        composeRule.onNodeWithTag(SYMPTOM_DAY).tap()

        assertTrue("the day reads as unmarked: ${spoken(SYMPTOM_DAY)}", "Päevamärge" !in spoken(SYMPTOM_DAY))
        assertTrue(dayMarks.symptomMarks.isEmpty())
    }

    @Test
    fun `saving a diary entry closes the dialog and the calendar shows the entry on its day`() {
        show(DiarySubTab.ALLERGY)
        assertTrue("Päevikusissekanne" !in spoken(ALLERGY_DAY))
        composeRule.onNodeWithTag(ALLERGY_DAY).tap()
        assertEquals("the entry dialog is open", 1, shown("Salvesta"))

        composeRule.onNodeWithText("Salvesta").tap()

        assertEquals("the entry dialog is closed", 0, shown("Salvesta"))
        assertEquals(listOf(TODAY), diary.entries.map { it.date })
        assertTrue("the day reads its entry: ${spoken(ALLERGY_DAY)}", "Päevikusissekanne" in spoken(ALLERGY_DAY))
    }

    @Test
    fun `saving a medication course closes the form and the medication list shows the course`() {
        show(DiarySubTab.MEDICATION)
        assertEquals(0, shown(MEDICINE))
        composeRule.onNodeWithText("+ Lisa ravimikuur").tap()
        assertEquals("the course form is open", 1, shown("Lisa ravimikuur"))

        chooseMedicine()
        composeRule.onNodeWithText("Salvesta").tap()

        assertEquals("the course form is closed", 0, shown("Lisa ravimikuur"))
        assertEquals(1, medications.entries.size)
        assertTrue("the list names the course's medication", shown(MEDICINE) >= 1)
    }

    @Test
    fun `marking a dose as taken shows the row as taken at once`() {
        show(DiarySubTab.MEDICATION)
        composeRule.onNodeWithText("+ Lisa ravimikuur").tap()
        chooseMedicine()
        composeRule.onNodeWithText("Salvesta").tap()
        assertEquals(0, shown("✓ Võetud täna"))

        composeRule.onNodeWithText("Märgi võetuks").tap()

        assertEquals(1, shown("✓ Võetud täna"))
        assertEquals(0, shown("Märgi võetuks"))
        assertEquals(listOf(TODAY), medications.takenLogs.map { it.date })
    }

    private companion object {
        const val TODAY = "2026-05-15"
        const val SYMPTOM_DAY = "symptom-day-$TODAY"
        const val ALLERGY_DAY = "allergy-day-$TODAY"
        const val MEDICINE = "Proovirohi"
        const val MEDICINE_ID = 77L
    }
}
