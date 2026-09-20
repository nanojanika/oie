package ee.nano.ui.diary

import android.app.Application
import ee.nano.data.local.DiaryDao
import ee.nano.data.remote.OieRepository
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.util.DateUtils
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.clearMocks
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModelTest {

    private val dao = mockk<DiaryDao>()
    private val oieRepo = mockk<OieRepository>(relaxed = true)
    private val application = mockk<Application>(relaxed = true)
    private val profileStore = mockk<IUserProfileRepository>(relaxed = true)
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)

        every { profileStore.getSelectedStation() } returns OieStation.DEFAULT

        every { dao.getAllSymptoms() } returns flowOf(emptyList())
        every { dao.getAllCustomIcons() } returns flowOf(emptyList())
        every { dao.getAllMedications(any()) } returns flowOf(emptyList())
        coEvery { dao.getMedicationTakenLogsForDate(any(), any()) } returns emptyList()
        coEvery { dao.syncMedicationStatuses(any()) } returns emptyList()
        
        coEvery { dao.getDatesWithEntries(any(), any()) } returns emptyList()
        coEvery { dao.getQuickMarksForMonth(any(), any()) } returns emptyList()
        coEvery { dao.getSymptomMarksInRange(any(), any(), any()) } returns emptyList()
        coEvery { dao.getEntriesInRange(any(), any(), any()) } returns emptyList()
        coEvery { dao.getAllSymptomsOnce() } returns emptyList()
        coEvery { dao.getDiarySymptomsInRange(any(), any(), any()) } returns emptyList()
        coEvery { dao.getMedicationEntriesForMonthOwn(any(), any()) } returns emptyList()
        coEvery { dao.getAllMedicationsOnce(any()) } returns emptyList()
        coEvery { dao.getActiveMedicationEntriesOwn() } returns emptyList()
        coEvery { dao.getAllMedicationEntriesOwn() } returns emptyList()
        coEvery { dao.deleteDiarySymptom(any(), any()) } returns Unit
        coEvery { dao.deleteEntry(any()) } returns Unit
        coEvery { dao.deleteSymptomMark(any()) } returns Unit
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test(timeout = 30_000)
    fun `loadCalendar triggers medication status sync`() {
        val viewModel = CalendarViewModel(dao, oieRepo, application)

        testDispatcher.scheduler.runCurrent()

        coVerify { dao.syncMedicationStatuses(DateUtils.today()) }
    }

    @Test(timeout = 30_000)
    fun `local day transition clears only current-day cache and preserves history`() {
        var day = "2026-08-14"
        val yesterdayLog = MedicationTakenLog(id = 91, medicationEntryId = 42, date = day)
        coEvery { dao.getMedicationTakenLogsForDate("2026-08-14", any()) } returns listOf(yesterdayLog)
        coEvery { dao.getMedicationTakenLogsForDate("2026-08-15", any()) } returns emptyList()

        val viewModel = CalendarViewModel(
            dao = dao,
            oieRepo = oieRepo,
            application = application,
            todayProvider = { day }
        )
        testDispatcher.scheduler.runCurrent()
        assertEquals(setOf(42L), viewModel.takenEntryIdsToday.value)

        day = "2026-08-15"
        assertTrue(viewModel.updateCurrentDayIfNeeded())
        assertEquals("2026-08-15", viewModel.currentDay.value)
        assertTrue(viewModel.takenEntryIdsToday.value.isEmpty())
        assertFalse(viewModel.updateCurrentDayIfNeeded())
        coVerify(exactly = 0) { dao.deleteMedicationTakenLog(any()) }
    }

    @Test
    fun `new monitored symptom creates severity seven entry and emits complete save`() {
        val viewModel = createViewModel().apply {
            setActiveTargetUid("active-target")
            setMonitoredSymptomIds(setOf(8L))
        }
        testDispatcher.scheduler.runCurrent()
        val events = mutableListOf<String>()
        val insertedEntry = slot<DiaryEntry>()
        coEvery { dao.getEntriesForDate(TEST_DATE, "explicit-target") } returns emptyList()
        coEvery { dao.insertEntry(capture(insertedEntry)) } answers {
            events += "insert-entry"
            41L
        }
        coEvery { dao.insertDiarySymptom(any()) } answers { events += "insert-symptom" }
        coEvery { dao.getEntriesWithSymptomsInRange(any(), any(), any(), any()) } answers {
            events += "refresh"
            emptyList()
        }
        var saved: Triple<DiaryEntry, List<DiarySymptom>, List<AllergenEntry>>? = null
        viewModel.onDiaryEntrySaved = { entry, symptoms, allergens ->
            events += "callback"
            saved = Triple(entry, symptoms, allergens)
        }

        viewModel.toggleSymptomMark(TEST_DATE, "note", "explicit-target")
        testDispatcher.scheduler.runCurrent()

        assertEquals(TEST_DATE, insertedEntry.captured.date)
        assertEquals("note", insertedEntry.captured.notes)
        assertEquals("explicit-target", insertedEntry.captured.targetUid)
        assertEquals(7, insertedEntry.captured.overallSeverity)
        assertEquals("explicit-target", saved?.first?.targetUid)
        assertEquals(7, saved?.first?.overallSeverity)
        assertEquals(listOf(DiarySymptom(41L, 8L, 7)), saved?.second)
        assertTrue(saved?.third.orEmpty().isEmpty())
        assertEquals(listOf("insert-entry", "insert-symptom", "callback"), events.take(3))
        assertTrue(events.drop(3).all { it == "refresh" })
        assertTrue(events.size > 3)
    }

    @Test
    fun `existing monitored symptom deletes otherwise empty entry`() {
        val entry = DiaryEntry(id = 22L, date = TEST_DATE)
        coEvery { dao.getEntriesForDate(TEST_DATE, null) } returns listOf(entry)
        coEvery { dao.getDiarySymptomsForEntry(22L) } returns listOf(DiarySymptom(22L, 8L, 7))
        coEvery { dao.getAllergensForEntryOnce(22L) } returns emptyList()
        val viewModel = createViewModel().apply { setMonitoredSymptomIds(setOf(8L)) }
        testDispatcher.scheduler.runCurrent()
        val events = mutableListOf<String>()
        coEvery { dao.deleteDiarySymptom(22L, 8L) } answers { events += "delete-symptom" }
        coEvery { dao.deleteEntry(entry) } answers { events += "delete-entry" }
        var deletedId: Long? = null
        var savedCount = 0
        viewModel.onDiaryEntryDeleted = {
            events += "callback-delete"
            deletedId = it
        }
        viewModel.onDiaryEntrySaved = { _, _, _ -> savedCount++ }

        viewModel.toggleSymptomMark(TEST_DATE)
        testDispatcher.scheduler.runCurrent()

        assertEquals(22L, deletedId)
        assertEquals(0, savedCount)
        assertEquals(listOf("delete-symptom", "delete-entry", "callback-delete"), events.take(3))
        coVerify { dao.deleteDiarySymptom(22L, 8L) }
        coVerify { dao.deleteEntry(entry) }
    }

    @Test
    fun `removing monitored symptom preserves notes allergens and remaining symptoms`() {
        val entry = DiaryEntry(id = 22L, date = TEST_DATE, notes = "keep")
        val removed = DiarySymptom(22L, 8L, 7)
        val retained = DiarySymptom(22L, 9L, 4)
        val allergen = AllergenEntry(diaryEntryId = 22L, name = "Dust", category = AllergenCategory.OTHER)
        coEvery { dao.getEntriesForDate(TEST_DATE, null) } returns listOf(entry)
        coEvery { dao.getDiarySymptomsForEntry(22L) } returns listOf(removed, retained)
        coEvery { dao.getAllergensForEntryOnce(22L) } returns listOf(allergen)
        val viewModel = createViewModel().apply { setMonitoredSymptomIds(setOf(8L)) }
        var savedSymptoms: List<DiarySymptom>? = null
        var savedAllergens: List<AllergenEntry>? = null
        viewModel.onDiaryEntrySaved = { _, symptoms, allergens ->
            savedSymptoms = symptoms
            savedAllergens = allergens
        }

        viewModel.toggleSymptomMark(TEST_DATE)
        testDispatcher.scheduler.runCurrent()

        assertEquals(listOf(retained), savedSymptoms)
        assertEquals(listOf(allergen), savedAllergens)
        coVerify { dao.deleteDiarySymptom(22L, 8L) }
        coVerify(exactly = 0) { dao.deleteEntry(any()) }
    }

    @Test
    fun `missing monitored symptom is appended and complete details are emitted`() {
        val entry = DiaryEntry(id = 22L, date = TEST_DATE)
        val existing = DiarySymptom(22L, 9L, 4)
        val allergen = AllergenEntry(diaryEntryId = 22L, name = "Dust", category = AllergenCategory.OTHER)
        coEvery { dao.getEntriesForDate(TEST_DATE, null) } returns listOf(entry)
        coEvery { dao.getDiarySymptomsForEntry(22L) } returns listOf(existing)
        coEvery { dao.getAllergensForEntryOnce(22L) } returns listOf(allergen)
        val inserted = slot<DiarySymptom>()
        coEvery { dao.insertDiarySymptom(capture(inserted)) } returns Unit
        val viewModel = createViewModel().apply { setMonitoredSymptomIds(setOf(8L)) }
        var savedEntry: DiaryEntry? = null
        var savedSymptoms: List<DiarySymptom>? = null
        var savedAllergens: List<AllergenEntry>? = null
        viewModel.onDiaryEntrySaved = { saved, symptoms, allergens ->
            savedEntry = saved
            savedSymptoms = symptoms
            savedAllergens = allergens
        }

        viewModel.toggleSymptomMark(TEST_DATE)
        testDispatcher.scheduler.runCurrent()

        assertEquals(DiarySymptom(22L, 8L, 7), inserted.captured)
        assertEquals(entry, savedEntry)
        assertEquals(listOf(existing, inserted.captured), savedSymptoms)
        assertEquals(listOf(allergen), savedAllergens)
    }

    @Test
    fun `monitored symptom remains a no-op in remote-only mode`() {
        val viewModel = createViewModel().apply {
            setGuestMode(true)
            setMonitoredSymptomIds(setOf(8L))
        }
        testDispatcher.scheduler.runCurrent()
        clearMocks(dao, answers = false, recordedCalls = true)
        var callbackCount = 0
        viewModel.onDiaryEntrySaved = { _, _, _ -> callbackCount++ }
        viewModel.onSymptomMarkToggled = { _, _ -> callbackCount++ }

        viewModel.toggleSymptomMark(TEST_DATE)
        testDispatcher.scheduler.runCurrent()

        assertEquals(0, callbackCount)
        confirmVerified(dao)
    }

    @Test
    fun `legacy local toggle preserves explicit target and callback payloads`() {
        val existing = SymptomMark(id = 31L, date = TEST_DATE, targetUid = "child")
        coEvery { dao.getSymptomMarkForDate(TEST_DATE, "child") } returnsMany listOf(null, existing)
        val inserted = slot<SymptomMark>()
        coEvery { dao.insertSymptomMark(capture(inserted)) } returns 30L
        val viewModel = createViewModel().apply { setActiveTargetUid("active") }
        val callbacks = mutableListOf<Pair<SymptomMark?, Long?>>()
        viewModel.onSymptomMarkToggled = { mark, deletedId -> callbacks += mark to deletedId }

        viewModel.toggleSymptomMark(TEST_DATE, "note", "child")
        testDispatcher.scheduler.runCurrent()
        viewModel.toggleSymptomMark(TEST_DATE, targetUid = "child")
        testDispatcher.scheduler.runCurrent()

        assertEquals("child", callbacks[0].first?.targetUid)
        assertEquals(30L, callbacks[0].first?.id)
        assertEquals(TEST_DATE, inserted.captured.date)
        assertEquals("note", inserted.captured.notes)
        assertEquals("child", inserted.captured.targetUid)
        assertEquals(null to 31L, callbacks[1])
        coVerify { dao.deleteSymptomMark(existing) }
    }

    @Test
    fun `legacy remote-only toggle emits generated mark without local refresh`() {
        val viewModel = createViewModel().apply {
            setActiveTargetUid("active")
            setGuestMode(true)
        }
        testDispatcher.scheduler.runCurrent()
        clearMocks(dao, answers = false, recordedCalls = true)
        var callback: Pair<SymptomMark?, Long?>? = null
        viewModel.onSymptomMarkToggled = { mark, deletedId -> callback = mark to deletedId }

        viewModel.toggleSymptomMark(TEST_DATE, "remote note", "explicit")
        testDispatcher.scheduler.runCurrent()

        assertTrue(callback?.first?.id != 0L)
        assertEquals("explicit", callback?.first?.targetUid)
        assertEquals("remote note", callback?.first?.notes)
        assertEquals(null, callback?.second)
        confirmVerified(dao)
    }

    @Test
    fun `a day mark takes the preselected station`() {
        every { profileStore.getSelectedStation() } returns OieStation.TARTU
        coEvery { dao.getSymptomMarkForDate(TEST_DATE, null) } returns null
        val inserted = slot<SymptomMark>()
        coEvery { dao.insertSymptomMark(capture(inserted)) } returns 30L

        createViewModel().toggleSymptomMark(TEST_DATE)
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.TARTU.id, inserted.captured.stationId)
        assertNotEquals(0, inserted.captured.stationId)
    }

    @Test
    fun `a remote-only day mark takes the preselected station`() {
        every { profileStore.getSelectedStation() } returns OieStation.KURESSAARE
        val viewModel = createViewModel().apply { setGuestMode(true) }
        testDispatcher.scheduler.runCurrent()
        var emitted: SymptomMark? = null
        viewModel.onSymptomMarkToggled = { mark, _ -> emitted = mark }

        viewModel.toggleSymptomMark(TEST_DATE, "remote note")
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.KURESSAARE.id, emitted?.stationId)
    }

    @Test
    fun `a quick mark takes the preselected station`() {
        every { profileStore.getSelectedStation() } returns OieStation.PARNU
        val inserted = slot<QuickMark>()
        coEvery { dao.insertQuickMark(capture(inserted)) } returns 12L
        coEvery { dao.getQuickMarksForDate(any(), any()) } returns emptyList()

        createViewModel().insertQuickMark(TEST_DATE, TimeSlot.FULL_DAY, null, "\uD83E\uDD27")
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.PARNU.id, inserted.captured.stationId)
        assertNotEquals(0, inserted.captured.stationId)
    }

    @Test
    fun `a day mark stored as a diary entry takes the preselected station`() {
        every { profileStore.getSelectedStation() } returns OieStation.JOHVI
        val inserted = slot<DiaryEntry>()
        coEvery { dao.getEntriesForDate(TEST_DATE, null) } returns emptyList()
        coEvery { dao.insertEntry(capture(inserted)) } returns 5L
        coEvery { dao.insertDiarySymptom(any()) } returns Unit
        coEvery { dao.getEntriesWithSymptomsInRange(any(), any(), any(), any()) } returns emptyList()
        coEvery { dao.getSymptomMarkForDate(TEST_DATE, null) } returns null
        val viewModel = createViewModel()
        viewModel.setMonitoredSymptomIds(setOf(7L))
        testDispatcher.scheduler.runCurrent()

        viewModel.toggleSymptomMark(TEST_DATE, "note")
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.JOHVI.id, inserted.captured.stationId)
    }

    private fun createViewModel() =
        CalendarViewModel(dao, oieRepo, application, profileStore = profileStore)

    private companion object {
        const val TEST_DATE = "2026-08-20"
    }
}
