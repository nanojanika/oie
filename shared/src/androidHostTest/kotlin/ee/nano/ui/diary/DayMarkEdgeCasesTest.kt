package ee.nano.ui.diary

import ee.nano.testsupport.answerTransactionsWithSteps
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.domain.sync.RemoteCleanupFlush
import kotlinx.coroutines.Job
import ee.nano.testsupport.diaryEntriesDeleted
import ee.nano.testsupport.diaryEntriesUploaded
import ee.nano.testsupport.symptomMarksToggled
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.model.SyncState
import ee.nano.domain.model.DiaryEntryWithRows
import ee.nano.domain.model.UserProfile
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.calendarViewModel

@OptIn(ExperimentalCoroutinesApi::class)
class DayMarkEdgeCasesTest {

    private val medications = FakeMedicationRepository()

    private val diaryEntries = mockk<IDiaryEntryRepository>(relaxed = true)
    private val symptomCatalog = mockk<ISymptomCatalogRepository>(relaxed = true)
    private val dayMarks = mockk<IDayMarkRepository>(relaxed = true)
    private val pollenRepo = mockk<IPollenRepository>(relaxed = true)
    private val pendingCleanups = mockk<IPendingCleanupRepository>(relaxed = true)
    private val profileStore = mockk<IUserProfileRepository>(relaxed = true)
    private val sync = FakeSyncRoles().apply { currentUid.value = "me" }
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        diaryEntries.answerTransactionsWithSteps(pendingCleanups)
        Dispatchers.setMain(dispatcher)
        every { profileStore.getSelectedStation() } returns PollenStation.DEFAULT
        every { profileStore.profileFlow } returns MutableStateFlow(UserProfile())
        every { symptomCatalog.getAllSymptoms() } returns flowOf(emptyList())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun createViewModel() = calendarViewModel(
        sync = sync,
        medications = medications,
        diaryEntries = diaryEntries,
        symptomCatalog = symptomCatalog,
        dayMarks = dayMarks,
        pollenRepo = pollenRepo,
        reminderScheduler = FakeMedicationReminderScheduler(),
        pendingCleanups = pendingCleanups,
        profileStore = profileStore
    )
        .also { dispatcher.scheduler.runCurrent() }

    @Test
    fun `a second tap racing the first un-marks the day instead of being dropped`() {
        var stored: SymptomMark? = null
        coEvery { dayMarks.getSymptomMarkForDate(DATE, null) } coAnswers {
            yield()
            stored
        }
        coEvery { dayMarks.insertSymptomMark(any()) } coAnswers { firstArg<SymptomMark>().also { stored = it }.id }
        coEvery { dayMarks.deleteSymptomMark(any()) } coAnswers { stored = null }
        val viewModel = createViewModel()

        viewModel.toggleSymptomMark(DATE)
        viewModel.toggleSymptomMark(DATE)
        dispatcher.scheduler.runCurrent()
        val events = sync.symptomMarksToggled.map { (inserted, deleted) -> if (inserted != null) "insert" else "delete $deleted" }

        assertNull(stored)
        assertEquals(2, events.size)
        assertEquals("insert", events[0])
        assertTrue(events[1], events[1].startsWith("delete"))
    }

    @Test
    fun `a tap that removes a mark offers it back and the restore brings back the same mark`() {
        val original = SymptomMark(id = 4L, date = DATE, createdAt = 7L, stationId = PollenStation.TARTU.id)
        var stored: SymptomMark? = original
        coEvery { dayMarks.getSymptomMarkForDate(DATE, null) } coAnswers { stored }
        coEvery { dayMarks.insertSymptomMark(any()) } coAnswers { firstArg<SymptomMark>().also { stored = it }.id }
        coEvery { dayMarks.deleteSymptomMark(any()) } coAnswers { stored = null }
        val viewModel = createViewModel()
        val offered = mutableListOf<RemovedDayMark>()
        var applied: Boolean? = null

        viewModel.toggleSymptomMark(DATE) { offered += it }
        dispatcher.scheduler.runCurrent()
        val removed = offered.single()
        assertEquals(original to null, removed.mark to removed.personKey)

        viewModel.restoreDayMark(removed) { applied = it }
        dispatcher.scheduler.runCurrent()

        assertEquals(true, applied)
        val restored = requireNotNull(stored)
        assertEquals("the same mark, written anew", original, restored.copy(syncState = original.syncState, updatedAt = original.updatedAt))
        assertEquals(listOf(null to 4L, restored to null), sync.symptomMarksToggled)
    }

