package ee.nano.ui.diary

import ee.nano.domain.repository.MedicationChangeSignal
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancel
import ee.nano.testsupport.answerTransactionsWithSteps
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.diaryEntriesUploaded
import ee.nano.testsupport.medicationEntriesDeleted
import ee.nano.testsupport.medicationEntriesUploaded
import ee.nano.testsupport.medicationRecordsUploaded
import ee.nano.testsupport.quickMarksCorrected
import ee.nano.testsupport.quickMarksDeleted
import ee.nano.testsupport.quickMarksUploaded
import ee.nano.testsupport.symptomMarksToggled
import ee.nano.testsupport.targetsOf
import ee.nano.testsupport.takenLogsDeleted
import ee.nano.testsupport.takenLogsUploaded
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.data.local.KeyValueStore
import ee.nano.testsupport.recordingAppLog
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import ee.nano.ui.common.UndoController
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeMedicationReminderScheduler.Call
import ee.nano.testsupport.calendarViewModel

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModelTest {

    private val medications = mockk<IMedicationRepository>()

    private val diaryEntries = mockk<IDiaryEntryRepository>()
    private val writeClock = TestClock("2026-06-15T08:00:00Z")
    private val symptomCatalog = mockk<ISymptomCatalogRepository>()
    private val dayMarks = mockk<IDayMarkRepository>()
    private val pollenRepo = mockk<IPollenRepository>(relaxed = true)
    private val profilePrefs = mockk<KeyValueStore>(relaxed = true)
    private val profileStore = mockk<IUserProfileRepository>(relaxed = true)
    private val sync = FakeSyncRoles().apply { currentUid.value = "me" }
    private val reminderScheduler = FakeMedicationReminderScheduler()
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        diaryEntries.answerTransactionsWithSteps()
        Dispatchers.setMain(testDispatcher)

        every { profileStore.getSelectedStation() } returns PollenStation.DEFAULT
        every { profileStore.profileFlow } returns MutableStateFlow(UserProfile())

        every { symptomCatalog.getAllSymptoms() } returns flowOf(emptyList())
        every { symptomCatalog.getAllCustomIcons() } returns flowOf(emptyList())
        every { medications.getAllMedications(any()) } returns flowOf(emptyList())
        coEvery { medications.getMedicationTakenLogsForDate(any(), any()) } returns emptyList()
        coEvery { medications.insertMedicationEntryWithFreshId(any()) } coAnswers { firstArg() }
        coEvery { medications.getUncompletedMedicationEntries() } returns emptyList()
        coEvery { medications.updateMedicationStatus(any(), any()) } returns Unit

        coEvery { diaryEntries.getDatesWithEntries(any(), any()) } returns emptyList()
        coEvery { dayMarks.getQuickMarksForMonth(any(), any()) } returns emptyList()
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), any()) } returns emptyList()
        coEvery { diaryEntries.getEntriesInRange(any(), any(), any()) } returns emptyList()
        coEvery { symptomCatalog.getAllSymptomsOnce() } returns emptyList()
        coEvery { diaryEntries.getDiarySymptomsInRange(any(), any(), any()) } returns emptyList()
        coEvery { medications.getMedicationEntriesForMonthOwn(any(), any()) } returns emptyList()
        coEvery { medications.getAllMedicationsOnce(any()) } returns emptyList()
        coEvery { medications.getActiveMedicationEntriesOwn(any()) } returns emptyList()
        coEvery { medications.getAllMedicationEntriesOwn() } returns emptyList()
        coEvery { diaryEntries.deleteDiarySymptom(any(), any()) } returns Unit
        coEvery { diaryEntries.deleteEntry(any()) } returns Unit
        coEvery { dayMarks.deleteSymptomMark(any()) } returns Unit
        coEvery { medications.getMedicationRecord(any()) } returns null
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test(timeout = 30_000)
    fun `loadCalendar triggers medication status sync`() {
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, pollenRepo = pollenRepo, reminderScheduler = reminderScheduler, profileStore = UserProfileStore(profilePrefs))

        testDispatcher.scheduler.runCurrent()

        coVerify { medications.getUncompletedMedicationEntries() }
    }

    @Test(timeout = 30_000)
    fun `month pollen is fetched once per city and month for the selected city`() {
        every { profileStore.getSelectedStation() } returns PollenStation.TARTU
        coEvery { pollenRepo.getPollenDataForMonth(any(), any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.navigateToMonth(2026, 5)
        testDispatcher.scheduler.runCurrent()
        viewModel.navigateToMonth(2026, 6)
        testDispatcher.scheduler.runCurrent()
        viewModel.navigateToMonth(2026, 5)
        testDispatcher.scheduler.runCurrent()

        coVerify(exactly = 1) { pollenRepo.getPollenDataForMonth(2026, 5, PollenStation.TARTU) }
        coVerify(exactly = 1) { pollenRepo.getPollenDataForMonth(2026, 6, PollenStation.TARTU) }
        coVerify(exactly = 0) { pollenRepo.getPollenDataForMonth(any(), any(), PollenStation.TALLINN) }

        viewModel.setSelectedStation(PollenStation.TALLINN)
        testDispatcher.scheduler.runCurrent()
        viewModel.setSelectedStation(PollenStation.TARTU)
        testDispatcher.scheduler.runCurrent()
        viewModel.setSelectedStation(PollenStation.TARTU)
        testDispatcher.scheduler.runCurrent()

        coVerify(exactly = 1) { pollenRepo.getPollenDataForMonth(2026, 5, PollenStation.TALLINN) }
        coVerify(exactly = 1) { pollenRepo.getPollenDataForMonth(2026, 5, PollenStation.TARTU) }
        coVerify(exactly = 6) { diaryEntries.getDatesWithEntries(any(), any()) }
    }

    @Test(timeout = 30_000)
    fun `a city change redraws the dots and the day sheet summary from that city's readings`() {
        val tallinnDay = PollenMeasurement(measured = "$TEST_DATE 12:00:00", value = "3", station = PollenStation.TALLINN.id, indicator = 48)
        val tartuDay = PollenMeasurement(measured = "$TEST_DATE 12:00:00", value = "200", station = PollenStation.TARTU.id, indicator = 48)
        coEvery { pollenRepo.getPollenDataForMonth(2026, 8, PollenStation.TALLINN) } returns listOf(tallinnDay)
        coEvery { pollenRepo.getPollenDataForMonth(2026, 8, PollenStation.TARTU) } returns listOf(tartuDay)
        stubEmptyDay()
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            pollenRepo = pollenRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { TEST_DATE })
        testDispatcher.scheduler.runCurrent()
        fun severityOfTheDay() = (viewModel.calendarState.value as CalendarUiState.Ready).days.single { it.dateStr == TEST_DATE }.pollenMaxSeverity
        val tallinnSeverity = severityOfTheDay()

        viewModel.setSelectedStation(PollenStation.TARTU)
        testDispatcher.scheduler.runCurrent()
        assertNotEquals("the dot follows the city", tallinnSeverity, severityOfTheDay())

        viewModel.selectDay(TEST_DATE)
        testDispatcher.scheduler.runCurrent()
        assertEquals(listOf("200"), viewModel.selectedDay.value?.pollenSummary?.map { it.value })

        viewModel.setSelectedStation(PollenStation.TALLINN)
        testDispatcher.scheduler.runCurrent()
        assertEquals(listOf("3"), viewModel.selectedDay.value?.pollenSummary?.map { it.value })
    }

    @Test(timeout = 30_000)
    fun `a day sheet opened before its city's month has loaded gets the summary when the month lands`() {
        val tartuPollen = CompletableDeferred<List<PollenMeasurement>>()
        val tartuDay = PollenMeasurement(measured = "$TEST_DATE 12:00:00", value = "200", station = PollenStation.TARTU.id, indicator = 48)
        coEvery { pollenRepo.getPollenDataForMonth(2026, 8, PollenStation.TALLINN) } returns emptyList()
        coEvery { pollenRepo.getPollenDataForMonth(2026, 8, PollenStation.TARTU) } coAnswers { tartuPollen.await() }
        stubEmptyDay()
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            pollenRepo = pollenRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { TEST_DATE })
        testDispatcher.scheduler.runCurrent()

        viewModel.setSelectedStation(PollenStation.TARTU)
        testDispatcher.scheduler.runCurrent()
        viewModel.selectDay(TEST_DATE)
        testDispatcher.scheduler.runCurrent()
        assertEquals(emptyList<PollenMeasurement>(), viewModel.selectedDay.value?.pollenSummary)

        tartuPollen.complete(listOf(tartuDay))
        testDispatcher.scheduler.runCurrent()
        assertEquals(listOf("200"), viewModel.selectedDay.value?.pollenSummary?.map { it.value })
    }

    @Test(timeout = 30_000)
    fun `a city change while a load is suspended cancels it, so only the new city is shown and the old one is fetched again later`() {
        every { profileStore.getSelectedStation() } returns PollenStation.TARTU
        val tartuPollen = CompletableDeferred<List<PollenMeasurement>>()
        val tallinnDay = PollenMeasurement(measured = "$TEST_DATE 12:00:00", value = "200", station = PollenStation.TALLINN.id, indicator = 48)
        coEvery { pollenRepo.getPollenDataForMonth(2026, 8, PollenStation.TARTU) } coAnswers { tartuPollen.await() } andThen emptyList()
        coEvery { pollenRepo.getPollenDataForMonth(2026, 8, PollenStation.TALLINN) } returns listOf(tallinnDay)
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            pollenRepo = pollenRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { TEST_DATE })
        testDispatcher.scheduler.runCurrent()
        assertEquals("the Tartu load waits on its pollen", CalendarUiState.Loading, viewModel.calendarState.value)

        viewModel.setSelectedStation(PollenStation.TALLINN)
        testDispatcher.scheduler.runCurrent()
        tartuPollen.complete(emptyList())
        testDispatcher.scheduler.runCurrent()

        val ready = viewModel.calendarState.value as CalendarUiState.Ready
        assertNotEquals(PollenSeverity.NONE, ready.days.single { it.dateStr == TEST_DATE }.pollenMaxSeverity)
        coVerify(exactly = 1) { diaryEntries.getDatesWithEntries("2026-08", null) }
        viewModel.setSelectedStation(PollenStation.TARTU)
        testDispatcher.scheduler.runCurrent()
        coVerify(exactly = 2) { pollenRepo.getPollenDataForMonth(2026, 8, PollenStation.TARTU) }
    }

    @Test(timeout = 30_000)
    fun `the calendar opens on the injected day's month and marks that day as today`() {
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            pollenRepo = pollenRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { "1999-02-28" })
        testDispatcher.scheduler.runCurrent()

        val ready = viewModel.calendarState.value as CalendarUiState.Ready
        assertEquals(1999 to 2, ready.year to ready.month)
        assertEquals(listOf("1999-02-28"), ready.days.filter { it.isToday }.map { it.dateStr })
        coVerify { dayMarks.getSymptomMarksInRange("1999-02-01", "1999-02-28", null) }
    }

    @Test(timeout = 30_000)
    fun `a month switch while a load is suspended cancels it, so only the new month is read and shown`() {
        val mayPollen = CompletableDeferred<List<PollenMeasurement>>()
        coEvery { pollenRepo.getPollenDataForMonth(2026, 5, any()) } coAnswers { mayPollen.await() }
        coEvery { pollenRepo.getPollenDataForMonth(2026, 6, any()) } returns emptyList()
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            pollenRepo = pollenRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { "2026-05-10" })
        testDispatcher.scheduler.runCurrent()
        assertEquals("the May load waits on its pollen", CalendarUiState.Loading, viewModel.calendarState.value)

        viewModel.navigateToMonth(2026, 6)
        testDispatcher.scheduler.runCurrent()
        mayPollen.complete(emptyList())
        testDispatcher.scheduler.runCurrent()

        val ready = viewModel.calendarState.value as CalendarUiState.Ready
        assertEquals(2026 to 6, ready.year to ready.month)
        assertTrue(ready.days.filterNot { it.isPadding }.all { it.dateStr.startsWith("2026-06") })
        coVerify(exactly = 0) { diaryEntries.getDatesWithEntries("2026-05", any()) }
        coVerify(exactly = 0) { dayMarks.getSymptomMarksInRange("2026-05-01", any(), any()) }
        coVerify(exactly = 1) { diaryEntries.getDatesWithEntries("2026-06", null) }
        coVerify(exactly = 1) { dayMarks.getSymptomMarksInRange("2026-06-01", "2026-06-30", null) }
    }

    @Test(timeout = 30_000)
    fun `a month switch during the status sync still cancels every finished course's reminder`() {
        val firstWrite = CompletableDeferred<Unit>()
        val ended = MedicationEntry(id = 7L, medicationId = 3L, startDate = "2026-05-01", endDate = "2026-05-05")
        val endedToo = MedicationEntry(id = 8L, medicationId = 3L, startDate = "2026-05-01", endDate = "2026-05-09")
        coEvery { medications.getUncompletedMedicationEntries() } returns listOf(ended, endedToo) andThen emptyList()
        coEvery { medications.updateMedicationStatus(7L, any()) } coAnswers { firstWrite.await() }
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            pollenRepo = pollenRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { "2026-05-10" })
        testDispatcher.scheduler.runCurrent()

        viewModel.navigateToMonth(2026, 6)
        testDispatcher.scheduler.runCurrent()
        firstWrite.complete(Unit)
        testDispatcher.scheduler.runCurrent()

        assertEquals(
            listOf(ended, endedToo).map { Call.CancelEntry(it.copy(status = MedicationStatus.COMPLETED)) },
            reminderScheduler.calls
        )
        assertEquals(2026 to 6, (viewModel.calendarState.value as CalendarUiState.Ready).let { it.year to it.month })
    }

    @Test(timeout = 30_000)
    fun `local day transition clears only current-day cache and preserves history`() {
        var day = "2026-08-14"
        val yesterdayLog = MedicationTakenLog(id = 91, medicationEntryId = 42, date = day)
        coEvery { medications.getMedicationTakenLogsForDate("2026-08-14", any()) } returns listOf(yesterdayLog)
        coEvery { medications.getMedicationTakenLogsForDate("2026-08-15", any()) } returns emptyList()

        val viewModel = calendarViewModel(sync = sync, 
            medications = medications,
            diaryEntries = diaryEntries,
            symptomCatalog = symptomCatalog,
            dayMarks = dayMarks,
            pollenRepo = pollenRepo,
            reminderScheduler = reminderScheduler,
            todayProvider = { day },
            profileStore = UserProfileStore(profilePrefs)
        )
        testDispatcher.scheduler.runCurrent()
        assertEquals(setOf(42L), viewModel.takenEntryIdsToday.value)

        day = "2026-08-15"
        assertTrue(viewModel.updateCurrentDayIfNeeded())
        assertEquals("2026-08-15", viewModel.currentDay.value)
        assertTrue(viewModel.takenEntryIdsToday.value.isEmpty())
        assertFalse(viewModel.updateCurrentDayIfNeeded())
        coVerify(exactly = 0) { medications.deleteMedicationTakenLog(any()) }
    }

    @Test(timeout = 30_000)
    fun `a taken action from the notification reloads today's taken set`() {
        val log = MedicationTakenLog(id = 91, medicationEntryId = 42, date = "2026-08-14")
        coEvery { medications.getMedicationTakenLogsForDate("2026-08-14", any()) } returns emptyList() andThen listOf(log)
        val changes = MedicationChangeSignal()
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog,
            dayMarks = dayMarks, pollenRepo = pollenRepo, reminderScheduler = reminderScheduler, todayProvider = { "2026-08-14" },
            profileStore = UserProfileStore(profilePrefs), medicationChanges = changes)
        testDispatcher.scheduler.runCurrent()
        assertTrue(viewModel.takenEntryIdsToday.value.isEmpty())

        changes.notifyChanged()
        testDispatcher.scheduler.runCurrent()

        assertEquals(setOf(42L), viewModel.takenEntryIdsToday.value)
    }

    @Test(timeout = 30_000)
    fun `a mark and a dose deleted on another device leave the calendar without a loading state`() {
        val mark = SymptomMark(id = 7L, date = "2026-08-13", createdAt = 1L)
        val log = MedicationTakenLog(id = 91, medicationEntryId = 42, date = "2026-08-14")
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), any()) } returns listOf(mark)
        coEvery { medications.getMedicationTakenLogsForDate("2026-08-14", any()) } returns listOf(log)
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog,
            dayMarks = dayMarks, pollenRepo = pollenRepo, reminderScheduler = reminderScheduler, todayProvider = { "2026-08-14" },
            profileStore = UserProfileStore(profilePrefs))
        testDispatcher.scheduler.runCurrent()
        assertEquals(setOf("2026-08-13"), viewModel.symptomMarkedDates.value)
        assertEquals(setOf(42L), viewModel.takenEntryIdsToday.value)
        var shownWhileReading: CalendarUiState? = null
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), any()) } coAnswers {
            shownWhileReading = viewModel.calendarState.value
            emptyList()
        }
        coEvery { medications.getMedicationTakenLogsForDate("2026-08-14", any()) } returns emptyList()

        CoroutineScope(testDispatcher).launch { sync.savedRowsChanged.emit(Unit) }
        testDispatcher.scheduler.runCurrent()

        assertTrue(shownWhileReading is CalendarUiState.Ready)
        assertTrue(viewModel.symptomMarkedDates.value.isEmpty())
        assertTrue(viewModel.localSymptomMarks.value.isEmpty())
        assertTrue(viewModel.takenEntryIdsToday.value.isEmpty())
    }

    @Test(timeout = 30_000)
    fun `marking the only dose of a one-day course taken cancels its reminder`() {
        val oneDay = MedicationEntry(id = 42L, medicationId = 3L, startDate = "2026-08-15", endDate = "2026-08-15", reminderEnabled = true, remoteId = 900L)
        coEvery { medications.getMedicationTakenLogForDate(42L, "2026-08-15", null) } returns null
        coEvery { medications.getMedicationEntry(42L) } returns oneDay
        coEvery { medications.insertMedicationTakenLog(any()) } returns 1L
        coEvery { medications.updateMedicationStatus(42L, MedicationStatus.COMPLETED) } returns Unit
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            pollenRepo = pollenRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { "2026-08-15" })
        testDispatcher.scheduler.runCurrent()

        viewModel.markMedicationTaken(42L, "2026-08-15")
        testDispatcher.scheduler.runCurrent()

        coVerify { medications.updateMedicationStatus(42L, MedicationStatus.COMPLETED) }
        assertEquals(listOf(Call.CancelEntry(oneDay)), reminderScheduler.calls)
    }

    @Test(timeout = 30_000)
    fun `unmarking the only dose of a completed one-day course un-completes it, re-plans its reminder and reloads`() {
        val oneDay = MedicationEntry(id = 42L, medicationId = 3L, startDate = "2026-08-15", endDate = "2026-08-15", reminderEnabled = true,
            reminderTime = "20:00", status = MedicationStatus.COMPLETED, remoteId = 900L)
        coEvery { medications.getAllMedicationEntriesOwn() } returns listOf(oneDay)
        coEvery { medications.getMedicationEntry(42L) } returns oneDay
        coEvery { medications.deleteMedicationTakenLogsForEntryInRange(42L, "2026-08-15", "2026-08-15", null) } returns
            listOf(MedicationTakenLog(id = 7L, medicationEntryId = 42L, date = "2026-08-15"))
        coEvery { medications.updateMedicationEntry(any()) } returns Unit
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            pollenRepo = pollenRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { "2026-08-15" },
            writeClock = TestClock("2026-08-15T08:00:00Z"))
        testDispatcher.scheduler.runCurrent()
        reminderScheduler.calls.clear()

        viewModel.unmarkMedicationTaken(42L, "2026-08-15")
        testDispatcher.scheduler.runCurrent()

        coVerify { medications.updateMedicationEntry(match { it.id == 42L && it.status == MedicationStatus.ACTIVE }) }
        assertTrue("its reminder is planned again", reminderScheduler.calls.any { it is Call.Schedule && it.entry.status == MedicationStatus.ACTIVE })
        assertEquals("a full upload of the edit", listOf(MedicationStatus.ACTIVE), sync.medicationEntriesUploaded.map { it.status })
        coVerify(atLeast = 2) { medications.getAllMedicationEntriesOwn() }
    }

    @Test(timeout = 30_000)
    fun `another account reloads the own courses even when its profile has the deleted one's name`() {
        val old = MedicationEntry(id = 42L, medicationId = 3L, startDate = TEST_DATE)
        coEvery { medications.getAllMedicationEntriesOwn() } returns listOf(old)
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()
        assertEquals(listOf(42L), viewModel.allMedicationEntries.value.map { it.id })

        coEvery { medications.getAllMedicationEntriesOwn() } returns emptyList()
        sync.currentUid.value = null
        sync.currentUid.value = "new-me"
        testDispatcher.scheduler.runCurrent()

        assertTrue(viewModel.allMedicationEntries.value.isEmpty())
    }

    @Test(timeout = 30_000)
    fun `a day change first seen by a taken toggle still redraws the grid with the new today`() {
        var day = "2026-08-14"
        coEvery { medications.getMedicationTakenLogForDate(any(), any(), any()) } returns null
        coEvery { medications.getMedicationEntry(42L) } returns null
        coEvery { medications.deleteMedicationTakenLogsForEntryInRange(any(), any(), any(), any()) } returns emptyList()
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            pollenRepo = pollenRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { day })
        testDispatcher.scheduler.runCurrent()
        assertEquals(listOf("2026-08-14"), (viewModel.calendarState.value as CalendarUiState.Ready).days.filter { it.isToday }.map { it.dateStr })

        day = "2026-08-15"
        viewModel.unmarkMedicationTaken(42L, "2026-08-14")
        testDispatcher.scheduler.runCurrent()

        assertFalse("the periodic check finds the change already taken", viewModel.updateCurrentDayIfNeeded())
        val ready = viewModel.calendarState.value as CalendarUiState.Ready
        assertEquals(listOf("2026-08-15"), ready.days.filter { it.isToday }.map { it.dateStr })
    }

    @Test(timeout = 30_000)
    fun `a day change first seen by refreshing taken-today still redraws the grid`() {
        var day = "2026-08-14"
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            pollenRepo = pollenRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { day })
        testDispatcher.scheduler.runCurrent()
        coEvery { medications.getMedicationEntry(42L) } returns null
        coEvery { medications.deleteMedicationTakenLogsForEntryInRange(42L, any(), any(), any()) } returns emptyList()

        day = "2026-08-15"
        viewModel.deleteAllTakenLogsInRange(42L, "2026-08-01", "2026-08-14")
        testDispatcher.scheduler.runCurrent()

        assertFalse("the periodic check finds the change already taken", viewModel.updateCurrentDayIfNeeded())

        val ready = viewModel.calendarState.value as CalendarUiState.Ready
        assertEquals(listOf("2026-08-15"), ready.days.filter { it.isToday }.map { it.dateStr })
    }

    @Test(timeout = 30_000)
    fun `a month-end midnight moves a user on the current month into the new month`() {
        var day = "2026-05-31"
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            pollenRepo = pollenRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { day },
            dayCheckIntervalMillis = 1_000L)
        testDispatcher.scheduler.runCurrent()

        day = "2026-06-01"
        testDispatcher.scheduler.advanceTimeBy(1_500L)
        testDispatcher.scheduler.runCurrent()

        val ready = viewModel.calendarState.value as CalendarUiState.Ready
        assertEquals(2026 to 6, ready.year to ready.month)
        assertEquals(listOf("2026-06-01"), ready.days.filter { it.isToday }.map { it.dateStr })
    }

    @Test(timeout = 30_000)
    fun `the periodic check reloads the grid exactly once per midnight`() {
        var day = "2026-08-14"
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            pollenRepo = pollenRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { day },
            dayCheckIntervalMillis = 1_000L)
        testDispatcher.scheduler.runCurrent()
        clearMocks(diaryEntries, answers = false)

        day = "2026-08-15"
        testDispatcher.scheduler.advanceTimeBy(2_500L)
        testDispatcher.scheduler.runCurrent()

        coVerify(exactly = 1) { diaryEntries.getDatesWithEntries("2026-08", null) }
        coVerify { medications.getMedicationTakenLogsForDate("2026-08-15", null) }
    }

    @Test(timeout = 30_000)
    fun `a person switch after an unseen month-end midnight opens the new month`() {
        var day = "2026-05-31"
        val endsToday = MedicationEntry(id = 9L, medicationId = 3L, startDate = "2026-05-01", endDate = "2026-05-31")
        coEvery { medications.getUncompletedMedicationEntries() } returns listOf(endsToday)
        coEvery { medications.getActiveMedicationEntriesTarget(any(), any()) } returns emptyList()
        coEvery { medications.getAllMedicationEntriesTarget(any()) } returns emptyList()
        coEvery { medications.getMedicationEntriesForMonthTarget(any(), any(), any()) } returns emptyList()
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            pollenRepo = pollenRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { day })
        testDispatcher.scheduler.runCurrent()

        day = "2026-06-01"
        viewModel.setActiveTargetUid("kid", "Mari")
        testDispatcher.scheduler.runCurrent()

        val ready = viewModel.calendarState.value as CalendarUiState.Ready
        assertEquals(2026 to 6, ready.year to ready.month)
        coVerify(exactly = 1) { medications.updateMedicationStatus(9L, MedicationStatus.COMPLETED) }
        coVerify(exactly = 0) { diaryEntries.getDatesWithEntries("2026-05", "kid") }
    }

    @Test(timeout = 30_000)
    fun `dismissing a day sheet that is still loading keeps it closed`() {
        val entries = CompletableDeferred<List<DiaryEntry>>()
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, null) } coAnswers { entries.await() }
        coEvery { dayMarks.getQuickMarksForDate(TEST_DATE, null) } returns emptyList()
        coEvery { medications.getMedicationEntriesForDate(TEST_DATE, null) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.selectDay(TEST_DATE)
        testDispatcher.scheduler.runCurrent()
        viewModel.dismissDay()
        entries.complete(emptyList())
        testDispatcher.scheduler.runCurrent()

        assertNull(viewModel.selectedDay.value)
    }

    @Test
    fun `a day sheet drops synced rows tagged with another person`() {
        stubKidDay()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()
        viewModel.setActiveTargetUid("kid", "Mari")
        testDispatcher.scheduler.runCurrent()

        viewModel.selectDay(TEST_DATE, syncedRowsOf("previous-kid"))
        testDispatcher.scheduler.runCurrent()

        val day = viewModel.selectedDay.value!!
        assertNull(day.existingEntry)
        assertTrue(day.initialSelectedSymptoms.isEmpty())
        assertTrue(day.quickMarks.isEmpty())
        assertTrue(day.activeMedications.isEmpty())
    }

    @Test
    fun `a child's day sheet drops the own synced rows and keeps the child's local rows`() {
        stubKidDay()
        val localMark = QuickMark(id = 950, date = TEST_DATE, icon = "💊", targetUid = "kid")
        coEvery { dayMarks.getQuickMarksForDate(TEST_DATE, "kid") } returns listOf(localMark)
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()
        viewModel.setActiveTargetUid("kid", "Mari")
        testDispatcher.scheduler.runCurrent()

        viewModel.selectDay(TEST_DATE, syncedRowsOf(null))
        testDispatcher.scheduler.runCurrent()

        val day = viewModel.selectedDay.value!!
        assertNull(day.existingEntry)
        assertEquals(listOf(950L), day.quickMarks.map { it.id })
        assertTrue(day.activeMedications.isEmpty())
    }

    @Test
    fun `a day sheet merges synced rows tagged with the person it shows`() {
        stubKidDay()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()
        viewModel.setActiveTargetUid("kid", "Mari")
        testDispatcher.scheduler.runCurrent()

        viewModel.selectDay(TEST_DATE, syncedRowsOf("kid"))
        testDispatcher.scheduler.runCurrent()

        val day = viewModel.selectedDay.value!!
        assertEquals(901L, day.existingEntry?.id)
        assertEquals(listOf(902L), day.quickMarks.map { it.id })
        assertEquals(listOf(903L), day.activeMedications.map { it.entryId })
    }

    private fun stubKidDay() {
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, "kid") } returns emptyList()
        coEvery { dayMarks.getQuickMarksForDate(TEST_DATE, "kid") } returns emptyList()
        coEvery { medications.getMedicationEntriesForDate(TEST_DATE, "kid") } returns emptyList()
        coEvery { medications.getActiveMedicationEntriesTarget(any(), any()) } returns emptyList()
        coEvery { medications.getAllMedicationEntriesTarget(any()) } returns emptyList()
        coEvery { medications.getMedicationEntriesForMonthTarget(any(), any(), any()) } returns emptyList()
    }

    private fun syncedRowsOf(ownerUid: String?) = SyncedDayRows(
        ownerUid = ownerUid,
        diaryDetails = listOf(
            DiaryEntryWithDetails(
                entry = DiaryEntry(id = 901, date = TEST_DATE),
                symptoms = listOf(DiarySymptom(901, 1, 3)),
                allergens = emptyList(),
                symptomRecords = emptyList()
            )
        ),
        quickMarks = listOf(QuickMark(id = 902, date = TEST_DATE, icon = "🤧")),
        medicationEntries = listOf(MedicationEntry(id = 903, medicationId = 904, startDate = TEST_DATE)),
        medicationRecords = listOf(MedicationRecord(id = 904, name = "Zyrtec"))
    )

    @Test(timeout = 30_000)
    fun `a person switch while a day sheet loads drops that load`() {
        val selfEntries = CompletableDeferred<List<DiaryEntry>>()
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, null) } coAnswers { selfEntries.await() }
        coEvery { dayMarks.getQuickMarksForDate(TEST_DATE, any()) } returns emptyList()
        coEvery { medications.getMedicationEntriesForDate(TEST_DATE, any()) } returns emptyList()
        coEvery { medications.getActiveMedicationEntriesTarget(any(), any()) } returns emptyList()
        coEvery { medications.getAllMedicationEntriesTarget(any()) } returns emptyList()
        coEvery { medications.getMedicationEntriesForMonthTarget(any(), any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.selectDay(TEST_DATE)
        testDispatcher.scheduler.runCurrent()
        viewModel.setActiveTargetUid("kid", "Mari")
        selfEntries.complete(emptyList())
        testDispatcher.scheduler.runCurrent()

        assertNull(viewModel.selectedDay.value)
        coVerify(exactly = 0) { dayMarks.getQuickMarksForDate(TEST_DATE, any()) }
        coVerify(exactly = 0) { medications.getMedicationEntriesForDate(TEST_DATE, "kid") }
    }

    @Test(timeout = 30_000)
    fun `a newer day sheet replaces one still loading`() {
        val firstEntries = CompletableDeferred<List<DiaryEntry>>()
        coEvery { diaryEntries.getEntriesForDate("2026-08-19", null) } coAnswers { firstEntries.await() }
        coEvery { dayMarks.getQuickMarksForDate("2026-08-19", null) } returns emptyList()
        coEvery { medications.getMedicationEntriesForDate("2026-08-19", null) } returns emptyList()
        stubEmptyDay()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.selectDay("2026-08-19")
        testDispatcher.scheduler.runCurrent()
        viewModel.selectDay(TEST_DATE)
        testDispatcher.scheduler.runCurrent()
        firstEntries.complete(emptyList())
        testDispatcher.scheduler.runCurrent()

        assertEquals(TEST_DATE, viewModel.selectedDay.value?.dateStr)
        coVerify(exactly = 0) { dayMarks.getQuickMarksForDate("2026-08-19", any()) }
    }

    @Test
    fun `a save that finishes after the screen has gone is still uploaded for the person it was made for`() {
        coEvery { medications.getMedicationEntriesForMonthTarget(any(), any(), any()) } returns emptyList()
        coEvery { medications.getActiveMedicationEntriesTarget(any(), any()) } returns emptyList()
        coEvery { medications.getAllMedicationEntriesTarget(any()) } returns emptyList()
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, "child") } returns emptyList()
        val roomWrite = CompletableDeferred<Unit>()
        coEvery { diaryEntries.insertEntry(any()) } coAnswers { roomWrite.await(); firstArg<DiaryEntry>().id }
        val viewModel = createViewModel().apply { setActiveTargetUid("child", "Mia") }
        testDispatcher.scheduler.runCurrent()

        viewModel.saveEntry(TEST_DATE, null, TimeSlot.MORNING, null, 5, "late", emptyMap(), emptyList(), PollenStation.TARTU.id)
        testDispatcher.scheduler.runCurrent()
        assertTrue("nothing goes out before the row is written", sync.calls.isEmpty())

        viewModel.setActiveTargetUid(null)
        roomWrite.complete(Unit)
        testDispatcher.scheduler.runCurrent()

        assertEquals("late", sync.diaryEntriesUploaded.single().first.notes)
        assertEquals(listOf("child"), sync.targetsOf("uploadDiaryEntryFull"))
    }

    @Test
    fun `a local toggle writes for the person shown and reports the callback payloads`() {
        val existing = SymptomMark(id = 31L, date = TEST_DATE, targetUid = "child")
        coEvery { dayMarks.getSymptomMarkForDate(TEST_DATE, "child") } returnsMany listOf(null, existing)
        val inserted = slot<SymptomMark>()
        coEvery { dayMarks.insertSymptomMark(capture(inserted)) } returns 30L
        sync.linkedChildren.value = listOf(LinkedChild("child", "Mia", "🐱", 0))
        val viewModel = createViewModel().apply { setActiveTargetUid("child") }

        viewModel.toggleSymptomMark(TEST_DATE, "note")
        testDispatcher.scheduler.runCurrent()
        viewModel.toggleSymptomMark(TEST_DATE)
        testDispatcher.scheduler.runCurrent()

        val callbacks = sync.symptomMarksToggled
        assertEquals(listOf("child", "child"), sync.calls.map { it.args[0] })

        assertEquals("child", callbacks[0].first?.targetUid)
        assertEquals(30L, callbacks[0].first?.id)
        assertEquals(TEST_DATE, inserted.captured.date)
        assertEquals("note", inserted.captured.notes)
        assertEquals("child", inserted.captured.targetUid)
        assertEquals(null to 31L, callbacks[1])
        coVerify { dayMarks.deleteSymptomMark(existing) }
    }

    @Test
    fun `a day mark takes the preselected station`() {
        every { profileStore.getSelectedStation() } returns PollenStation.TARTU
        coEvery { dayMarks.getSymptomMarkForDate(TEST_DATE, null) } returns null
        val inserted = slot<SymptomMark>()
        coEvery { dayMarks.insertSymptomMark(capture(inserted)) } returns 30L

        createViewModel().toggleSymptomMark(TEST_DATE)
        testDispatcher.scheduler.runCurrent()

        assertEquals(PollenStation.TARTU.id, inserted.captured.stationId)
        assertNotEquals(0, inserted.captured.stationId)
    }

    @Test
    fun `a quick mark takes the station the form was showing`() {
        every { profileStore.getSelectedStation() } returns PollenStation.PARNU
        val inserted = slot<QuickMark>()
        coEvery { dayMarks.insertQuickMark(capture(inserted)) } returns 12L
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()

        createViewModel().insertQuickMark(
            TEST_DATE, TimeSlot.FULL_DAY, null, "\uD83E\uDD27",
            stationId = PollenStation.PARNU.id
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals(PollenStation.PARNU.id, inserted.captured.stationId)
        assertNotEquals(0, inserted.captured.stationId)
    }

    @Test
    fun `a quick mark follows the form location, not the preselection`() {
        every { profileStore.getSelectedStation() } returns PollenStation.TALLINN
        val inserted = slot<QuickMark>()
        coEvery { dayMarks.insertQuickMark(capture(inserted)) } returns 12L
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()

        createViewModel().insertQuickMark(
            TEST_DATE, TimeSlot.FULL_DAY, null, "\uD83E\uDD27",
            stationId = PollenStation.TARTU.id
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals(PollenStation.TARTU.id, inserted.captured.stationId)
    }

    @Test
    fun `a quick mark added on an existing entry follows that entry's station`() {
        every { profileStore.getSelectedStation() } returns PollenStation.KURESSAARE
        val inserted = slot<QuickMark>()
        coEvery { dayMarks.insertQuickMark(capture(inserted)) } returns 12L
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()

        createViewModel().insertQuickMark(
            TEST_DATE, TimeSlot.FULL_DAY, null, "\uD83E\uDD27",
            stationId = PollenStation.PARNU.id
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals(PollenStation.PARNU.id, inserted.captured.stationId)
    }

    @Test
    fun `a locally saved quick mark is uploaded under the id Room kept`() {
        val inserted = slot<QuickMark>()
        coEvery { dayMarks.insertQuickMark(capture(inserted)) } coAnswers { firstArg<QuickMark>().id }
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.insertQuickMark(
            TEST_DATE, TimeSlot.MORNING, 8, "\uD83E\uDD27",
            stationId = PollenStation.TARTU.id
        )
        testDispatcher.scheduler.runCurrent()
        val uploaded = sync.quickMarksUploaded
        assertEquals(listOf("me"), sync.targetsOf("uploadQuickMark"))

        assertEquals(1, uploaded.size)
        assertEquals(inserted.captured, uploaded.single())
        assertNotEquals(0L, uploaded.single().id)
        assertEquals(PollenStation.TARTU.id, uploaded.single().stationId)
        assertNull(uploaded.single().targetUid)
    }

    @Test
    fun `a quick mark saved for another person is uploaded with that person as target`() {
        coEvery { dayMarks.insertQuickMark(any()) } coAnswers { firstArg<QuickMark>().id }
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()
        coEvery { medications.getMedicationEntriesForMonthTarget(any(), any(), any()) } returns emptyList()
        coEvery { medications.getActiveMedicationEntriesTarget(any(), any()) } returns emptyList()
        coEvery { medications.getAllMedicationEntriesTarget(any()) } returns emptyList()
        val viewModel = createViewModel().apply { setActiveTargetUid("child-uid", "Kid") }
        testDispatcher.scheduler.runCurrent()

        viewModel.insertQuickMark(
            TEST_DATE, TimeSlot.FULL_DAY, null, "\uD83E\uDD27",
            stationId = PollenStation.PARNU.id
        )
        testDispatcher.scheduler.runCurrent()
        val uploaded = sync.quickMarksUploaded.singleOrNull()
        assertEquals(listOf("child-uid"), sync.targetsOf("uploadQuickMark"))

        assertEquals("child-uid", uploaded?.targetUid)
        assertEquals(PollenStation.PARNU.id, uploaded?.stationId)
    }

    @Test
    fun `deleting a local quick mark also deletes the remote copy`() {
        val mark = QuickMark(id = 77L, date = TEST_DATE, timeSlot = TimeSlot.FULL_DAY, hour = null, icon = "\uD83E\uDD27")
        coEvery { dayMarks.deleteQuickMark(mark) } returns Unit
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.deleteQuickMark(mark)
        testDispatcher.scheduler.runCurrent()

        coVerify(exactly = 1) { dayMarks.deleteQuickMark(mark) }
        assertEquals(listOf(77L), sync.quickMarksDeleted)
    }

    @Test
    fun `local quick mark ids of the shown month are exposed`() {
        coEvery { dayMarks.getQuickMarksForMonth(any(), any()) } returns listOf(
            QuickMark(id = 5L, date = TEST_DATE, timeSlot = TimeSlot.FULL_DAY, hour = null, icon = "a"),
            QuickMark(id = 6L, date = TEST_DATE, timeSlot = TimeSlot.FULL_DAY, hour = null, icon = "b")
        )

        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        assertEquals(setOf(5L, 6L), viewModel.localQuickMarkIds.value)
    }

    @Test(timeout = 30_000)
    fun `selectDay seeds the form station from the preselection for a new day`() {
        every { profileStore.getSelectedStation() } returns PollenStation.TARTU
        stubEmptyDay()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.selectDay(TEST_DATE)
        testDispatcher.scheduler.runCurrent()

        assertEquals(PollenStation.TARTU.id, viewModel.selectedDay.value?.stationId)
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
        every { profileStore.getSelectedStation() } returns PollenStation.TALLINN
        stubEmptyDay()
        val existing = DiaryEntry(id = 42, date = TEST_DATE, stationId = PollenStation.TARTU.id)
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, null) } returns listOf(existing)
        coEvery { diaryEntries.getDiarySymptomsForEntry(42) } returns emptyList()
        coEvery { diaryEntries.getAllergensForEntryOnce(42) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.selectDay(TEST_DATE)
        testDispatcher.scheduler.runCurrent()

        assertEquals(PollenStation.TARTU.id, viewModel.selectedDay.value?.stationId)
    }

    @Test(timeout = 30_000)
    fun `saveEntry persists the station chosen in the form and leaves the preselection alone`() {
        every { profileStore.getSelectedStation() } returns PollenStation.TALLINN
        val inserted = slot<DiaryEntry>()
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, null) } returns emptyList()
        coEvery { diaryEntries.insertEntry(capture(inserted)) } answers { inserted.captured.id }
        coEvery { diaryEntries.insertDiarySymptom(any()) } returns Unit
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
            stationId = PollenStation.PARNU.id
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals(PollenStation.PARNU.id, inserted.captured.stationId)
        verify(exactly = 0) { profileStore.setSelectedStation(any()) }
    }

    @Test(timeout = 30_000)
    fun `an untouched location survives a preselection change`() {
        val existing = DiaryEntry(
            id = 42,
            date = TEST_DATE,
            notes = "vana",
            stationId = PollenStation.TALLINN.id
        )
        every { profileStore.getSelectedStation() } returns PollenStation.KURESSAARE
        val updated = slot<DiaryEntry>()
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, null) } returns listOf(existing)
        coEvery { diaryEntries.getDiarySymptomsForEntry(existing.id) } returns emptyList()
        coEvery { diaryEntries.getAllergensForEntryOnce(existing.id) } returns emptyList()
        coEvery { diaryEntries.replaceEntryRows(capture(updated), emptyList(), emptyList()) } returns Unit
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

        assertEquals(PollenStation.TALLINN.id, updated.captured.stationId)
    }

    @Test(timeout = 30_000)
    fun `correcting a day mark persists the station the card was showing`() {
        val existing = SymptomMark(
            id = 7,
            date = TEST_DATE,
            notes = "vana",
            stationId = PollenStation.TALLINN.id
        )
        every { profileStore.getSelectedStation() } returns PollenStation.KURESSAARE
        val updated = slot<SymptomMark>()
        coEvery { dayMarks.getSymptomMarkForDate(TEST_DATE, null) } returns existing
        coEvery { dayMarks.updateSymptomMark(capture(updated)) } returns Unit
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.updateSymptomMarkNote(TEST_DATE, "uus", PollenStation.TARTU.id)
        testDispatcher.scheduler.runCurrent()

        assertEquals(PollenStation.TARTU.id, updated.captured.stationId)
        assertEquals("uus", updated.captured.notes)
        assertNotEquals(PollenStation.KURESSAARE.id, updated.captured.stationId)
    }

    @Test(timeout = 30_000)
    fun `a note-only day mark edit leaves the stored station untouched`() {
        val existing = SymptomMark(
            id = 7,
            date = TEST_DATE,
            notes = "vana",
            stationId = PollenStation.JOHVI.id
        )
        every { profileStore.getSelectedStation() } returns PollenStation.KURESSAARE
        val updated = slot<SymptomMark>()
        coEvery { dayMarks.getSymptomMarkForDate(TEST_DATE, null) } returns existing
        coEvery { dayMarks.updateSymptomMark(capture(updated)) } returns Unit
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.updateSymptomMarkNote(TEST_DATE, "uus", existing.stationId)
        testDispatcher.scheduler.runCurrent()

        assertEquals(PollenStation.JOHVI.id, updated.captured.stationId)
    }

    @Test(timeout = 30_000)
    fun `correcting a quick mark persists the new station under the same id`() {
        val mark = QuickMark(
            id = 4242,
            date = TEST_DATE,
            timeSlot = TimeSlot.FULL_DAY,
            icon = "\uD83E\uDD27",
            stationId = PollenStation.TALLINN.id
        )
        val updated = slot<QuickMark>()
        coEvery { dayMarks.updateQuickMark(capture(updated)) } returns 1
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.updateQuickMark(mark.copy(stationId = PollenStation.PARNU.id))
        testDispatcher.scheduler.runCurrent()

        assertEquals(PollenStation.PARNU.id, updated.captured.stationId)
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
            stationId = PollenStation.TALLINN.id
        )
        val writes = mutableListOf<QuickMark>()
        coEvery { dayMarks.updateQuickMark(capture(writes)) } returns 1
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        val controller = UndoController(CoroutineScope(testDispatcher))
        var persisted: QuickMark? = null
        val onUpdated: (QuickMark) -> Unit = { mark ->
            persisted = mark
            viewModel.updateQuickMark(mark)
        }
        onUpdated(original.copy(stationId = PollenStation.PARNU.id))
        controller.request(message = "m", actionLabel = "undo") { onUpdated(original) }
        testDispatcher.scheduler.runCurrent()
        assertEquals(PollenStation.PARNU.id, persisted?.stationId)

        runBlocking { controller.undo() }
        testDispatcher.scheduler.runCurrent()

        assertEquals(2, writes.size)
        assertEquals(PollenStation.TALLINN.id, writes.last().stationId)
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
            stationId = PollenStation.TALLINN.id
        )
        coEvery { dayMarks.updateQuickMark(any()) } returns 0
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.updateQuickMark(mark.copy(stationId = PollenStation.PARNU.id))
        testDispatcher.scheduler.runCurrent()

        assertTrue("A vanished row must not be pushed back to Firestore.", sync.quickMarksCorrected.isEmpty())
    }

    @Test(timeout = 30_000)
    fun `a day-mark correction reports success when the mark is actually updated`() {
        val existing = SymptomMark(
            id = 9L,
            date = TEST_DATE,
            notes = "vana",
            createdAt = 1_000L,
            stationId = PollenStation.TALLINN.id
        )
        coEvery { dayMarks.getSymptomMarkForDate(TEST_DATE, null) } returns existing
        coEvery { dayMarks.updateSymptomMark(any()) } returns Unit
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        var applied: Boolean? = null
        viewModel.updateSymptomMarkNote(TEST_DATE, "uus", PollenStation.TARTU.id) { applied = it }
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
            stationId = PollenStation.PARNU.id
        )
        coEvery { dayMarks.updateQuickMark(any()) } returns 1
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.updateQuickMark(mark)
        testDispatcher.scheduler.runCurrent()

        val emitted = sync.quickMarksCorrected.single()
        assertEquals(4242L, emitted.id)
        assertEquals(PollenStation.PARNU.id, emitted.stationId)
    }

    @Test(timeout = 30_000)
    fun `correcting a quick mark leaves the diary entry untouched`() {
        val mark = QuickMark(
            id = 4242,
            date = TEST_DATE,
            timeSlot = TimeSlot.FULL_DAY,
            icon = "\uD83E\uDD27",
            stationId = PollenStation.TALLINN.id
        )
        coEvery { dayMarks.updateQuickMark(any()) } returns 1
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.updateQuickMark(mark.copy(stationId = PollenStation.PARNU.id))
        testDispatcher.scheduler.runCurrent()

        coVerify(exactly = 0) { diaryEntries.updateEntry(any()) }
        coVerify(exactly = 0) { diaryEntries.insertEntry(any()) }
    }

    @Test(timeout = 30_000)
    fun `an entry saved for a linked child carries both the child uid and the form station`() {
        every { profileStore.getSelectedStation() } returns PollenStation.TALLINN
        val inserted = slot<DiaryEntry>()
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, "child-1") } returns emptyList()
        coEvery { diaryEntries.insertEntry(capture(inserted)) } answers { inserted.captured.id }
        coEvery { diaryEntries.insertDiarySymptom(any()) } returns Unit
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
            stationId = PollenStation.TARTU.id
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals("child-1", inserted.captured.targetUid)
        assertEquals(PollenStation.TARTU.id, inserted.captured.stationId)
    }

    @Test(timeout = 30_000)
    fun `the entry form produces the same station for owner and child alike`() {
        listOf(null, "child-1", "dependent-7").forEach { targetUid ->
            clearMocks(medications, diaryEntries, dayMarks, answers = false, recordedCalls = true, verificationMarks = true)
            every { profileStore.getSelectedStation() } returns PollenStation.TALLINN
            val inserted = slot<DiaryEntry>()
            coEvery { diaryEntries.getEntriesForDate(TEST_DATE, targetUid) } returns emptyList()
            coEvery { diaryEntries.insertEntry(capture(inserted)) } answers { inserted.captured.id }
            coEvery { diaryEntries.insertDiarySymptom(any()) } returns Unit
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
                stationId = PollenStation.PARNU.id
            )
            testDispatcher.scheduler.runCurrent()

            assertEquals(
                "Station outcome differed for targetUid=$targetUid",
                PollenStation.PARNU.id,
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
            stationId = PollenStation.TALLINN.id
        )
        val updated = slot<QuickMark>()
        coEvery { dayMarks.updateQuickMark(capture(updated)) } returns 1
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel().apply { setActiveTargetUid("child-1") }
        testDispatcher.scheduler.runCurrent()

        viewModel.updateQuickMark(mark.copy(stationId = PollenStation.TARTU.id))
        testDispatcher.scheduler.runCurrent()

        assertEquals("child-1", updated.captured.targetUid)
        assertEquals(PollenStation.TARTU.id, updated.captured.stationId)
        assertEquals(4242L, updated.captured.id)
    }

    @Test(timeout = 30_000)
    fun `a new day mark for a child still takes the parent preselection after the location corrections`() {
        every { profileStore.getSelectedStation() } returns PollenStation.JOHVI
        val inserted = slot<SymptomMark>()
        coEvery { dayMarks.getSymptomMarkForDate(TEST_DATE, "child-1") } returns null
        coEvery { dayMarks.insertSymptomMark(capture(inserted)) } returns 1L
        val viewModel = createViewModel().apply { setActiveTargetUid("child-1") }
        testDispatcher.scheduler.runCurrent()

        viewModel.toggleSymptomMark(TEST_DATE, "uus")
        testDispatcher.scheduler.runCurrent()

        assertEquals(PollenStation.JOHVI.id, inserted.captured.stationId)
    }

    private fun stubEmptyDay() {
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, null) } returns emptyList()
        coEvery { dayMarks.getQuickMarksForDate(TEST_DATE, null) } returns emptyList()
        coEvery { medications.getMedicationEntriesForDate(TEST_DATE, null) } returns emptyList()
    }

    @Test
    fun `a new medication course gets a minted id shared by Room and the upload`() {
        val inserted = slot<MedicationEntry>()
        coEvery { medications.insertMedicationEntryWithFreshId(capture(inserted)) } coAnswers {
            firstArg<MedicationEntry>().let { it.copy(id = it.id.takeIf { id -> id != 0L } ?: 1L) }
        }
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.insertMedicationEntry(MedicationEntry(medicationId = 3L, startDate = TEST_DATE))
        testDispatcher.scheduler.runCurrent()
        val uploaded = sync.medicationEntriesUploaded

        val id = uploaded.single().id
        assertNotEquals(0L, id)
        assertNotEquals(1L, id)
        assertEquals(id, inserted.captured.id)
    }

    @Test
    fun `a new course with a reminder is scheduled under the minted id`() {
        val inserted = slot<MedicationEntry>()
        coEvery { medications.insertMedicationEntryWithFreshId(capture(inserted)) } coAnswers {
            firstArg<MedicationEntry>().let { it.copy(id = it.id.takeIf { id -> id != 0L } ?: 1L) }
        }
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.insertMedicationEntry(
            MedicationEntry(medicationId = 3L, startDate = TEST_DATE, reminderEnabled = true)
        )
        testDispatcher.scheduler.runCurrent()

        val scheduled = reminderScheduler.scheduled.single().entry
        assertNotEquals(0L, scheduled.id)
        assertNotEquals(1L, scheduled.id)
        assertEquals(inserted.captured.id, scheduled.id)
        assertEquals(sync.medicationEntriesUploaded.single().id, scheduled.id)
    }

    @Test
    fun `a new course is scheduled with its record's name, the owner's nickname and the custom flag`() {
        coEvery { medications.insertMedicationEntryWithFreshId(any()) } coAnswers { firstArg<MedicationEntry>().copy(id = 7L) }
        coEvery { medications.getMedicationRecord(3L) } returns MedicationRecord(id = 3L, name = "Minu rohi", isCustom = true)
        every { profileStore.get() } returns UserProfile(nickname = "Mari")
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.insertMedicationEntry(MedicationEntry(medicationId = 3L, startDate = TEST_DATE, reminderEnabled = true))
        testDispatcher.scheduler.runCurrent()

        val call = reminderScheduler.calls.filterIsInstance<Call.Schedule>().single()
        assertEquals("Minu rohi", call.medicationName)
        assertEquals("Mari", call.personName)
        assertTrue(call.isCustom)
    }

    @Test
    fun `a course of the same medication and start day as a stored one is inserted as a new course and a keyed one keeps its id`() {
        coEvery { medications.getMedicationEntryByMatch(3L, TEST_DATE, null) } returns
            MedicationEntry(id = 11L, medicationId = 3L, startDate = TEST_DATE)
        coEvery { medications.updateMedicationEntry(any()) } returns Unit
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.insertMedicationEntry(MedicationEntry(medicationId = 3L, startDate = TEST_DATE))
        viewModel.insertMedicationEntry(MedicationEntry(id = 22L, medicationId = 4L, startDate = TEST_DATE))
        testDispatcher.scheduler.runCurrent()

        val uploadedIds = sync.medicationEntriesUploaded.map { it.id }
        assertEquals(2, uploadedIds.size)
        assertTrue("the stored course is not written: $uploadedIds", 11L !in uploadedIds && 0L !in uploadedIds)
        assertEquals(22L, uploadedIds.last())
        coVerify(exactly = 0) { medications.updateMedicationEntry(any()) }
        coVerify(exactly = 2) { medications.insertMedicationEntryWithFreshId(any()) }
    }

    @Test
    fun `a new custom medication gets a minted id shared by Room and the upload`() {
        val inserted = slot<MedicationRecord>()
        coEvery { medications.insertMedicationWithFreshId(capture(inserted)) } coAnswers {
            firstArg<MedicationRecord>().let { it.copy(id = it.id.takeIf { id -> id != 0L } ?: 1L) }
        }
        coEvery { medications.getMedicationByName(any(), any()) } returns null
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.insertMedicationRecord(MedicationRecord(name = "Oma rohi", isCustom = true))
        testDispatcher.scheduler.runCurrent()
        val uploaded = sync.medicationRecordsUploaded

        val id = uploaded.single().id
        assertNotEquals(0L, id)
        assertNotEquals(1L, id)
        assertEquals(id, inserted.captured.id)
    }

    @Test
    fun `an existing or explicitly keyed custom medication keeps its id`() {
        coEvery { medications.getMedicationByName("Olemas", null) } returns MedicationRecord(id = 11L, name = "Olemas", isCustom = true)
        coEvery { medications.getMedicationByName("Uus", null) } returns null
        coEvery { medications.updateMedication(any()) } returns Unit
        coEvery { medications.insertMedicationWithFreshId(any()) } coAnswers { firstArg() }
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.insertMedicationRecord(MedicationRecord(name = "Olemas", isCustom = true))
        viewModel.insertMedicationRecord(MedicationRecord(id = 22L, name = "Uus", isCustom = true))
        testDispatcher.scheduler.runCurrent()
        val uploaded = sync.medicationRecordsUploaded

        assertEquals(listOf(11L, 22L), uploaded.map { it.id })
        coVerify(exactly = 1) { medications.insertMedicationWithFreshId(match { it.id == 22L }) }
    }

    @Test
    fun `a new course for a remote-only medication adopts its record first and a failed save does not crash`() {
        recordingAppLog { lines ->
            val remoteRecord = MedicationRecord(id = 700L, name = "Nasonex", isCustom = true)
            coEvery { medications.getMedicationRecord(700L) } returns null
            coEvery { medications.adoptMedicationRecord(remoteRecord, null) } returns 12L
            val inserted = mutableListOf<MedicationEntry>()
            coEvery { medications.insertMedicationEntryWithFreshId(capture(inserted)) } coAnswers { firstArg() } andThenThrows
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
    fun `marking a remote-only course taken uploads the shared fact for the person shown`() {
        coEvery { medications.getMedicationEntriesForMonthTarget(any(), any(), any()) } returns emptyList()
        coEvery { medications.getActiveMedicationEntriesTarget(any(), any()) } returns emptyList()
        coEvery { medications.getAllMedicationEntriesTarget(any()) } returns emptyList()
        sync.dependents.value = listOf(DependentPerson("dep-1", "Isa", "👴", 0))
        val viewModel = createViewModel().apply { setActiveTargetUid("dep-1", "Isa") }
        testDispatcher.scheduler.runCurrent()

        viewModel.markRemoteEntryTakenToday(900L, takenByUid = "stale", date = TAKEN_DATE)
        viewModel.unmarkRemoteEntryTakenToday(900L, remoteLogId = 77L, date = TAKEN_DATE)
        testDispatcher.scheduler.runCurrent()

        val fact = sync.takenLogsUploaded.single()
        assertEquals(medicationTakenFactId(900L, TAKEN_DATE) to 900L, fact.id to fact.medicationEntryId)
        assertEquals("me", fact.takenByUid)
        assertEquals("taken at the use case's clock", writeClock.nowMillis(), fact.takenAt)
        assertEquals(listOf(77L), sync.takenLogsDeleted)
        assertEquals(listOf("dep-1", "dep-1"), sync.calls.map { it.args[0] })
    }

    @Test
    fun `marking a person's remote-only course taken uploads the shared fact for that person at the clock's time`() {
        coEvery { medications.getMedicationEntriesForMonthTarget(any(), any(), any()) } returns emptyList()
        coEvery { medications.getActiveMedicationEntriesTarget(any(), any()) } returns emptyList()
        coEvery { medications.getAllMedicationEntriesTarget(any()) } returns emptyList()
        sync.dependents.value = listOf(DependentPerson("dep-1", "Isa", "👴", 0))
        val viewModel = createViewModel().apply { setActiveTargetUid("dep-1", "Isa") }
        testDispatcher.scheduler.runCurrent()

        viewModel.markPersonEntryTaken(900L, "dep-1", TAKEN_DATE)
        testDispatcher.scheduler.runCurrent()

        val log = sync.takenLogsUploaded.single()
        assertEquals("the deterministic fact id, not a minted one", medicationTakenFactId(900L, TAKEN_DATE), log.id)
        assertEquals(Triple(900L, TAKEN_DATE, "me"), Triple(log.medicationEntryId, log.date, log.takenByUid))
        assertEquals(writeClock.nowMillis(), log.takenAt)
        assertEquals(listOf("dep-1"), sync.calls.map { it.args[0] })
    }

    @Test
    fun `a remote-only mark survives the calendar's scope being cancelled`() {
        coEvery { medications.getMedicationEntriesForMonthTarget(any(), any(), any()) } returns emptyList()
        coEvery { medications.getActiveMedicationEntriesTarget(any(), any()) } returns emptyList()
        coEvery { medications.getAllMedicationEntriesTarget(any()) } returns emptyList()
        sync.linkedChildren.value = listOf(LinkedChild("kid", "Mia", "🐱", 0))
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.markPersonEntryTaken(900L, "kid", TAKEN_DATE)
        viewModel.viewModelScope.cancel()
        testDispatcher.scheduler.runCurrent()

        assertEquals(medicationTakenFactId(900L, TAKEN_DATE), sync.takenLogsUploaded.single().id)
    }

    @Test
    fun `one dose marked from the person and from the parent is one taken fact`() {
        coEvery { medications.getMedicationEntriesForMonthTarget(any(), any(), any()) } returns emptyList()
        coEvery { medications.getActiveMedicationEntriesTarget(any(), any()) } returns emptyList()
        coEvery { medications.getAllMedicationEntriesTarget(any()) } returns emptyList()
        fun takenUploads() = sync.calls.filter { it.name == "uploadMedicationTakenLog" }

        sync.currentUid.value = "kid"
        val personsView = createViewModel()
        testDispatcher.scheduler.runCurrent()
        personsView.markRemoteEntryTakenToday(900L, date = TAKEN_DATE)
        testDispatcher.scheduler.runCurrent()
        val personsFact = takenUploads().single().let { it.args[0] to it.args[1] as MedicationTakenLog }

        sync.calls.clear()
        sync.currentUid.value = "me"
        sync.linkedChildren.value = listOf(LinkedChild("kid", "Mia", "🐱", 0))
        val parentsView = createViewModel()
        testDispatcher.scheduler.runCurrent()
        parentsView.markPersonEntryTaken(900L, "kid", TAKEN_DATE)
        testDispatcher.scheduler.runCurrent()
        val parentsFact = takenUploads().single().let { it.args[0] to it.args[1] as MedicationTakenLog }

        assertEquals("both in the person's namespace", "kid" to "kid", personsFact.first to parentsFact.first)
        assertEquals(medicationTakenFactId(900L, TAKEN_DATE), personsFact.second.id)
        assertEquals("one document", personsFact.second.id, parentsFact.second.id)
        assertEquals("the later mark restamps who took it", "kid" to "me", personsFact.second.takenByUid to parentsFact.second.takenByUid)
    }

    @Test
    fun `deleting an adopted course deletes the remote document under its remote id`() {
        coEvery { medications.deleteMedicationEntry(any()) } returns Unit
        coEvery { medications.getMedicationEntry(any()) } returns null
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.deleteMedicationEntry(MedicationEntry(id = 7L, medicationId = 3L, startDate = TEST_DATE, remoteId = 900L))
        viewModel.deleteMedicationEntry(MedicationEntry(id = 8L, medicationId = 3L, startDate = TEST_DATE))
        testDispatcher.scheduler.runCurrent()

        assertEquals(listOf(900L, 8L), sync.medicationEntriesDeleted)
        assertTrue((900L to null) in reminderScheduler.cancelledKeys)
        assertTrue((7L to null) in reminderScheduler.cancelledKeys)
        assertEquals(2, reminderScheduler.calls.count { it is Call.CancelDeletedEntry })
    }

    @Test
    fun `editing a course cancels its old alarm and schedules the edited one`() {
        val stored = MedicationEntry(
            id = 5L, medicationId = 3L, startDate = TEST_DATE, reminderEnabled = true,
            reminderTime = "08:00", remoteId = 900L
        )
        coEvery { medications.getMedicationEntry(5L) } returns stored
        coEvery { medications.updateMedicationEntry(any()) } returns Unit
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.updateMedicationEntry(stored.copy(reminderTime = "21:15", endDate = "2026-12-31", remoteId = null))
        testDispatcher.scheduler.runCurrent()

        assertEquals(listOf(Call.CancelEntry::class, Call.Schedule::class), reminderScheduler.calls.map { it::class })
        assertEquals(listOf(900L to null, 5L to null), reminderScheduler.cancelledKeys)
        coVerify { medications.updateMedicationEntry(match { it.remoteId == 900L && it.reminderTime == "21:15" }) }
        val scheduled = reminderScheduler.scheduled.single().entry
        assertEquals("21:15", scheduled.reminderTime)
        assertEquals("2026-12-31", scheduled.endDate)
        assertEquals(900L, scheduled.remoteId)
    }

    @Test
    fun `an edit that turns the reminder off only cancels the alarm`() {
        val stored = MedicationEntry(id = 5L, medicationId = 3L, startDate = TEST_DATE, reminderEnabled = true)
        coEvery { medications.getMedicationEntry(5L) } returns stored
        coEvery { medications.updateMedicationEntry(any()) } returns Unit
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.updateMedicationEntry(stored.copy(reminderEnabled = false))
        testDispatcher.scheduler.runCurrent()

        assertTrue((5L to null) in reminderScheduler.cancelledKeys)
        assertTrue(reminderScheduler.scheduled.isEmpty())
    }

    @Test
    fun `a new, edited or remote-only course that breaks the rule is not written, planned or uploaded`() {
        recordingAppLog { lines ->
            val viewModel = createViewModel()
            testDispatcher.scheduler.runCurrent()
            val broken = MedicationEntry(id = 11L, medicationId = 3L, startDate = TEST_DATE, endDate = "2020-01-01")

            viewModel.insertMedicationEntry(broken.copy(id = 0L))
            viewModel.updateMedicationEntry(broken)
            viewModel.uploadMedicationEntry(broken, null, MedicationRecord(id = 3L, name = "Zyrtec"))
            testDispatcher.scheduler.runCurrent()

            coVerify(exactly = 0) { medications.insertMedicationEntryWithFreshId(any()) }
            coVerify(exactly = 0) { medications.updateMedicationEntry(any()) }
            assertTrue(reminderScheduler.calls.isEmpty())
            assertTrue(sync.medicationEntriesUploaded.isEmpty())
            assertEquals(
                setOf("insertMedicationEntry", "updateMedicationEntry", "uploadMedicationEntry").map { "$it refused: [END_BEFORE_START]" }.toSet(),
                lines.filter { it.tag == "CalendarViewModel" }.map { it.message }.toSet(),
            )
        }
    }

    @Test
    fun `a new course beside a matching one with an alarm plans only its own alarm and cancels none`() {
        coEvery { medications.getMedicationEntryByMatch(3L, TEST_DATE, null) } returns MedicationEntry(
            id = 11L, medicationId = 3L, startDate = TEST_DATE, reminderEnabled = true, remoteId = 910L
        )
        coEvery { medications.updateMedicationEntry(any()) } returns Unit
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.insertMedicationEntry(
            MedicationEntry(medicationId = 3L, startDate = TEST_DATE, reminderEnabled = true, reminderTime = "10:00")
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals(listOf(Call.Schedule::class), reminderScheduler.calls.map { it::class })
        assertTrue(reminderScheduler.cancelledKeys.isEmpty())
        val scheduled = reminderScheduler.scheduled.single().entry
        assertNotEquals(11L, scheduled.id)
        assertEquals(null, scheduled.remoteId)
        assertEquals("10:00", scheduled.reminderTime)
        coVerify(exactly = 0) { medications.updateMedicationEntry(any()) }
    }

    @Test
    fun `a local-only delete cancels the stored course or, when none is stored, the bare id`() {
        val stored = MedicationEntry(id = 5L, medicationId = 3L, startDate = TEST_DATE, remoteId = 900L)
        coEvery { medications.getMedicationEntry(5L) } returns stored
        coEvery { medications.getMedicationEntry(6L) } returns null
        coEvery { medications.deleteMedicationEntryById(any()) } returns Unit
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.deleteMedicationEntryLocal(5L)
        testDispatcher.scheduler.runCurrent()
        viewModel.deleteMedicationEntryLocal(6L)
        testDispatcher.scheduler.runCurrent()

        assertEquals(listOf(Call.CancelDeletedEntry(stored), Call.CancelDeletedId(6L, null)), reminderScheduler.calls)
    }

    @Test
    fun `deleting a medication cancels the alarm of each active course that uses it`() {
        val first = MedicationEntry(id = 5L, medicationId = 3L, startDate = TEST_DATE)
        val other = MedicationEntry(id = 6L, medicationId = 4L, startDate = TEST_DATE)
        val second = MedicationEntry(id = 7L, medicationId = 3L, startDate = TEST_DATE, targetUid = "child-1")
        coEvery { medications.getUncompletedMedicationEntries() } returns listOf(first, other, second)
        coEvery { medications.deleteMedication(any()) } returns Unit
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.deleteMedicationRecord(MedicationRecord(id = 3L, name = "Zyrtec"))
        testDispatcher.scheduler.runCurrent()

        assertEquals(listOf(Call.CancelDeletedEntry(first), Call.CancelDeletedEntry(second)), reminderScheduler.calls)
    }

    @Test
    fun `courses the status sync completes have their alarms cancelled`() {
        val ended = MedicationEntry(id = 5L, medicationId = 3L, startDate = "2026-01-01", endDate = "2026-01-31", remoteId = 900L)
        val running = MedicationEntry(id = 6L, medicationId = 3L, startDate = "2026-01-01")
        coEvery { medications.getUncompletedMedicationEntries() } returns listOf(ended, running) andThen emptyList()

        createViewModel()
        testDispatcher.scheduler.runCurrent()

        assertEquals(listOf(Call.CancelEntry(ended.copy(status = MedicationStatus.COMPLETED))), reminderScheduler.calls)
        coVerify(exactly = 0) { medications.updateMedicationStatus(6L, any()) }
    }

    private fun createViewModel() =
        calendarViewModel(
            sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            pollenRepo = pollenRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, writeClock = writeClock
        )

    private companion object {
        const val TEST_DATE = "2026-08-20"
        const val TAKEN_DATE = "2026-06-10"
    }
}
