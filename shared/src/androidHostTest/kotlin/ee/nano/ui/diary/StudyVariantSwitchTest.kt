package ee.nano.ui.diary

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.StudyVariant
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.PersonTarget
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakePollenRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.calendarViewModel
import ee.nano.testsupport.remoteWriteRouter
import ee.nano.testsupport.selectedContextRepository
import ee.nano.ui.common.LocalUndoController
import ee.nano.ui.common.MIN_TOUCH_TARGET
import ee.nano.ui.common.NoSharedSelection
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.common.UndoController
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp-port")
class StudyVariantSwitchTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val clock = TestClock("2026-05-15T09:00:00Z")
    private val sync = FakeSyncRoles().apply {
        currentUid.value = "me"
        dependents.value = listOf(DependentPerson(id = VANAEMA, nickname = "Vanaema", avatar = "👵", colorIndex = 1))
        dependentsSettled.value = true
        linkedChildrenLoaded.value = true
    }
    private val profiles = FakeUserProfileRepository()
    private val dayMarks = FakeDayMarkRepository()
    private val diary = FakeDiaryEntryRepository(dayMarks = dayMarks)
    private val contextRepo = selectedContextRepository(profiles)
    private val viewModel = calendarViewModel(
        diaryEntries = diary,
        dayMarks = dayMarks,
        pollenRepo = FakePollenRepository(emptyList()),
        reminderScheduler = FakeMedicationReminderScheduler(),
        profileStore = profiles,
        sync = sync,
        remoteWrites = remoteWriteRouter(sync, profiles, clock = clock),
        contextRepo = contextRepo,
        writeClock = clock,
        todayProvider = { TODAY }
    )

    private var variant by mutableStateOf(StudyVariant.B)

    private fun show(subTab: DiarySubTab = DiarySubTab.ALLERGY) {
        composeRule.setContent {
            CompositionLocalProvider(LocalUndoController provides UndoController(TestScope())) {
                PollenPreviewTheme {
                    ProvideAppWindow {
                        CalendarRoute(
                            viewModel = viewModel,
                            selection = NoSharedSelection,
                            activeSubTab = subTab,
                            onSubTabChanged = {},
                            onLanguageChanged = {},
                            studyVariant = variant
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun nothingWritten() {
        assertTrue(dayMarks.symptomMarks.isEmpty())
        assertTrue(diary.entries.isEmpty())
        assertTrue("no upload: ${sync.callNames()}", sync.callNames().none { it.startsWith("upload") || it.startsWith("delete") })
    }

    private fun openInB() {
        composeRule.onNodeWithTag(unifiedDayTag(X)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UNIFIED_ENTRY_SHEET_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(UNIFIED_MARKED_DAY_TAG).performClick()
        composeRule.waitForIdle()
    }

    private fun sheetGone(tag: String) =
        assertTrue("$tag is still shown", composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty())

    @Test
    fun `B shows one calendar without the sub-tab row`() {
        show()

        composeRule.onNodeWithTag(UNIFIED_CALENDAR_TAG).assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Allergia").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `switching to A closes the open form without saving and shows A on its sub-tab`() {
        show(DiarySubTab.MEDICATION)
        openInB()

        composeRule.runOnIdle { variant = StudyVariant.A }
        composeRule.waitForIdle()

        sheetGone(UNIFIED_ENTRY_SHEET_TAG)
        assertNull(viewModel.selectedDay.value)
        composeRule.onNodeWithText("Ravim").assertIsSelected()
        nothingWritten()
    }

    @Test
    fun `switching to B closes A's open entry sheet without saving`() {
        variant = StudyVariant.A
        show(DiarySubTab.ALLERGY)
        composeRule.onNodeWithTag("allergy-day-$X").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText(A_SHEET_ONLY).fetchSemanticsNodes().isNotEmpty())

        composeRule.runOnIdle { variant = StudyVariant.B }
        composeRule.waitForIdle()

        assertTrue(composeRule.onAllNodesWithText(A_SHEET_ONLY).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag(UNIFIED_CALENDAR_TAG).assertIsDisplayed()
        assertNull(viewModel.selectedDay.value)
        nothingWritten()
    }

    @Test
    fun `a switch made while another section is shown closes A's sheet when Päevik comes back`() {
        variant = StudyVariant.A
        var diaryShown by mutableStateOf(true)
        composeRule.setContent {
            val sections = rememberSaveableStateHolder()
            CompositionLocalProvider(LocalUndoController provides UndoController(TestScope())) {
                PollenPreviewTheme {
                    ProvideAppWindow {
                        if (diaryShown) {
                            sections.SaveableStateProvider("diary") {
                                CalendarRoute(
                                    viewModel = viewModel,
                                    selection = NoSharedSelection,
                                    activeSubTab = DiarySubTab.ALLERGY,
                                    onSubTabChanged = {},
                                    onLanguageChanged = {},
                                    studyVariant = variant
                                )
                            }
                        }
                    }
                }
            }
        }
        composeRule.onNodeWithTag("allergy-day-$X").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText(A_SHEET_ONLY).fetchSemanticsNodes().isNotEmpty())

        composeRule.runOnIdle { diaryShown = false }
        composeRule.runOnIdle { variant = StudyVariant.B }
        composeRule.runOnIdle { diaryShown = true }
        composeRule.waitForIdle()

        assertTrue(composeRule.onAllNodesWithText(A_SHEET_ONLY).fetchSemanticsNodes().isEmpty())
        sheetGone(UNIFIED_ENTRY_SHEET_TAG)
        composeRule.onNodeWithTag(UNIFIED_CALENDAR_TAG).assertIsDisplayed()
        assertNull(viewModel.selectedDay.value)
        nothingWritten()
    }

    @Test
    fun `a person change closes form B without saving`() {
        show()
        openInB()

        composeRule.runOnIdle { contextRepo.transformContext { it.copy(activePerson = PersonTarget.ManagedDependent(VANAEMA)) } }
        composeRule.waitForIdle()

        sheetGone(UNIFIED_ENTRY_SHEET_TAG)
        nothingWritten()
    }

    @Test
    fun `B's days are 48 dp targets that open the form and are announced with a click label`() {
        show()
        val minPx = with(composeRule.density) { MIN_TOUCH_TARGET.toPx() } - 0.5f
        val days = composeRule.onAllNodes(SemanticsMatcher("a day of B") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("unified-day-") == true
        }).fetchSemanticsNodes()

        assertEquals(31, days.size)
        days.forEach { node ->
            assertTrue("${node.size}", node.size.width >= minPx && node.size.height >= minPx)
            assertEquals("Ava päeva sisestus", node.config[SemanticsActions.OnClick].label)
            assertTrue(node.config[SemanticsProperties.ContentDescription].single().isNotBlank())
        }
    }

    private companion object {
        const val TODAY = "2026-05-15"
        const val X = "2026-05-04"
        const val VANAEMA = "vanaema"
        val A_SHEET_ONLY = AppStrings.get("entry.add_quick_mark", AppLanguage.ET)
    }
}
