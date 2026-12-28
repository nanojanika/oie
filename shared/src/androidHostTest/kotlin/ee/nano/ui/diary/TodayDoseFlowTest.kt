package ee.nano.ui.diary

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakePollenRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.calendarViewModel
import ee.nano.testsupport.remoteWriteRouter
import ee.nano.testsupport.medicationEntriesUploaded
import ee.nano.testsupport.selectedContextRepository
import ee.nano.testsupport.takenLogsDeleted
import ee.nano.testsupport.takenLogsUploaded
import ee.nano.ui.common.LocalAppClock
import ee.nano.ui.common.LocalUndoController
import ee.nano.ui.common.NoSharedSelection
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.common.UndoController
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp-port")
class TodayDoseFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val clock = TestClock("2026-05-15T09:00:00Z")
    private val sync = FakeSyncRoles().apply {
        currentUid.value = "me"
        dependentsSettled.value = true
        linkedChildrenLoaded.value = true
    }
    private val profiles = FakeUserProfileRepository().apply { save(get().copy(nickname = "Ema", firebaseUid = "me")) }

    private val contextRepo = selectedContextRepository(profiles)

    private fun show(
        vararg courses: MedicationEntry,
        taken: List<MedicationTakenLog> = emptyList(),
        lang: AppLanguage = AppLanguage.ET
    ): FakeMedicationRepository {
        val medications = FakeMedicationRepository(
            records = listOf(medicine),
            entries = courses.toList(),
            takenLogs = taken
        )
        val viewModel = calendarViewModel(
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
        composeRule.setContent {
            CompositionLocalProvider(LocalUndoController provides UndoController(TestScope()), LocalAppClock provides clock) {
                PollenPreviewTheme {
                    CompositionLocalProvider(LocalAppLanguage provides lang) {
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
        }
        composeRule.waitForIdle()
        return medications
    }

    private fun shown(text: String): Int = composeRule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size

    private fun buttonId(text: String): Int = composeRule.onNodeWithText(text).fetchSemanticsNode().id

    private fun tap(text: String) {
        composeRule.onNodeWithText(text).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private val inForm = hasAnyAncestor(isDialog())

    private fun tapCourse() {
        composeRule.onNode(hasText("Proovirohi") and hasContentDescription("Proovirohi, ", substring = true) and hasClickAction())
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun openForm() {
        tapCourse()
        assertEquals("the form is open", 1, inFormCount("Salvesta"))
    }

    private fun inFormCount(text: String): Int =
        composeRule.onAllNodes(hasText(text) and inForm, useUnmergedTree = true).fetchSemanticsNodes().size

    private fun formButton(text: String) = composeRule.onNode(hasText(text) and hasClickAction() and inForm)

    private fun tapInForm(text: String) {
        formButton(text).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun closeForm() {
        composeRule.onNode(hasContentDescription("Sulge") and inForm).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun writeNotes(text: String) {
        composeRule.onAllNodes(hasSetTextAction() and inForm).onLast().performTextReplacement(text)
        composeRule.waitForIdle()
    }

    private fun doseOf(entryId: Long, date: String = TODAY) =
        MedicationTakenLog(id = medicationTakenFactId(entryId, date), medicationEntryId = entryId, date = date, takenAt = 1L, takenByUid = "me")

    @Test
    fun `marking keeps the button of its own course when the list order changes`() {
        val medications = show(oneDay, oneDay.copy(id = 10L, startDate = "2026-05-02", endDate = null))
        val before = composeRule.onAllNodesWithText(MARK).fetchSemanticsNodes().map { it.id }
        assertEquals(2, before.size)

        composeRule.onAllNodesWithText(MARK)[0].performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(listOf(9L), medications.takenLogs.map { it.medicationEntryId })
        assertEquals(before[0], buttonId(UNDO))
        assertEquals(before[1], buttonId(MARK))
    }

    @Test
    fun `a completed course not taken today has no row in the list or the form`() {
        show(oneDay.copy(status = MedicationStatus.COMPLETED))
        assertEquals(0, shown(MARK) + shown(UNDO) + shown(TAKEN))

        openForm()
        assertEquals(0, inFormCount(HEADING) + inFormCount(MARK) + inFormCount(UNDO))
    }

    @Test
    fun `the form names today and marks and undoes at once with one button`() {
        val medications = show(oneDay)
        openForm()
        assertEquals(1, inFormCount(HEADING))
        val heading = composeRule.onNode(hasText(HEADING) and inForm).fetchSemanticsNode().config
        assertEquals(listOf("Tänane annus, 15. mai 2026"), heading[SemanticsProperties.ContentDescription])
        composeRule.onNode(hasText(HEADING) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertExists()
        assertEquals(1, inFormCount("Märge salvestub kohe, nuppu Salvesta pole vaja vajutada."))
        val button = formButton(MARK).fetchSemanticsNode().id

        tapInForm(MARK)
        assertEquals(listOf(TODAY), medications.takenLogs.map { it.date })
        assertEquals(1, inFormCount(TAKEN))
        assertEquals(1, inFormCount("Sisestas: Ema"))
        assertEquals("the list behind shows the same", 2, shown(TAKEN))
        assertEquals(button, formButton(UNDO).fetchSemanticsNode().id)

        tapInForm(UNDO)
        assertEquals(emptyList<MedicationTakenLog>(), medications.takenLogs)
        assertEquals(0, shown(TAKEN))
        assertEquals(button, formButton(MARK).fetchSemanticsNode().id)
    }

    @Test
    fun `the day sheet and the taken days show a dose marked in the form`() {
        show(oneDay)
        openForm()
        tapInForm(MARK)
        closeForm()

        composeRule.onNodeWithTag("medication-day-$TODAY").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals("the day sheet", 1, shown("✓ Võetud"))
        composeRule.onAllNodesWithText(UNDO).onLast().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals("the list follows the day sheet", 0, shown(TAKEN))
        composeRule.onAllNodesWithText(MARK).onLast().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals("the list follows the day sheet", 1, shown(TAKEN))

        tap("Võetud päevad")
        assertEquals(true, composeRule.onNodeWithTag("medication-log-day-$TODAY").fetchSemanticsNode().config[SemanticsProperties.Selected])
    }

    @Test
    fun `a read-only person sees a taken dose without a button and an open dose not at all`() {
        val takenIds = mutableStateOf(setOf(9L))
        composeRule.setContent {
            PollenPreviewTheme {
                val dose = TodayDose(TODAY, takenIds.value, readOnly = true, onMark = {}, onUndo = {})
                CompositionLocalProvider(LocalTodayDose provides dose) { TodayDoseSection(oneDay, listOf(medicine)) }
            }
        }
        assertEquals(1, shown(TAKEN))
        assertEquals(0, composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().size)

        takenIds.value = emptySet()
        composeRule.waitForIdle()
        assertEquals(0, shown(HEADING) + shown(MARK))
    }

    @Test
    fun `the form names today in English`() {
        show(oneDay, lang = AppLanguage.EN)
        tapCourse()
        assertEquals(1, inFormCount("Today's dose (15.05.2026)"))
        assertEquals(1, inFormCount("Mark as taken"))
    }

    @Test
    fun `the form says that the dose ended a one-day course and after the undo that the dates decide`() {
        show(oneDay)
        openForm()
        assertEquals(1, inFormCount(FROM_DATES))

        tapInForm(MARK)
        assertEquals(listOf(1, 0, 0), listOf(ENDED_BY_DOSE, ENDED_BY_HAND, FROM_DATES).map { inFormCount(it) })

        tapInForm(UNDO)
        assertEquals(listOf(0, 0, 1), listOf(ENDED_BY_DOSE, ENDED_BY_HAND, FROM_DATES).map { inFormCount(it) })
    }

    @Test
    fun `a one-day course ended without a dose still says it was ended by hand`() {
        show(oneDay.copy(status = MedicationStatus.COMPLETED))
        openForm()
        assertEquals(listOf(0, 1), listOf(ENDED_BY_DOSE, ENDED_BY_HAND).map { inFormCount(it) })
    }

    @Test
    fun `a longer course ended by hand says so also when today's dose is taken`() {
        show(oneDay.copy(startDate = "2026-05-01", status = MedicationStatus.COMPLETED), taken = listOf(doseOf(9L)))
        openForm()
        assertEquals(listOf(0, 1), listOf(ENDED_BY_DOSE, ENDED_BY_HAND).map { inFormCount(it) })
    }

    @Test
    fun `the form says in English that the dose ended the course`() {
        show(oneDay.copy(status = MedicationStatus.COMPLETED), taken = listOf(doseOf(9L)), lang = AppLanguage.EN)
        tapCourse()
        assertEquals(1, inFormCount("Ended because the dose was taken"))
    }

    @Test
    fun `a new course has no section`() {
        show(oneDay)
        tap("+ Lisa ravimikuur")
        assertEquals(1, inFormCount("Salvesta"))
        assertEquals(0, inFormCount(HEADING))
    }

    @Test
    fun `a planned course has no section`() {
        show(oneDay.copy(startDate = "2026-06-01", endDate = "2026-06-10"))
        openForm()
        assertEquals(0, inFormCount(HEADING))
    }

    @Test
    fun `an unscheduled day has no section`() {
        show(oneDay.copy(startDate = "2026-05-14", endDate = null, reminderIntervalDays = 2))
        openForm()
        assertEquals(0, inFormCount(HEADING))
    }

    @Test
    fun `marking keeps the unsaved edits and the save then keeps the course completed`() {
        val medications = show(oneDay)
        openForm()
        writeNotes("pärast sööki")

        tapInForm(MARK)
        assertEquals(1, inFormCount("pärast sööki"))
        assertEquals("", medications.entries.single().notes)

        tapInForm("Salvesta")
        val saved = medications.entries.single()
        assertEquals("pärast sööki" to MedicationStatus.COMPLETED, saved.notes to saved.status)
        assertEquals(1, medications.takenLogs.size)
    }

    @Test
    fun `undoing keeps the unsaved edits and the save then keeps the course active`() {
        val medications = show(oneDay.copy(status = MedicationStatus.COMPLETED), taken = listOf(doseOf(9L)))
        openForm()
        writeNotes("pärast sööki")

        tapInForm(UNDO)
        assertEquals(MedicationStatus.ACTIVE, medications.entries.single().status)
        assertEquals(1, inFormCount("pärast sööki"))

        tapInForm("Salvesta")
        val saved = medications.entries.single()
        assertEquals("pärast sööki" to MedicationStatus.ACTIVE, saved.notes to saved.status)
        assertEquals(1, shown(MARK))
    }

    @Test
    fun `closing the form keeps the mark and drops the other edits`() {
        val medications = show(oneDay)
        openForm()
        writeNotes("pärast sööki")
        tapInForm(MARK)

        closeForm()

        assertEquals("", medications.entries.single().notes)
        assertEquals(1, medications.takenLogs.size)
        assertEquals(1, shown(TAKEN))
    }

    @Test
    fun `a course made longer in the form is not completed by the mark`() {
        val medications = show(oneDay)
        openForm()
        tapInForm("Ühekordne ravim")
        tapInForm(MARK)
        tapInForm("Salvesta")

        val saved = medications.entries.single()
        assertEquals(null to MedicationStatus.ACTIVE, saved.endDate to saved.status)
    }

    @Test
    fun `a dose known only from the cloud is undone and the stored one-day course opens again`() {
        sync.remoteOwnMedicationTakenLogs.value = listOf(doseOf(9L))
        val medications = show(oneDay.copy(status = MedicationStatus.COMPLETED))
        assertEquals(1, shown(UNDO))

        tap(UNDO)
        sync.remoteOwnMedicationTakenLogs.value = emptyList()
        composeRule.waitForIdle()

        assertEquals(listOf(medicationTakenFactId(9L, TODAY)), sync.takenLogsDeleted)
        assertEquals(MedicationStatus.ACTIVE, medications.entries.single().status)
        assertEquals(1, shown(MARK))
    }

    @Test
    fun `a linked child's synced one-day course is marked and undone in the form`() {
        sync.linkedChildren.value = listOf(LinkedChild(uid = PERSON, nickname = "Mari", avatar = "🧒", colorIndex = 0))
        contextRepo.transformContext { it.copy(activePerson = PersonTarget.LinkedChild(PERSON)) }
        assertSyncedPerson(sync.childrenMedicationEntries, sync.childrenMedicationRecords, sync.childrenMedicationTakenLogs)
    }

    @Test
    fun `a managed person's synced one-day course is marked and undone in the form`() {
        sync.dependents.value = listOf(DependentPerson(id = PERSON, nickname = "Vanaisa", avatar = "👴", colorIndex = 0))
        contextRepo.transformContext { it.copy(activePerson = PersonTarget.ManagedDependent(PERSON)) }
        assertSyncedPerson(sync.dependentMedicationEntries, sync.dependentMedicationRecords, sync.dependentMedicationTakenLogs)
    }

    private fun assertSyncedPerson(
        courses: MutableStateFlow<Map<String, List<MedicationEntry>>>,
        records: MutableStateFlow<Map<String, List<MedicationRecord>>>,
        doses: MutableStateFlow<Map<String, List<MedicationTakenLog>>>
    ) {
        courses.value = mapOf(PERSON to listOf(oneDay.copy(id = 900L)))
        records.value = mapOf(PERSON to listOf(medicine))
        show()
        openForm()

        tapInForm(MARK)
        assertEquals(listOf(900L), sync.takenLogsUploaded.map { it.medicationEntryId })
        courses.value = mapOf(PERSON to listOf(oneDay.copy(id = 900L, status = MedicationStatus.COMPLETED)))
        doses.value = mapOf(PERSON to listOf(doseOf(900L)))
        composeRule.waitForIdle()
        assertEquals("list and form", 2, shown(TAKEN))

        tapInForm(UNDO)
        assertEquals(listOf(medicationTakenFactId(900L, TODAY)), sync.takenLogsDeleted)
        assertEquals(listOf(MedicationStatus.ACTIVE), sync.medicationEntriesUploaded.map { it.status })
        courses.value = mapOf(PERSON to listOf(oneDay.copy(id = 900L)))
        doses.value = emptyMap()
        composeRule.waitForIdle()
        assertEquals(0, shown(TAKEN))
        assertEquals("list and form", 2, shown(MARK))
    }

    @Test
    fun `a one-day course in the list is marked, undone and marked again with one button`() {
        val medications = show(oneDay)
        val button = buttonId(MARK)

        tap(MARK)
        assertEquals(MedicationStatus.COMPLETED, medications.entries.single().status)
        assertEquals("the taken line stays on the completed course", 1, shown(TAKEN))
        assertEquals("the button is a new node after marking", button, buttonId(UNDO))

        tap(UNDO)
        assertEquals(MedicationStatus.ACTIVE, medications.entries.single().status)
        assertEquals(0, shown(TAKEN))
        assertEquals("the button is a new node after undoing", button, buttonId(MARK))

        tap(MARK)
        assertEquals(1, medications.takenLogs.size)
        assertEquals(button, buttonId(UNDO))
    }

    private companion object {
        const val TODAY = "2026-05-15"
        const val MARK = "Märgi võetuks"
        const val UNDO = "Märgi võtmata"
        const val TAKEN = "✓ Võetud täna"
        const val HEADING = "Tänane annus (15.05.2026)"
        const val FROM_DATES = "Tuleneb kuupäevadest"
        const val ENDED_BY_DOSE = "Lõppes, sest annus on võetud"
        const val ENDED_BY_HAND = "Lõpetatud käsitsi"
        const val PERSON = "person"
        val medicine = MedicationRecord(id = 77L, name = "Proovirohi", category = MedicationCategory.OTHER, isCustom = true)
        val oneDay = MedicationEntry(id = 9L, medicationId = 77L, startDate = TODAY, endDate = TODAY)
    }
}