    @Test
    fun `a restore that fails reports nothing restored`() {
        coEvery { dayMarks.getSymptomMarkForDate(DATE, null) } returns null
        coEvery { dayMarks.insertSymptomMark(any()) } throws IllegalStateException("disk full")
        val viewModel = createViewModel()
        var applied: Boolean? = null

        viewModel.restoreDayMark(RemovedDayMark(SymptomMark(id = 4L, date = DATE), RemovedDayMark.Home.Local(null))) { applied = it }
        dispatcher.scheduler.runCurrent()

        assertEquals(false, applied)
    }

    @Test
    fun `saving a mark's card corrects that mark and deletes nothing`() {
        val plain = SymptomMark(id = 3, date = DATE, notes = "vana", stationId = PollenStation.TALLINN.id)
        coEvery { dayMarks.getSymptomMarkForDate(DATE, null) } returns plain
        val updated = slot<SymptomMark>()
        coEvery { dayMarks.updateSymptomMark(capture(updated)) } returns Unit
        val viewModel = createViewModel()
        var applied: Boolean? = null

        viewModel.updateSymptomMarkNote(DATE, "uus", PollenStation.PARNU.id, DayMarkRef(3)) { applied = it }
        dispatcher.scheduler.runCurrent()

        assertEquals(true, applied)
        assertEquals(PollenStation.PARNU.id, updated.captured.stationId)
        assertEquals("uus", updated.captured.notes)
        coVerify(exactly = 0) { dayMarks.deleteSymptomMark(any()) }
        coVerify(exactly = 0) { diaryEntries.updateEntry(any()) }
    }

    @Test
    fun `the new-mark save on a day marked meanwhile keeps the mark and adds the note`() {
        val existing = SymptomMark(id = 3, date = DATE, notes = "hommik")
        coEvery { dayMarks.getSymptomMarkForDate(DATE, null) } returns existing
        val updated = slot<SymptomMark>()
        coEvery { dayMarks.updateSymptomMark(capture(updated)) } returns Unit
        val viewModel = createViewModel()

        viewModel.markDay(DATE, "õhtu")
        dispatcher.scheduler.runCurrent()

        assertEquals("hommik\nõhtu", updated.captured.notes)
        coVerify(exactly = 0) { dayMarks.deleteSymptomMark(any()) }
        coVerify(exactly = 0) { dayMarks.insertSymptomMark(any()) }
    }

    @Test
    fun `deleting a mark's card removes that mark`() {
        val plain = SymptomMark(id = 3, date = DATE)
        coEvery { dayMarks.getSymptomMarkForDate(DATE, null) } returns plain
        val viewModel = createViewModel()

        viewModel.removeSymptomMark(DATE, 3)
        dispatcher.scheduler.runCurrent()

        coVerify(exactly = 1) { dayMarks.deleteSymptomMark(plain) }
        coVerify(exactly = 0) { diaryEntries.insertDiarySymptom(any()) }
    }

