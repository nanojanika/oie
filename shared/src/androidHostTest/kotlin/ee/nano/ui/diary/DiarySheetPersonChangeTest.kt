package ee.nano.ui.diary

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import ee.nano.domain.enum.DiarySubTab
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
import ee.nano.ui.common.NoSharedSelection
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.common.UndoController
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp-port")
class DiarySheetPersonChangeTest {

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

    private fun show() {
        composeRule.setContent {
            CompositionLocalProvider(LocalUndoController provides UndoController(TestScope())) {
                PollenPreviewTheme {
                    ProvideAppWindow {
                        CalendarRoute(
                            viewModel = viewModel,
                            selection = NoSharedSelection,
                            activeSubTab = DiarySubTab.ALLERGY,
                            onSubTabChanged = {},
                            onLanguageChanged = {}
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

    @Test
    fun `a person change closes the open entry sheet without saving`() {
        show()
        composeRule.onNodeWithTag("allergy-day-$X").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText(SHEET_ONLY).fetchSemanticsNodes().isNotEmpty())

        composeRule.runOnIdle { contextRepo.transformContext { it.copy(activePerson = PersonTarget.ManagedDependent(VANAEMA)) } }
        composeRule.waitForIdle()

        assertTrue(composeRule.onAllNodesWithText(SHEET_ONLY).fetchSemanticsNodes().isEmpty())
        assertNull(viewModel.selectedDay.value)
        nothingWritten()
    }

    private companion object {
        const val TODAY = "2026-05-15"
        const val X = "2026-05-04"
        const val VANAEMA = "vanaema"
        val SHEET_ONLY = AppStrings.get("entry.no_active_meds", AppLanguage.ET)
    }
}
