package ee.nano.ui.diary

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PersonTarget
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
import ee.nano.util.AppLanguage
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp-port")
class DoseTakerFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val clock = TestClock("2026-05-15T09:00:00Z")
    private val sync = FakeSyncRoles().apply {
        currentUid.value = PARENT_A
        dependentsSettled.value = true
        linkedChildrenLoaded.value = true
    }
    private val profiles = FakeUserProfileRepository().apply {
        save(get().copy(nickname = "Ema", firebaseUid = PARENT_A))
    }
    private val medications = FakeMedicationRepository(
        records = listOf(MedicationRecord(id = 77L, name = "Proovirohi", category = MedicationCategory.OTHER, isCustom = true)),
        entries = listOf(MedicationEntry(id = 9L, medicationId = 77L, startDate = "2026-05-01"))
    )
    private val contextRepo = selectedContextRepository(profiles)
    private val viewModel = calendarViewModel(
        medications = medications,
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
            CompositionLocalProvider(LocalUndoController provides UndoController(TestScope()), LocalAppClock provides clock) {
                PollenPreviewTheme {
                    ProvideAppWindow {
                        CalendarRoute(
                            viewModel = viewModel,
                            selection = NoSharedSelection,
                            activeSubTab = DiarySubTab.MEDICATION,
                            onSubTabChanged = {},
                            onLanguageChanged = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun shown(text: String): Int = composeRule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size

    @Test
    fun `one tap marks the dose and the row names who marked it with no further input`() {
        show()
        assertEquals(0, composeRule.onAllNodesWithTag(ENTRY_AUTHOR_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)

        composeRule.onNodeWithText("Märgi võetuks").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(1, shown("✓ Võetud täna"))
        assertEquals(1, shown("Sisestas: Ema"))
        assertEquals(listOf(PARENT_A), medications.takenLogs.map { it.takenByUid })
    }

    @Test
    fun `the screen names the other parent from the child's list of parents`() {
        sync.linkedChildren.value = listOf(LinkedChild(uid = CHILD, nickname = "Mari", avatar = "🧒", colorIndex = 0))
        sync.childrenLinkedParents.value = mapOf(CHILD to listOf(LinkedParent(PARENT_A, "Ema", "👩"), LinkedParent(PARENT_B, "Isa", "👨")))
        contextRepo.transformContext { it.copy(activePerson = PersonTarget.LinkedChild(CHILD)) }

        val authors = viewModel.refreshUiState().value.entryAuthors

        assertEquals("Sisestas: Isa", authors.lineFor(PARENT_B, AppLanguage.ET))
        assertEquals("Sisestas: teadmata", authors.lineFor("former-parent", AppLanguage.ET))
    }

    private companion object {
        const val TODAY = "2026-05-15"
        const val CHILD = "kid"
        const val PARENT_A = "pa"
        const val PARENT_B = "pb"
    }
}