    @Test
    fun `saving a synced entry's form on a day that now has a local entry merges into it`() {
        val local = DiaryEntry(id = 10, date = DATE, notes = "kohalik", overallSeverity = 4, stationId = PollenStation.TARTU.id)
        val synced = DiaryEntry(id = 77, date = DATE, notes = "sünkroonitud", overallSeverity = 6)
        coEvery { diaryEntries.getEntriesForDate(DATE, null) } returns listOf(local)
        coEvery { diaryEntries.getDiarySymptomsForEntry(10) } returns listOf(DiarySymptom(10, 1, 2))
        coEvery {
            diaryEntries.getAllergensForEntryOnce(10)
        } returns listOf(AllergenEntry(id = 5, diaryEntryId = 10, name = "Kask", category = AllergenCategory.FOOD, severity = 2))
        val updated = slot<DiaryEntry>()
        val insertedSymptoms = slot<List<DiarySymptom>>()
        val insertedAllergens = slot<List<AllergenEntry>>()
        coEvery { diaryEntries.replaceEntryRows(capture(updated), capture(insertedSymptoms), capture(insertedAllergens)) } returns Unit
        var flushes = 0
        val queued = slot<PendingRemoteCleanup>()
        coEvery { pendingCleanups.insertPendingRemoteCleanup(capture(queued)) } returns 1L
        val viewModel = calendarViewModel(
            sync = sync,
            medications = medications,
            diaryEntries = diaryEntries,
            symptomCatalog = symptomCatalog,
            dayMarks = dayMarks,
            pollenRepo = pollenRepo,
            reminderScheduler = FakeMedicationReminderScheduler(),
            pendingCleanups = pendingCleanups,
            profileStore = profileStore,
            cleanupFlush = RemoteCleanupFlush {
                flushes++
                Job().apply { complete() }
            },
        ).also { dispatcher.scheduler.runCurrent() }

        viewModel.saveEntry(
            dateStr = DATE,
            existingEntry = synced,
            timeSlot = TimeSlot.FULL_DAY,
            hour = null,
            overallSeverity = 6,
            notes = "sünkroonitud",
            selectedSymptoms = mapOf(1L to 4, 2L to null),
            allergens = listOf(AllergenEntry(diaryEntryId = 77, name = "Kask", category = AllergenCategory.FOOD, severity = 5)),
            stationId = PollenStation.PARNU.id
        )
        dispatcher.scheduler.runCurrent()

        coVerify(exactly = 0) { diaryEntries.insertEntry(any()) }
        assertEquals(10L, updated.captured.id)
        assertEquals("kohalik\nsünkroonitud", updated.captured.notes)
        assertEquals(6, updated.captured.overallSeverity)
        assertEquals("the day's entry keeps its own city", PollenStation.TARTU.id, updated.captured.stationId)
        assertEquals(setOf(DiarySymptom(10, 1, 4), DiarySymptom(10, 2, null)), insertedSymptoms.captured.toSet())
        assertEquals(listOf(5), insertedAllergens.captured.map { it.severity })
        assertEquals("the survivor is uploaded", listOf(10L), sync.diaryEntriesUploaded.map { it.first.id })
        assertEquals(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 77, survivorId = 10, targetUid = null), queued.captured)
        assertEquals(1, flushes)
        assertTrue("the synced document goes through the queue, not a fire-and-forget delete", sync.diaryEntriesDeleted.isEmpty())
    }

    @Test
    fun `a plain mark card whose mark was replaced reports nothing written`() {
        coEvery { dayMarks.getSymptomMarkForDate(DATE, null) } returns SymptomMark(id = 99, date = DATE)
        val viewModel = createViewModel()
        var applied: Boolean? = null

        viewModel.updateSymptomMarkNote(DATE, "uus", PollenStation.TARTU.id, DayMarkRef(3)) { applied = it }
        dispatcher.scheduler.runCurrent()

        assertEquals(false, applied)
        coVerify(exactly = 0) { dayMarks.updateSymptomMark(any()) }
    }

    @Test
    fun `a synced symptom this phone lacks is matched by name or created on save`() {
        coEvery { diaryEntries.getEntriesForDate(DATE, null) } returns emptyList()
        val catalogue = mutableListOf(SymptomRecord(id = 17, nameEt = "Kõhuvalu", icon = "🤢", isCustom = true))
        coEvery { symptomCatalog.getAllSymptomsOnce() } coAnswers { catalogue.toList() }
        coEvery { symptomCatalog.insertSymptom(any()) } coAnswers {
            catalogue += firstArg<SymptomRecord>().copy(id = 40L)
            40L
        }
        val inserted = mutableListOf<DiarySymptom>()
        coEvery { diaryEntries.insertDiarySymptom(any()) } coAnswers { inserted += firstArg<DiarySymptom>() }
        coEvery { diaryEntries.insertEntry(any()) } coAnswers { firstArg<DiaryEntry>().id }
        val viewModel = createViewModel()

        viewModel.saveEntry(
            dateStr = DATE,
            existingEntry = null,
            timeSlot = TimeSlot.FULL_DAY,
            hour = null,
            overallSeverity = 5,
            notes = "",
            selectedSymptoms = mapOf(-2L to 3, -3L to null, 1L to 2),
            allergens = emptyList(),
            stationId = PollenStation.DEFAULT.id,
            syncedSymptomRecords = listOf(
                SymptomRecord(id = -2, nameEt = " Kõhuvalu", icon = "🤢", isCustom = true),
                SymptomRecord(id = -3, nameEt = "Kõrvavalu", icon = "👂", isCustom = true)
            )
        )
        dispatcher.scheduler.runCurrent()

        assertEquals(setOf(17L to 3, 40L to null, 1L to 2), inserted.map { it.symptomId to it.severity }.toSet())
        coVerify(exactly = 1) { symptomCatalog.insertSymptom(SymptomRecord(nameEt = "Kõrvavalu", icon = "👂", isCustom = true)) }
        @Suppress("UNCHECKED_CAST")
        val uploadedRecords = sync.calls.single { it.name == "uploadDiaryEntryFull" }.args[4] as List<SymptomRecord>
        assertEquals("the upload carries the record the save just created", setOf("Kõhuvalu", "Kõrvavalu"), uploadedRecords.map { it.nameEt }.toSet())
    }

    @Test
    fun `the sheet places a synced entry's symptoms on this phone's catalogue by record`() {
        coEvery { diaryEntries.getEntriesForDate(DATE, null) } returns emptyList()
        coEvery { symptomCatalog.getAllSymptomsOnce() } returns listOf(SymptomRecord(id = 17, nameEt = "Kõhuvalu", icon = "🤢", isCustom = true))
        val remote = DiaryEntryWithDetails(
            entry = DiaryEntry(id = 77, date = DATE),
            symptoms = listOf(DiarySymptom(77, 42, 3), DiarySymptom(77, 43, null)),
            allergens = emptyList(),
            symptomRecords = listOf(
                SymptomRecord(id = 42, nameEt = "Kõhuvalu", icon = "🤢", isCustom = true),
                SymptomRecord(id = 43, nameEt = "Kõrvavalu", icon = "👂", isCustom = true)
            )
        )
        val viewModel = createViewModel()

        viewModel.selectDay(DATE, SyncedDayRows(ownerUid = null, diaryDetails = listOf(remote)))
        dispatcher.scheduler.runCurrent()

        val day = viewModel.selectedDay.value!!
        assertEquals(mapOf(17L to 3, -2L to null), day.initialSelectedSymptoms)
        assertEquals(listOf("Kõrvavalu"), day.syncedSymptomRecords.map { it.nameEt })
        assertFalse(day.syncedSymptomRecords.any { it.id >= 0 })
    }

    @Test
    fun `the sheet shows the local entry over another phone's entry and an older copy, and a newer correction of it`() {
        coEvery { symptomCatalog.getAllSymptomsOnce() } returns listOf(SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧"))
        val local = DiaryEntry(id = 77, date = DATE, createdAt = 5, syncState = SyncState.SYNCED, updatedAt = 10)
        coEvery { diaryEntries.getEntryWithRowsForDate(DATE, null) } returns DiaryEntryWithRows(local, listOf(DiarySymptom(77, 1, 2)), emptyList())
        fun synced(createdAt: Long, updatedAt: Long, feeling: Int) = DiaryEntryWithDetails(
            entry = DiaryEntry(id = 77, date = DATE, createdAt = createdAt, updatedAt = updatedAt),
            symptoms = listOf(DiarySymptom(77, 1, feeling)),
            allergens = emptyList(),
            symptomRecords = emptyList()
        )
        val viewModel = createViewModel()

        viewModel.selectDay(DATE, SyncedDayRows(ownerUid = null, diaryDetails = listOf(synced(6, 30, 5), synced(5, 8, 4))))
        dispatcher.scheduler.runCurrent()
        assertEquals(mapOf(1L to 2), viewModel.selectedDay.value!!.initialSelectedSymptoms)

        viewModel.dismissDay()
        viewModel.selectDay(DATE, SyncedDayRows(ownerUid = null, diaryDetails = listOf(synced(5, 20, 4))))
        dispatcher.scheduler.runCurrent()
        assertEquals("a newer correction of this entry from elsewhere", mapOf(1L to 4), viewModel.selectedDay.value!!.initialSelectedSymptoms)
    }

    @Test
    fun `a legacy synced symptom this phone cannot name is shown as unknown and kept on re-save`() {
        coEvery { diaryEntries.getEntriesForDate(DATE, null) } returns emptyList()
        coEvery { symptomCatalog.getAllSymptomsOnce() } returns listOf(SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧"))
        coEvery { symptomCatalog.insertSymptom(any()) } returns 60L
        val inserted = mutableListOf<DiarySymptom>()
        coEvery { diaryEntries.insertDiarySymptom(any()) } coAnswers { inserted += firstArg<DiarySymptom>() }
        coEvery { diaryEntries.insertEntry(any()) } coAnswers { firstArg<DiaryEntry>().id }
        val remote = DiaryEntryWithDetails(
            entry = DiaryEntry(id = 77, date = DATE),
            symptoms = listOf(DiarySymptom(77, 42, 4), DiarySymptom(77, 1, null)),
            allergens = emptyList(),
            symptomRecords = emptyList()
        )
        val viewModel = createViewModel()

        viewModel.selectDay(DATE, SyncedDayRows(ownerUid = null, diaryDetails = listOf(remote)))
        dispatcher.scheduler.runCurrent()
        val day = viewModel.selectedDay.value!!
        assertEquals(mapOf(-2L to 4, 1L to null), day.initialSelectedSymptoms)
        assertEquals(listOf("Tundmatu sümptom"), day.syncedSymptomRecords.map { it.nameEt })

        viewModel.saveEntry(
            dateStr = DATE,
            existingEntry = day.existingEntry,
            timeSlot = TimeSlot.FULL_DAY,
            hour = null,
            overallSeverity = 5,
            notes = "",
            selectedSymptoms = day.initialSelectedSymptoms,
            allergens = emptyList(),
            stationId = PollenStation.DEFAULT.id,
            syncedSymptomRecords = day.syncedSymptomRecords
        )
        dispatcher.scheduler.runCurrent()

        assertEquals(setOf(60L to 4, 1L to null), inserted.map { it.symptomId to it.severity }.toSet())
        coVerify(exactly = 1) { symptomCatalog.insertSymptom(SymptomRecord(nameEt = "Tundmatu sümptom", icon = "❔", isCustom = true)) }
    }

    private companion object {
        const val DATE = "2026-08-20"
    }
}
