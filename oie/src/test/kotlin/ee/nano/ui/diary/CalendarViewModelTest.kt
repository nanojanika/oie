package ee.nano.ui.diary

import android.app.Application
import ee.nano.testsupport.recordingAppLog
import ee.nano.data.local.AdoptedMedicationEntry
import ee.nano.data.local.DiaryDao
import ee.nano.data.remote.OieRepository
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.notification.MedicationReminderScheduler
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.util.DateUtils
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import ee.nano.ui.common.UndoController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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
import org.junit.Assert.assertNull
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
    fun `new monitored symptom creates an unrated entry and emits complete save`() {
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
        assertEquals(listOf(DiarySymptom(41L, 8L, null)), saved?.second)
        assertTrue(saved?.third.orEmpty().isEmpty())
        assertEquals(listOf("insert-entry", "insert-symptom", "callback"), events.take(3))
        assertTrue(events.drop(3).all { it == "refresh" })
        assertTrue(events.size > 3)
    }

    @Test
    fun `existing monitored symptom deletes otherwise empty entry`() {
        val entry = DiaryEntry(id = 22L, date = TEST_DATE)
        coEvery { dao.getEntriesForDate(TEST_DATE, null) } returns listOf(entry)
        coEvery { dao.getDiarySymptomsForEntry(22L) } returns listOf(DiarySymptom(22L, 8L, null))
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
        val removed = DiarySymptom(22L, 8L, null)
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

        assertEquals(DiarySymptom(22L, 8L, null), inserted.captured)
        assertEquals(entry, savedEntry)
        assertEquals(listOf(existing, inserted.captured), savedSymptoms)
        assertEquals(listOf(allergen), savedAllergens)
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
    fun `a quick mark takes the station the form was showing`() {
        every { profileStore.getSelectedStation() } returns OieStation.PARNU
        val inserted = slot<QuickMark>()
        coEvery { dao.insertQuickMark(capture(inserted)) } returns 12L
        coEvery { dao.getQuickMarksForDate(any(), any()) } returns emptyList()

        createViewModel().insertQuickMark(
            TEST_DATE, TimeSlot.FULL_DAY, null, "\uD83E\uDD27",
            stationId = OieStation.PARNU.id
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.PARNU.id, inserted.captured.stationId)
        assertNotEquals(0, inserted.captured.stationId)
    }

    @Test
    fun `a quick mark follows the form location, not the preselection`() {
        every { profileStore.getSelectedStation() } returns OieStation.TALLINN
        val inserted = slot<QuickMark>()
        coEvery { dao.insertQuickMark(capture(inserted)) } returns 12L
        coEvery { dao.getQuickMarksForDate(any(), any()) } returns emptyList()

        createViewModel().insertQuickMark(
            TEST_DATE, TimeSlot.FULL_DAY, null, "\uD83E\uDD27",
            stationId = OieStation.TARTU.id
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.TARTU.id, inserted.captured.stationId)
    }

    @Test
    fun `a quick mark added on an existing entry follows that entry's station`() {
        every { profileStore.getSelectedStation() } returns OieStation.KURESSAARE
        val inserted = slot<QuickMark>()
        coEvery { dao.insertQuickMark(capture(inserted)) } returns 12L
        coEvery { dao.getQuickMarksForDate(any(), any()) } returns emptyList()

        createViewModel().insertQuickMark(
            TEST_DATE, TimeSlot.FULL_DAY, null, "\uD83E\uDD27",
            stationId = OieStation.PARNU.id
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.PARNU.id, inserted.captured.stationId)
    }

    @Test
    fun `a locally saved quick mark is uploaded under the id Room kept`() {
        val inserted = slot<QuickMark>()
        coEvery { dao.insertQuickMark(capture(inserted)) } coAnswers { firstArg<QuickMark>().id }
        coEvery { dao.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()
        val uploaded = mutableListOf<QuickMark>()
        viewModel.onQuickMarkInserted = { mark ->
            coVerify(exactly = 1) { dao.insertQuickMark(any()) }
            uploaded += mark
        }

        viewModel.insertQuickMark(
            TEST_DATE, TimeSlot.MORNING, 8, "\uD83E\uDD27",
            stationId = OieStation.TARTU.id
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals(1, uploaded.size)
        assertEquals(inserted.captured, uploaded.single())
        assertNotEquals(0L, uploaded.single().id)
        assertEquals(OieStation.TARTU.id, uploaded.single().stationId)
        assertNull(uploaded.single().targetUid)
    }

    @Test
    fun `a quick mark saved for another person is uploaded with that person as target`() {
        coEvery { dao.insertQuickMark(any()) } coAnswers { firstArg<QuickMark>().id }
        coEvery { dao.getQuickMarksForDate(any(), any()) } returns emptyList()
        coEvery { dao.getMedicationEntriesForMonthTarget(any(), any(), any()) } returns emptyList()
        coEvery { dao.getActiveMedicationEntriesTarget(any()) } returns emptyList()
        coEvery { dao.getAllMedicationEntriesTarget(any()) } returns emptyList()
        val viewModel = createViewModel().apply { setActiveTargetUid("child-uid", "Kid") }
        testDispatcher.scheduler.runCurrent()
        var uploaded: QuickMark? = null
        viewModel.onQuickMarkInserted = { mark -> uploaded = mark }

        viewModel.insertQuickMark(
            TEST_DATE, TimeSlot.FULL_DAY, null, "\uD83E\uDD27",
            stationId = OieStation.PARNU.id
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals("child-uid", uploaded?.targetUid)
        assertEquals(OieStation.PARNU.id, uploaded?.stationId)
    }

    @Test
    fun `deleting a local quick mark also deletes the remote copy`() {
        val mark = QuickMark(id = 77L, date = TEST_DATE, timeSlot = TimeSlot.FULL_DAY, hour = null, icon = "\uD83E\uDD27")
        coEvery { dao.deleteQuickMark(mark) } returns Unit
        coEvery { dao.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()
        val deleted = mutableListOf<Long>()
        viewModel.onQuickMarkDeleted = { id -> deleted += id }

        viewModel.deleteQuickMark(mark)
        testDispatcher.scheduler.runCurrent()

        coVerify(exactly = 1) { dao.deleteQuickMark(mark) }
        assertEquals(listOf(77L), deleted)
    }

    @Test
    fun `local quick mark ids of the shown month are exposed`() {
        coEvery { dao.getQuickMarksForMonth(any(), any()) } returns listOf(
            QuickMark(id = 5L, date = TEST_DATE, timeSlot = TimeSlot.FULL_DAY, hour = null, icon = "a"),
            QuickMark(id = 6L, date = TEST_DATE, timeSlot = TimeSlot.FULL_DAY, hour = null, icon = "b")
        )

        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        assertEquals(setOf(5L, 6L), viewModel.localQuickMarkIds.value)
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

    @Test(timeout = 30_000)
    fun `selectDay seeds the form station from the preselection for a new day`() {
        every { profileStore.getSelectedStation() } returns OieStation.TARTU
        stubEmptyDay()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.selectDay(TEST_DATE)
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.TARTU.id, viewModel.selectedDay.value?.stationId)
    }

    @Test(timeout = 30_000)
    fun `switching the shown person closes an open day sheet, renaming them does not`() {
        stubEmptyDay()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()
        viewModel.selectDay(TEST_DATE)
        testDispatcher.scheduler.runCurrent()
        assertNotEquals(null, viewModel.selectedDay.value)

        viewModel.setActiveTargetUid(null, "Mina")
        assertNotEquals("a new name for the same person keeps it", null, viewModel.selectedDay.value)

        viewModel.setActiveTargetUid("kid", "Mari")
        assertNull(viewModel.selectedDay.value)
    }

    @Test(timeout = 30_000)
    fun `selectDay seeds the form station from the existing entry`() {
        every { profileStore.getSelectedStation() } returns OieStation.TALLINN
        stubEmptyDay()
        val existing = DiaryEntry(id = 42, date = TEST_DATE, stationId = OieStation.TARTU.id)
        coEvery { dao.getEntriesForDate(TEST_DATE, null) } returns listOf(existing)
        coEvery { dao.getDiarySymptomsForEntry(42) } returns emptyList()
        coEvery { dao.getAllergensForEntryOnce(42) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.selectDay(TEST_DATE)
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.TARTU.id, viewModel.selectedDay.value?.stationId)
    }

    @Test(timeout = 30_000)
    fun `saveEntry persists the station chosen in the form and leaves the preselection alone`() {
        every { profileStore.getSelectedStation() } returns OieStation.TALLINN
        val inserted = slot<DiaryEntry>()
        coEvery { dao.getEntriesForDate(TEST_DATE, null) } returns emptyList()
        coEvery { dao.insertEntry(capture(inserted)) } answers { inserted.captured.id }
        coEvery { dao.insertDiarySymptom(any()) } returns Unit
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.saveEntry(
            dateStr = TEST_DATE,
            existingEntry = null,
            timeSlot = TimeSlot.FULL_DAY,
            hour = null,
            overallSeverity = 5,
            notes = "",
            selectedSymptoms = emptyMap(),
            allergens = emptyList(),
            stationId = OieStation.PARNU.id
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.PARNU.id, inserted.captured.stationId)
        verify(exactly = 0) { profileStore.setSelectedStation(any()) }
    }

    @Test(timeout = 30_000)
    fun `an untouched location survives a preselection change`() {
        val existing = DiaryEntry(
            id = 42,
            date = TEST_DATE,
            notes = "vana",
            stationId = OieStation.TALLINN.id
        )
        every { profileStore.getSelectedStation() } returns OieStation.KURESSAARE
        val updated = slot<DiaryEntry>()
        coEvery { dao.getEntriesForDate(TEST_DATE, null) } returns listOf(existing)
        coEvery { dao.updateEntry(capture(updated)) } returns Unit
        coEvery { dao.deleteDiarySymptomsByEntry(42) } returns Unit
        coEvery { dao.deleteAllergensByEntry(42) } returns Unit
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.saveEntry(
            dateStr = TEST_DATE,
            existingEntry = existing,
            timeSlot = TimeSlot.FULL_DAY,
            hour = null,
            overallSeverity = 8,
            notes = "uuendatud",
            selectedSymptoms = emptyMap(),
            allergens = emptyList(),
            stationId = existing.stationId
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.TALLINN.id, updated.captured.stationId)
    }

    @Test(timeout = 30_000)
    fun `correcting a day mark persists the station the card was showing`() {
        val existing = SymptomMark(
            id = 7,
            date = TEST_DATE,
            notes = "vana",
            stationId = OieStation.TALLINN.id
        )
        every { profileStore.getSelectedStation() } returns OieStation.KURESSAARE
        val updated = slot<SymptomMark>()
        coEvery { dao.getSymptomMarkForDate(TEST_DATE, null) } returns existing
        coEvery { dao.updateSymptomMark(capture(updated)) } returns Unit
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.updateSymptomMarkNote(TEST_DATE, "uus", OieStation.TARTU.id)
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.TARTU.id, updated.captured.stationId)
        assertEquals("uus", updated.captured.notes)
        assertNotEquals(OieStation.KURESSAARE.id, updated.captured.stationId)
    }

    @Test(timeout = 30_000)
    fun `a note-only day mark edit leaves the stored station untouched`() {
        val existing = SymptomMark(
            id = 7,
            date = TEST_DATE,
            notes = "vana",
            stationId = OieStation.JOHVI.id
        )
        every { profileStore.getSelectedStation() } returns OieStation.KURESSAARE
        val updated = slot<SymptomMark>()
        coEvery { dao.getSymptomMarkForDate(TEST_DATE, null) } returns existing
        coEvery { dao.updateSymptomMark(capture(updated)) } returns Unit
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.updateSymptomMarkNote(TEST_DATE, "uus", existing.stationId)
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.JOHVI.id, updated.captured.stationId)
    }

    @Test(timeout = 30_000)
    fun `correcting a monitored day mark persists the station on the diary entry`() {
        val entry = DiaryEntry(
            id = 42,
            date = TEST_DATE,
            notes = "vana",
            stationId = OieStation.TALLINN.id
        )
        every { profileStore.getSelectedStation() } returns OieStation.KURESSAARE
        val updated = slot<DiaryEntry>()
        coEvery { dao.getEntriesForDate(TEST_DATE, null) } returns listOf(entry)
        coEvery { dao.updateEntry(capture(updated)) } returns Unit
        coEvery { dao.getDiarySymptomsForEntry(42) } returns emptyList()
        coEvery { dao.getAllergensForEntryOnce(42) } returns emptyList()
        coEvery { dao.getEntriesWithSymptomsInRange(any(), any(), any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        viewModel.setMonitoredSymptomIds(setOf(7L))
        testDispatcher.scheduler.runCurrent()

        viewModel.updateSymptomMarkNote(TEST_DATE, "uus", OieStation.TARTU.id)
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.TARTU.id, updated.captured.stationId)
        assertEquals("uus", updated.captured.notes)
    }

    @Test(timeout = 30_000)
    fun `correcting a quick mark persists the new station under the same id`() {
        val mark = QuickMark(
            id = 4242,
            date = TEST_DATE,
            timeSlot = TimeSlot.FULL_DAY,
            icon = "\uD83E\uDD27",
            stationId = OieStation.TALLINN.id
        )
        val updated = slot<QuickMark>()
        coEvery { dao.updateQuickMark(capture(updated)) } returns 1
        coEvery { dao.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.updateQuickMark(mark.copy(stationId = OieStation.PARNU.id))
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.PARNU.id, updated.captured.stationId)
        assertEquals(4242L, updated.captured.id)
        assertEquals("\uD83E\uDD27", updated.captured.icon)
    }

    @Test(timeout = 30_000)
    fun `undoing a quick mark correction restores the original station and id`() {
        val original = QuickMark(
            id = 4242,
            date = TEST_DATE,
            timeSlot = TimeSlot.FULL_DAY,
            icon = "\uD83E\uDD27",
            stationId = OieStation.TALLINN.id
        )
        val writes = mutableListOf<QuickMark>()
        coEvery { dao.updateQuickMark(capture(writes)) } returns 1
        coEvery { dao.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        val controller = UndoController(CoroutineScope(testDispatcher))
        var persisted: QuickMark? = null
        val onUpdated: (QuickMark) -> Unit = { mark ->
            persisted = mark
            viewModel.updateQuickMark(mark)
        }
        onUpdated(original.copy(stationId = OieStation.PARNU.id))
        controller.request(message = "m", actionLabel = "undo") { onUpdated(original) }
        testDispatcher.scheduler.runCurrent()
        assertEquals(OieStation.PARNU.id, persisted?.stationId)

        runBlocking { controller.undo() }
        testDispatcher.scheduler.runCurrent()

        assertEquals(2, writes.size)
        assertEquals(OieStation.TALLINN.id, writes.last().stationId)
        assertEquals(4242L, writes.last().id)
        assertNull("The offer must be consumed once undone.", controller.pending.value)
    }

    @Test(timeout = 30_000)
    fun `a correction to a since-deleted quick mark is not re-uploaded`() {
        val mark = QuickMark(
            id = 4242,
            date = TEST_DATE,
            timeSlot = TimeSlot.FULL_DAY,
            icon = "\uD83E\uDD27",
            stationId = OieStation.TALLINN.id
        )
        coEvery { dao.updateQuickMark(any()) } returns 0
        coEvery { dao.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        var emitted: QuickMark? = null
        viewModel.onQuickMarkCorrected = { emitted = it }
        testDispatcher.scheduler.runCurrent()

        viewModel.updateQuickMark(mark.copy(stationId = OieStation.PARNU.id))
        testDispatcher.scheduler.runCurrent()

        assertNull("A vanished row must not be pushed back to Firestore.", emitted)
    }

    @Test(timeout = 30_000)
    fun `a day-mark correction reports failure when the monitored branch cannot write`() {
        coEvery { dao.getEntriesForDate(TEST_DATE, null) } returns emptyList()
        val viewModel = createViewModel().apply {
            setMonitoredSymptomIds(setOf(7L))
        }
        testDispatcher.scheduler.runCurrent()

        var applied: Boolean? = null
        viewModel.updateSymptomMarkNote(TEST_DATE, "uus", OieStation.TARTU.id) { applied = it }
        testDispatcher.scheduler.runCurrent()

        assertEquals(false, applied)
        coVerify(exactly = 0) { dao.updateEntry(any()) }
    }

    @Test(timeout = 30_000)
    fun `a day-mark correction reports success when the mark is actually updated`() {
        val existing = SymptomMark(
            id = 9L,
            date = TEST_DATE,
            notes = "vana",
            createdAt = 1_000L,
            stationId = OieStation.TALLINN.id
        )
        coEvery { dao.getSymptomMarkForDate(TEST_DATE, null) } returns existing
        coEvery { dao.updateSymptomMark(any()) } returns Unit
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        var applied: Boolean? = null
        viewModel.updateSymptomMarkNote(TEST_DATE, "uus", OieStation.TARTU.id) { applied = it }
        testDispatcher.scheduler.runCurrent()

        assertEquals(true, applied)
    }

    @Test(timeout = 30_000)
    fun `correcting a quick mark re-emits it for an in-place remote upsert`() {
        val mark = QuickMark(
            id = 4242,
            date = TEST_DATE,
            timeSlot = TimeSlot.FULL_DAY,
            icon = "\uD83E\uDD27",
            stationId = OieStation.PARNU.id
        )
        coEvery { dao.updateQuickMark(any()) } returns 1
        coEvery { dao.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        var emitted: QuickMark? = null
        viewModel.onQuickMarkCorrected = { emitted = it }
        testDispatcher.scheduler.runCurrent()

        viewModel.updateQuickMark(mark)
        testDispatcher.scheduler.runCurrent()

        assertEquals(4242L, emitted?.id)
        assertEquals(OieStation.PARNU.id, emitted?.stationId)
    }

    @Test(timeout = 30_000)
    fun `correcting a quick mark leaves the diary entry untouched`() {
        val mark = QuickMark(
            id = 4242,
            date = TEST_DATE,
            timeSlot = TimeSlot.FULL_DAY,
            icon = "\uD83E\uDD27",
            stationId = OieStation.TALLINN.id
        )
        coEvery { dao.updateQuickMark(any()) } returns 1
        coEvery { dao.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.updateQuickMark(mark.copy(stationId = OieStation.PARNU.id))
        testDispatcher.scheduler.runCurrent()

        coVerify(exactly = 0) { dao.updateEntry(any()) }
        coVerify(exactly = 0) { dao.insertEntry(any()) }
    }

    @Test(timeout = 30_000)
    fun `an entry saved for a linked child carries both the child uid and the form station`() {
        every { profileStore.getSelectedStation() } returns OieStation.TALLINN
        val inserted = slot<DiaryEntry>()
        coEvery { dao.getEntriesForDate(TEST_DATE, "child-1") } returns emptyList()
        coEvery { dao.insertEntry(capture(inserted)) } answers { inserted.captured.id }
        coEvery { dao.insertDiarySymptom(any()) } returns Unit
        val viewModel = createViewModel().apply { setActiveTargetUid("child-1") }
        testDispatcher.scheduler.runCurrent()

        viewModel.saveEntry(
            dateStr = TEST_DATE,
            existingEntry = null,
            timeSlot = TimeSlot.FULL_DAY,
            hour = null,
            overallSeverity = 5,
            notes = "",
            selectedSymptoms = emptyMap(),
            allergens = emptyList(),
            stationId = OieStation.TARTU.id
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals("child-1", inserted.captured.targetUid)
        assertEquals(OieStation.TARTU.id, inserted.captured.stationId)
    }

    @Test(timeout = 30_000)
    fun `the entry form produces the same station for owner and child alike`() {
        listOf(null, "child-1", "dependent-7").forEach { targetUid ->
            clearMocks(dao, answers = false, recordedCalls = true, verificationMarks = true)
            every { profileStore.getSelectedStation() } returns OieStation.TALLINN
            val inserted = slot<DiaryEntry>()
            coEvery { dao.getEntriesForDate(TEST_DATE, targetUid) } returns emptyList()
            coEvery { dao.insertEntry(capture(inserted)) } answers { inserted.captured.id }
            coEvery { dao.insertDiarySymptom(any()) } returns Unit
            val viewModel = createViewModel().apply { setActiveTargetUid(targetUid) }
            testDispatcher.scheduler.runCurrent()

            viewModel.saveEntry(
                dateStr = TEST_DATE,
                existingEntry = null,
                timeSlot = TimeSlot.FULL_DAY,
                hour = null,
                overallSeverity = 5,
                notes = "",
                selectedSymptoms = emptyMap(),
                allergens = emptyList(),
                stationId = OieStation.PARNU.id
            )
            testDispatcher.scheduler.runCurrent()

            assertEquals(
                "Station outcome differed for targetUid=$targetUid",
                OieStation.PARNU.id,
                inserted.captured.stationId
            )
            assertEquals(targetUid, inserted.captured.targetUid)
        }
    }

    @Test(timeout = 30_000)
    fun `a quick mark corrected for a linked child keeps its uid id and new station`() {
        val mark = QuickMark(
            id = 4242,
            date = TEST_DATE,
            timeSlot = TimeSlot.FULL_DAY,
            icon = "\uD83E\uDD27",
            targetUid = "child-1",
            stationId = OieStation.TALLINN.id
        )
        val updated = slot<QuickMark>()
        coEvery { dao.updateQuickMark(capture(updated)) } returns 1
        coEvery { dao.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel().apply { setActiveTargetUid("child-1") }
        testDispatcher.scheduler.runCurrent()

        viewModel.updateQuickMark(mark.copy(stationId = OieStation.TARTU.id))
        testDispatcher.scheduler.runCurrent()

        assertEquals("child-1", updated.captured.targetUid)
        assertEquals(OieStation.TARTU.id, updated.captured.stationId)
        assertEquals(4242L, updated.captured.id)
    }

    @Test(timeout = 30_000)
    fun `a new day mark for a child still takes the parent preselection`() {
        every { profileStore.getSelectedStation() } returns OieStation.JOHVI
        val inserted = slot<SymptomMark>()
        coEvery { dao.getSymptomMarkForDate(TEST_DATE, "child-1") } returns null
        coEvery { dao.insertSymptomMark(capture(inserted)) } returns 1L
        coEvery { dao.getEntriesWithSymptomsInRange(any(), any(), any(), any()) } returns emptyList()
        val viewModel = createViewModel().apply { setActiveTargetUid("child-1") }
        testDispatcher.scheduler.runCurrent()

        viewModel.toggleSymptomMark(TEST_DATE, "uus")
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.JOHVI.id, inserted.captured.stationId)
    }

    private fun stubEmptyDay() {
        coEvery { dao.getEntriesForDate(TEST_DATE, null) } returns emptyList()
        coEvery { dao.getQuickMarksForDate(TEST_DATE, null) } returns emptyList()
        coEvery { dao.getMedicationEntriesForDate(TEST_DATE, null) } returns emptyList()
    }

    @Test
    fun `a new medication course gets a minted id shared by Room and the upload`() {
        val inserted = slot<MedicationEntry>()
        coEvery { dao.insertMedicationEntryWithFreshId(capture(inserted)) } coAnswers {
            firstArg<MedicationEntry>().let { it.copy(id = it.id.takeIf { id -> id != 0L } ?: 1L) }
        }
        coEvery { dao.getMedicationEntryByMatch(any(), any(), any()) } returns null
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()
        val uploaded = mutableListOf<MedicationEntry>()
        viewModel.onMedicationEntryInserted = { uploaded += it }

        viewModel.insertMedicationEntry(MedicationEntry(medicationId = 3L, startDate = TEST_DATE))
        testDispatcher.scheduler.runCurrent()

        val id = uploaded.single().id
        assertNotEquals(0L, id)
        assertNotEquals(1L, id)
        assertEquals(id, inserted.captured.id)
    }

    @Test
    fun `a new course with a reminder is scheduled under the minted id`() {
        mockkObject(MedicationReminderScheduler)
        try {
            val scheduled = slot<MedicationEntry>()
            every { MedicationReminderScheduler.scheduleReminder(any(), capture(scheduled), any(), any()) } returns Unit
            val inserted = slot<MedicationEntry>()
            coEvery { dao.insertMedicationEntryWithFreshId(capture(inserted)) } coAnswers {
                firstArg<MedicationEntry>().let { it.copy(id = it.id.takeIf { id -> id != 0L } ?: 1L) }
            }
            coEvery { dao.getMedicationEntryByMatch(any(), any(), any()) } returns null
            val viewModel = createViewModel()
            testDispatcher.scheduler.runCurrent()
            var uploaded: MedicationEntry? = null
            viewModel.onMedicationEntryInserted = { uploaded = it }

            viewModel.insertMedicationEntry(
                MedicationEntry(medicationId = 3L, startDate = TEST_DATE, reminderEnabled = true)
            )
            testDispatcher.scheduler.runCurrent()

            assertNotEquals(0L, scheduled.captured.id)
            assertNotEquals(1L, scheduled.captured.id)
            assertEquals(inserted.captured.id, scheduled.captured.id)
            assertEquals(uploaded?.id, scheduled.captured.id)
        } finally {
            unmockkObject(MedicationReminderScheduler)
        }
    }

    @Test
    fun `a matching or explicitly keyed medication course keeps its id`() {
        coEvery { dao.getMedicationEntryByMatch(3L, TEST_DATE, null) } returns
            MedicationEntry(id = 11L, medicationId = 3L, startDate = TEST_DATE)
        coEvery { dao.getMedicationEntryByMatch(4L, TEST_DATE, null) } returns null
        coEvery { dao.updateMedicationEntry(any()) } returns Unit
        coEvery { dao.insertMedicationEntryWithFreshId(any()) } coAnswers { firstArg() }
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()
        var updated: MedicationEntry? = null
        var inserted: MedicationEntry? = null
        viewModel.onMedicationEntryUpdated = { updated = it }
        viewModel.onMedicationEntryInserted = { inserted = it }

        viewModel.insertMedicationEntry(MedicationEntry(medicationId = 3L, startDate = TEST_DATE))
        viewModel.insertMedicationEntry(MedicationEntry(id = 22L, medicationId = 4L, startDate = TEST_DATE))
        testDispatcher.scheduler.runCurrent()

        assertEquals(11L, updated?.id)
        assertEquals(22L, inserted?.id)
        coVerify(exactly = 1) { dao.insertMedicationEntryWithFreshId(match { it.id == 22L }) }
    }

    @Test
    fun `a new custom medication gets a minted id shared by Room and the upload`() {
        val inserted = slot<MedicationRecord>()
        coEvery { dao.insertMedicationWithFreshId(capture(inserted)) } coAnswers {
            firstArg<MedicationRecord>().let { it.copy(id = it.id.takeIf { id -> id != 0L } ?: 1L) }
        }
        coEvery { dao.getMedicationByName(any(), any()) } returns null
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()
        val uploaded = mutableListOf<MedicationRecord>()
        viewModel.onMedicationRecordInserted = { uploaded += it }

        viewModel.insertMedicationRecord(MedicationRecord(name = "Oma rohi", isCustom = true))
        testDispatcher.scheduler.runCurrent()

        val id = uploaded.single().id
        assertNotEquals(0L, id)
        assertNotEquals(1L, id)
        assertEquals(id, inserted.captured.id)
    }

    @Test
    fun `an existing or explicitly keyed custom medication keeps its id`() {
        coEvery { dao.getMedicationByName("Olemas", null) } returns MedicationRecord(id = 11L, name = "Olemas", isCustom = true)
        coEvery { dao.getMedicationByName("Uus", null) } returns null
        coEvery { dao.updateMedication(any()) } returns Unit
        coEvery { dao.insertMedicationWithFreshId(any()) } coAnswers { firstArg() }
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()
        val uploaded = mutableListOf<MedicationRecord>()
        viewModel.onMedicationRecordInserted = { uploaded += it }

        viewModel.insertMedicationRecord(MedicationRecord(name = "Olemas", isCustom = true))
        viewModel.insertMedicationRecord(MedicationRecord(id = 22L, name = "Uus", isCustom = true))
        testDispatcher.scheduler.runCurrent()

        assertEquals(listOf(11L, 22L), uploaded.map { it.id })
        coVerify(exactly = 1) { dao.insertMedicationWithFreshId(match { it.id == 22L }) }
    }

    @Test
    fun `adopting a remote course uses the shared adoption rule for the shown person`() {
        val remoteRecord = MedicationRecord(id = 700L, name = "Vanema rohi", isCustom = true)
        val remoteEntry = MedicationEntry(id = 900L, medicationId = 700L, startDate = TEST_DATE, targetUid = "remote-uid")
        coEvery { dao.adoptMedicationEntry(remoteEntry, remoteRecord, null) } returns
            AdoptedMedicationEntry(remoteEntry.copy(id = 5L, remoteId = 900L, targetUid = null), inserted = true)
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.adoptRemoteMedicationEntry(remoteEntry, remoteRecord)
        testDispatcher.scheduler.runCurrent()

        coVerify(exactly = 1) { dao.adoptMedicationEntry(remoteEntry, remoteRecord, null) }
    }

    @Test
    fun `a failed or refused adoption does not crash`() {
        recordingAppLog { lines ->
            coEvery { dao.adoptMedicationEntry(any(), null, null) } returns null
            coEvery { dao.adoptMedicationEntry(any(), match { it.id == 1L }, null) } throws IllegalStateException("boom")
            val viewModel = createViewModel()
            testDispatcher.scheduler.runCurrent()

            viewModel.adoptRemoteMedicationEntry(MedicationEntry(id = 901L, medicationId = 701L, startDate = TEST_DATE), null)
            viewModel.adoptRemoteMedicationEntry(
                MedicationEntry(id = 902L, medicationId = 1L, startDate = TEST_DATE),
                MedicationRecord(id = 1L, name = "X")
            )
            testDispatcher.scheduler.runCurrent()

            coVerify(exactly = 2) { dao.adoptMedicationEntry(any(), any(), null) }
            assertEquals(2, lines.count { it.priority == android.util.Log.WARN && it.tag == "CalendarViewModel" })
        }
    }

    @Test
    fun `a new course for a remote-only medication adopts its record first and a failed save does not crash`() {
        recordingAppLog { lines ->
            val remoteRecord = MedicationRecord(id = 700L, name = "Nasonex", isCustom = true)
            coEvery { dao.getMedicationRecord(700L) } returns null
            coEvery { dao.adoptMedicationRecord(remoteRecord, null) } returns 12L
            coEvery { dao.getMedicationEntryByMatch(any(), any(), any()) } returns null
            val inserted = mutableListOf<MedicationEntry>()
            coEvery { dao.insertMedicationEntryWithFreshId(capture(inserted)) } coAnswers { firstArg() } andThenThrows
                IllegalStateException("boom")
            val viewModel = createViewModel()
            testDispatcher.scheduler.runCurrent()

            viewModel.insertMedicationEntry(MedicationEntry(medicationId = 700L, startDate = TEST_DATE), remoteRecord)
            viewModel.insertMedicationEntry(MedicationEntry(medicationId = 3L, startDate = TEST_DATE))
            testDispatcher.scheduler.runCurrent()

            assertEquals(listOf(12L, 3L), inserted.map { it.medicationId })
            val failure = lines.single { it.tag == "CalendarViewModel" }
            assertEquals("insertMedicationEntry failed", failure.message)
            assertEquals("boom", failure.error?.message)
        }
    }

    @Test
    fun `deleting an adopted course deletes the remote document under its remote id`() {
        mockkObject(MedicationReminderScheduler)
        try {
            every { MedicationReminderScheduler.cancelReminder(any(), any(), any()) } returns Unit
            coEvery { dao.deleteMedicationEntry(any()) } returns Unit
            val viewModel = createViewModel()
            testDispatcher.scheduler.runCurrent()
            val deleted = mutableListOf<Long>()
            viewModel.onMedicationEntryDeleted = { id, _ -> deleted += id }

            viewModel.deleteMedicationEntry(MedicationEntry(id = 7L, medicationId = 3L, startDate = TEST_DATE, remoteId = 900L))
            viewModel.deleteMedicationEntry(MedicationEntry(id = 8L, medicationId = 3L, startDate = TEST_DATE))
            testDispatcher.scheduler.runCurrent()

            assertEquals(listOf(900L, 8L), deleted)
            verify { MedicationReminderScheduler.cancelReminder(any(), 900L, null) }
            verify { MedicationReminderScheduler.cancelReminder(any(), 7L, null) }
        } finally {
            unmockkObject(MedicationReminderScheduler)
        }
    }

    @Test
    fun `editing a course cancels its old alarm and schedules the edited one`() {
        mockkObject(MedicationReminderScheduler)
        try {
            every { MedicationReminderScheduler.cancelReminder(any(), any(), any()) } returns Unit
            val scheduled = slot<MedicationEntry>()
            every { MedicationReminderScheduler.scheduleReminder(any(), capture(scheduled), any(), any()) } returns Unit
            val stored = MedicationEntry(
                id = 5L, medicationId = 3L, startDate = TEST_DATE, reminderEnabled = true,
                reminderTime = "08:00", remoteId = 900L
            )
            coEvery { dao.getMedicationEntry(5L) } returns stored
            coEvery { dao.updateMedicationEntry(any()) } returns Unit
            val viewModel = createViewModel()
            testDispatcher.scheduler.runCurrent()

            viewModel.updateMedicationEntry(stored.copy(reminderTime = "21:15", endDate = "2026-12-31", remoteId = null))
            testDispatcher.scheduler.runCurrent()

            verifyOrder {
                MedicationReminderScheduler.cancelReminder(any(), 900L, null)
                MedicationReminderScheduler.cancelReminder(any(), 5L, null)
                MedicationReminderScheduler.scheduleReminder(any(), any(), any(), any())
            }
            coVerify { dao.updateMedicationEntry(match { it.remoteId == 900L && it.reminderTime == "21:15" }) }
            assertEquals("21:15", scheduled.captured.reminderTime)
            assertEquals("2026-12-31", scheduled.captured.endDate)
            assertEquals(900L, scheduled.captured.remoteId)
        } finally {
            unmockkObject(MedicationReminderScheduler)
        }
    }

    @Test
    fun `an edit that turns the reminder off only cancels the alarm`() {
        mockkObject(MedicationReminderScheduler)
        try {
            every { MedicationReminderScheduler.cancelReminder(any(), any(), any()) } returns Unit
            every { MedicationReminderScheduler.scheduleReminder(any(), any(), any(), any()) } returns Unit
            val stored = MedicationEntry(id = 5L, medicationId = 3L, startDate = TEST_DATE, reminderEnabled = true)
            coEvery { dao.getMedicationEntry(5L) } returns stored
            coEvery { dao.updateMedicationEntry(any()) } returns Unit
            val viewModel = createViewModel()
            testDispatcher.scheduler.runCurrent()

            viewModel.updateMedicationEntry(stored.copy(reminderEnabled = false))
            testDispatcher.scheduler.runCurrent()

            verify { MedicationReminderScheduler.cancelReminder(any(), 5L, null) }
            verify(exactly = 0) { MedicationReminderScheduler.scheduleReminder(any(), any(), any(), any()) }
        } finally {
            unmockkObject(MedicationReminderScheduler)
        }
    }

    @Test
    fun `saving over a matching course replaces that course's alarm`() {
        mockkObject(MedicationReminderScheduler)
        try {
            every { MedicationReminderScheduler.cancelReminder(any(), any(), any()) } returns Unit
            val scheduled = slot<MedicationEntry>()
            every { MedicationReminderScheduler.scheduleReminder(any(), capture(scheduled), any(), any()) } returns Unit
            coEvery { dao.getMedicationEntryByMatch(3L, TEST_DATE, null) } returns MedicationEntry(
                id = 11L, medicationId = 3L, startDate = TEST_DATE, reminderEnabled = true, remoteId = 910L
            )
            coEvery { dao.updateMedicationEntry(any()) } returns Unit
            val viewModel = createViewModel()
            testDispatcher.scheduler.runCurrent()

            viewModel.insertMedicationEntry(
                MedicationEntry(medicationId = 3L, startDate = TEST_DATE, reminderEnabled = true, reminderTime = "10:00")
            )
            testDispatcher.scheduler.runCurrent()

            verifyOrder {
                MedicationReminderScheduler.cancelReminder(any(), 910L, null)
                MedicationReminderScheduler.cancelReminder(any(), 11L, null)
                MedicationReminderScheduler.scheduleReminder(any(), any(), any(), any())
            }
            assertEquals(11L, scheduled.captured.id)
            assertEquals(910L, scheduled.captured.remoteId)
            assertEquals("10:00", scheduled.captured.reminderTime)
        } finally {
            unmockkObject(MedicationReminderScheduler)
        }
    }

    private fun createViewModel() =
        CalendarViewModel(dao, oieRepo, application, profileStore = profileStore)

    private companion object {
        const val TEST_DATE = "2026-08-20"
    }
}
