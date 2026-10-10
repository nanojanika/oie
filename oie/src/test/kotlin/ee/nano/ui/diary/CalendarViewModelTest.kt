package ee.nano.ui.diary

import ee.nano.testsupport.answerTransactionsWithSteps
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.diaryEntriesDeleted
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
import android.app.Application
import android.database.sqlite.SQLiteConstraintException
import ee.nano.testsupport.recordingAppLog
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.SavedMedicationEntry
import ee.nano.domain.model.newRecordId
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.util.DateUtils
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
    private val oieRepo = mockk<IOieRepository>(relaxed = true)
    private val application = mockk<Application>(relaxed = true)
    private val profileStore = mockk<IUserProfileRepository>(relaxed = true)
    private val sync = FakeSyncRoles().apply { currentUid.value = "me" }
    private val reminderScheduler = FakeMedicationReminderScheduler()
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        diaryEntries.answerTransactionsWithSteps()
        Dispatchers.setMain(testDispatcher)

        every { profileStore.getSelectedStation() } returns OieStation.DEFAULT
        every { profileStore.profileFlow } returns kotlinx.coroutines.flow.MutableStateFlow(ee.nano.domain.model.UserProfile())

        every { symptomCatalog.getAllSymptoms() } returns flowOf(emptyList())
        every { symptomCatalog.getAllCustomIcons() } returns flowOf(emptyList())
        every { medications.getAllMedications(any()) } returns flowOf(emptyList())
        coEvery { medications.getMedicationTakenLogsForDate(any(), any()) } returns emptyList()
        coEvery { medications.saveMedicationEntryByMatch(any()) } coAnswers {
            val entry = firstArg<MedicationEntry>()
            val existing = medications.getMedicationEntryByMatch(entry.medicationId, entry.startDate, entry.targetUid)
            if (existing != null) {
                val updated = entry.copy(id = existing.id, remoteId = existing.remoteId)
                medications.updateMedicationEntry(updated)
                SavedMedicationEntry(updated, existing)
            } else {
                val fresh = if (entry.id == 0L) entry.copy(id = newRecordId()) else entry
                SavedMedicationEntry(medications.insertMedicationEntryWithFreshId(fresh), replaced = null)
            }
        }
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
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, oieRepo = oieRepo, reminderScheduler = reminderScheduler, profileStore = UserProfileStore(application))

        testDispatcher.scheduler.runCurrent()

        coVerify { medications.getUncompletedMedicationEntries() }
    }

    @Test(timeout = 30_000)
    fun `month pollen is fetched once per city and month for the selected city`() {
        every { profileStore.getSelectedStation() } returns OieStation.TARTU
        coEvery { oieRepo.getOieDataForMonth(any(), any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.navigateToMonth(2026, 5)
        testDispatcher.scheduler.runCurrent()
        viewModel.navigateToMonth(2026, 6)
        testDispatcher.scheduler.runCurrent()
        viewModel.navigateToMonth(2026, 5)
        testDispatcher.scheduler.runCurrent()

        coVerify(exactly = 1) { oieRepo.getOieDataForMonth(2026, 5, OieStation.TARTU) }
        coVerify(exactly = 1) { oieRepo.getOieDataForMonth(2026, 6, OieStation.TARTU) }
        coVerify(exactly = 0) { oieRepo.getOieDataForMonth(any(), any(), OieStation.TALLINN) }

        viewModel.setSelectedStation(OieStation.TALLINN)
        testDispatcher.scheduler.runCurrent()
        viewModel.setSelectedStation(OieStation.TARTU)
        testDispatcher.scheduler.runCurrent()
        viewModel.setSelectedStation(OieStation.TARTU)
        testDispatcher.scheduler.runCurrent()

        coVerify(exactly = 1) { oieRepo.getOieDataForMonth(2026, 5, OieStation.TALLINN) }
        coVerify(exactly = 1) { oieRepo.getOieDataForMonth(2026, 5, OieStation.TARTU) }
        coVerify(exactly = 6) { diaryEntries.getDatesWithEntries(any(), any()) }
    }

    @Test(timeout = 30_000)
    fun `a city change redraws the dots and the day sheet summary from that city's readings`() {
        val tallinnDay = OieMeasurement(measured = "$TEST_DATE 12:00:00", value = "3", station = OieStation.TALLINN.id, indicator = 48)
        val tartuDay = OieMeasurement(measured = "$TEST_DATE 12:00:00", value = "200", station = OieStation.TARTU.id, indicator = 48)
        coEvery { oieRepo.getOieDataForMonth(2026, 8, OieStation.TALLINN) } returns listOf(tallinnDay)
        coEvery { oieRepo.getOieDataForMonth(2026, 8, OieStation.TARTU) } returns listOf(tartuDay)
        stubEmptyDay()
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            oieRepo = oieRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { TEST_DATE })
        testDispatcher.scheduler.runCurrent()
        fun severityOfTheDay() = (viewModel.calendarState.value as CalendarUiState.Ready).days.single { it.dateStr == TEST_DATE }.oieMaxSeverity
        val tallinnSeverity = severityOfTheDay()

        viewModel.setSelectedStation(OieStation.TARTU)
        testDispatcher.scheduler.runCurrent()
        assertNotEquals("the dot follows the city", tallinnSeverity, severityOfTheDay())

        viewModel.selectDay(TEST_DATE)
        testDispatcher.scheduler.runCurrent()
        assertEquals(listOf("200"), viewModel.selectedDay.value?.oieSummary?.map { it.value })

        viewModel.setSelectedStation(OieStation.TALLINN)
        testDispatcher.scheduler.runCurrent()
        assertEquals(listOf("3"), viewModel.selectedDay.value?.oieSummary?.map { it.value })
    }

    @Test(timeout = 30_000)
    fun `a day sheet opened before its city's month has loaded gets the summary when the month lands`() {
        val tartuOie = CompletableDeferred<List<OieMeasurement>>()
        val tartuDay = OieMeasurement(measured = "$TEST_DATE 12:00:00", value = "200", station = OieStation.TARTU.id, indicator = 48)
        coEvery { oieRepo.getOieDataForMonth(2026, 8, OieStation.TALLINN) } returns emptyList()
        coEvery { oieRepo.getOieDataForMonth(2026, 8, OieStation.TARTU) } coAnswers { tartuOie.await() }
        stubEmptyDay()
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            oieRepo = oieRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { TEST_DATE })
        testDispatcher.scheduler.runCurrent()

        viewModel.setSelectedStation(OieStation.TARTU)
        testDispatcher.scheduler.runCurrent()
        viewModel.selectDay(TEST_DATE)
        testDispatcher.scheduler.runCurrent()
        assertEquals(emptyList<OieMeasurement>(), viewModel.selectedDay.value?.oieSummary)

        tartuOie.complete(listOf(tartuDay))
        testDispatcher.scheduler.runCurrent()
        assertEquals(listOf("200"), viewModel.selectedDay.value?.oieSummary?.map { it.value })
    }

    @Test(timeout = 30_000)
    fun `a city change while a load is suspended cancels it, so only the new city is shown and the old one is fetched again later`() {
        every { profileStore.getSelectedStation() } returns OieStation.TARTU
        val tartuOie = CompletableDeferred<List<OieMeasurement>>()
        val tallinnDay = OieMeasurement(measured = "$TEST_DATE 12:00:00", value = "200", station = OieStation.TALLINN.id, indicator = 48)
        coEvery { oieRepo.getOieDataForMonth(2026, 8, OieStation.TARTU) } coAnswers { tartuOie.await() } andThen emptyList()
        coEvery { oieRepo.getOieDataForMonth(2026, 8, OieStation.TALLINN) } returns listOf(tallinnDay)
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            oieRepo = oieRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { TEST_DATE })
        testDispatcher.scheduler.runCurrent()
        assertEquals("the Tartu load waits on its pollen", CalendarUiState.Loading, viewModel.calendarState.value)

        viewModel.setSelectedStation(OieStation.TALLINN)
        testDispatcher.scheduler.runCurrent()
        tartuOie.complete(emptyList())
        testDispatcher.scheduler.runCurrent()

        val ready = viewModel.calendarState.value as CalendarUiState.Ready
        assertNotEquals(OieSeverity.NONE, ready.days.single { it.dateStr == TEST_DATE }.oieMaxSeverity)
        coVerify(exactly = 1) { diaryEntries.getDatesWithEntries("2026-08", null) }
        viewModel.setSelectedStation(OieStation.TARTU)
        testDispatcher.scheduler.runCurrent()
        coVerify(exactly = 2) { oieRepo.getOieDataForMonth(2026, 8, OieStation.TARTU) }
    }

    @Test(timeout = 30_000)
    fun `the calendar opens on the injected day's month and marks that day as today`() {
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            oieRepo = oieRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { "1999-02-28" })
        testDispatcher.scheduler.runCurrent()

        val ready = viewModel.calendarState.value as CalendarUiState.Ready
        assertEquals(1999 to 2, ready.year to ready.month)
        assertEquals(listOf("1999-02-28"), ready.days.filter { it.isToday }.map { it.dateStr })
        coVerify { dayMarks.getSymptomMarksInRange("1999-02-01", "1999-02-28", null) }
    }

    @Test(timeout = 30_000)
    fun `a month switch while a load is suspended cancels it, so only the new month is read and shown`() {
        val mayOie = CompletableDeferred<List<OieMeasurement>>()
        coEvery { oieRepo.getOieDataForMonth(2026, 5, any()) } coAnswers { mayOie.await() }
        coEvery { oieRepo.getOieDataForMonth(2026, 6, any()) } returns emptyList()
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            oieRepo = oieRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { "2026-05-10" })
        testDispatcher.scheduler.runCurrent()
        assertEquals("the May load waits on its pollen", CalendarUiState.Loading, viewModel.calendarState.value)

        viewModel.navigateToMonth(2026, 6)
        testDispatcher.scheduler.runCurrent()
        mayOie.complete(emptyList())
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
            oieRepo = oieRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { "2026-05-10" })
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
            oieRepo = oieRepo,
            reminderScheduler = reminderScheduler,
            todayProvider = { day },
            profileStore = UserProfileStore(application)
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
    fun `marking the only dose of a one-day course taken cancels its reminder`() {
        val oneDay = MedicationEntry(id = 42L, medicationId = 3L, startDate = "2026-08-15", endDate = "2026-08-15", reminderEnabled = true, remoteId = 900L)
        coEvery { medications.getMedicationTakenLogForDate(42L, "2026-08-15", null) } returns null
        coEvery { medications.getMedicationEntry(42L) } returns oneDay
        coEvery { medications.insertMedicationTakenLog(any()) } returns 1L
        coEvery { medications.updateMedicationStatus(42L, MedicationStatus.COMPLETED) } returns Unit
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            oieRepo = oieRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { "2026-08-15" })
        testDispatcher.scheduler.runCurrent()

        viewModel.markMedicationTaken(42L, "2026-08-15")
        testDispatcher.scheduler.runCurrent()

        coVerify { medications.updateMedicationStatus(42L, MedicationStatus.COMPLETED) }
        assertEquals(listOf(Call.CancelEntry(oneDay)), reminderScheduler.calls)
    }

    @Test(timeout = 30_000)
    fun `a day change first seen by a taken toggle still redraws the grid with the new today`() {
        var day = "2026-08-14"
        coEvery { medications.getMedicationTakenLogForDate(any(), any(), any()) } returns null
        coEvery { medications.getMedicationEntry(42L) } returns null
        coEvery { medications.deleteMedicationTakenLogsForEntryInRange(any(), any(), any(), any()) } returns emptyList()
        val viewModel = calendarViewModel(sync = sync, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks,
            oieRepo = oieRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { day })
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
            oieRepo = oieRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { day })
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
            oieRepo = oieRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { day },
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
            oieRepo = oieRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { day },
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
            oieRepo = oieRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, todayProvider = { day })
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

        viewModel.saveEntry(TEST_DATE, null, TimeSlot.MORNING, null, 5, "late", emptyMap(), emptyList(), OieStation.TARTU.id)
        testDispatcher.scheduler.runCurrent()
        assertTrue("nothing goes out before the row is written", sync.calls.isEmpty())

        viewModel.setActiveTargetUid(null)
        roomWrite.complete(Unit)
        testDispatcher.scheduler.runCurrent()

        assertEquals("late", sync.diaryEntriesUploaded.single().first.notes)
        assertEquals(listOf("child"), sync.targetsOf("uploadDiaryEntryFull"))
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
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, "active-target") } returns emptyList()
        coEvery { diaryEntries.insertEntry(capture(insertedEntry)) } answers {
            events += "insert-entry"
            41L
        }
        coEvery { diaryEntries.insertDiarySymptom(any()) } answers { events += "insert-symptom" }
        coEvery { diaryEntries.getEntriesWithSymptomsInRange(any(), any(), any(), any()) } answers {
            if (sync.calls.isNotEmpty() && "upload" !in events) events += "upload"
            events += "refresh"
            emptyList()
        }

        viewModel.toggleSymptomMark(TEST_DATE, "note")
        testDispatcher.scheduler.runCurrent()
        val saved = sync.diaryEntriesUploaded.single()
        assertEquals(listOf("active-target"), sync.targetsOf("uploadDiaryEntryFull"))

        assertEquals(TEST_DATE, insertedEntry.captured.date)
        assertEquals("note", insertedEntry.captured.notes)
        assertEquals("active-target", insertedEntry.captured.targetUid)
        assertEquals(7, insertedEntry.captured.overallSeverity)
        assertEquals("active-target", saved.first.targetUid)
        assertEquals(7, saved.first.overallSeverity)
        assertEquals(listOf(DiarySymptom(41L, 8L, null)), saved.second)
        assertTrue(saved.third.isEmpty())
        assertEquals(listOf("insert-entry", "insert-symptom", "upload"), events.take(3))
        assertTrue(events.drop(3).all { it == "refresh" })
        assertTrue(events.size > 3)
    }

    @Test
    fun `existing monitored symptom deletes otherwise empty entry`() {
        val entry = DiaryEntry(id = 22L, date = TEST_DATE)
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, null) } returns listOf(entry)
        coEvery { diaryEntries.getDiarySymptomsForEntry(22L) } returns listOf(DiarySymptom(22L, 8L, null))
        coEvery { diaryEntries.getAllergensForEntryOnce(22L) } returns emptyList()
        val viewModel = createViewModel().apply { setMonitoredSymptomIds(setOf(8L)) }
        testDispatcher.scheduler.runCurrent()
        val events = mutableListOf<String>()
        coEvery { diaryEntries.deleteDiarySymptom(22L, 8L) } answers { events += "delete-symptom" }
        coEvery { diaryEntries.deleteEntry(entry) } answers { events += "delete-entry (uploads so far: ${sync.calls.size})" }

        viewModel.toggleSymptomMark(TEST_DATE)
        testDispatcher.scheduler.runCurrent()

        assertEquals(listOf(22L), sync.diaryEntriesDeleted)
        assertTrue(sync.diaryEntriesUploaded.isEmpty())
        assertEquals("the remote delete follows the local one", listOf("delete-symptom", "delete-entry (uploads so far: 0)"), events.take(2))
        coVerify { diaryEntries.deleteDiarySymptom(22L, 8L) }
        coVerify { diaryEntries.deleteEntry(entry) }
    }

    @Test
    fun `removing monitored symptom preserves notes allergens and remaining symptoms`() {
        val entry = DiaryEntry(id = 22L, date = TEST_DATE, notes = "keep")
        val removed = DiarySymptom(22L, 8L, null)
        val retained = DiarySymptom(22L, 9L, 4)
        val allergen = AllergenEntry(diaryEntryId = 22L, name = "Dust", category = AllergenCategory.OTHER)
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, null) } returns listOf(entry)
        coEvery { diaryEntries.getDiarySymptomsForEntry(22L) } returns listOf(removed, retained)
        coEvery { diaryEntries.getAllergensForEntryOnce(22L) } returns listOf(allergen)
        val viewModel = createViewModel().apply { setMonitoredSymptomIds(setOf(8L)) }

        viewModel.toggleSymptomMark(TEST_DATE)
        testDispatcher.scheduler.runCurrent()

        val (_, savedSymptoms, savedAllergens) = sync.diaryEntriesUploaded.single()
        assertEquals(listOf(retained), savedSymptoms)
        assertEquals(listOf(allergen), savedAllergens)
        coVerify { diaryEntries.deleteDiarySymptom(22L, 8L) }
        coVerify(exactly = 0) { diaryEntries.deleteEntry(any()) }
    }

    @Test
    fun `missing monitored symptom is appended and complete details are emitted`() {
        val entry = DiaryEntry(id = 22L, date = TEST_DATE)
        val existing = DiarySymptom(22L, 9L, 4)
        val allergen = AllergenEntry(diaryEntryId = 22L, name = "Dust", category = AllergenCategory.OTHER)
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, null) } returns listOf(entry)
        coEvery { diaryEntries.getDiarySymptomsForEntry(22L) } returns listOf(existing)
        coEvery { diaryEntries.getAllergensForEntryOnce(22L) } returns listOf(allergen)
        val inserted = slot<DiarySymptom>()
        coEvery { diaryEntries.insertDiarySymptom(capture(inserted)) } returns Unit
        val viewModel = createViewModel().apply { setMonitoredSymptomIds(setOf(8L)) }

        viewModel.toggleSymptomMark(TEST_DATE)
        testDispatcher.scheduler.runCurrent()
        val (savedEntry, savedSymptoms, savedAllergens) = sync.diaryEntriesUploaded.single()

        assertEquals(DiarySymptom(22L, 8L, null), inserted.captured)
        assertEquals(entry, savedEntry)
        assertEquals(listOf(existing, inserted.captured), savedSymptoms)
        assertEquals(listOf(allergen), savedAllergens)
    }

    @Test
    fun `when the one-entry guard aborts the insert, the day's existing entry takes the monitored symptom`() {
        val existing = DiaryEntry(id = 22L, date = TEST_DATE)
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, null) } returnsMany listOf(emptyList(), listOf(existing))
        val abort = mockk<SQLiteConstraintException> { every { message } returns DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE }
        coEvery { diaryEntries.insertEntry(any()) } throws abort
        coEvery { diaryEntries.getDiarySymptomsForEntry(22L) } returns emptyList()
        coEvery { diaryEntries.getAllergensForEntryOnce(22L) } returns emptyList()
        val inserted = slot<DiarySymptom>()
        coEvery { diaryEntries.insertDiarySymptom(capture(inserted)) } returns Unit
        val viewModel = createViewModel().apply { setMonitoredSymptomIds(setOf(8L)) }

        viewModel.toggleSymptomMark(TEST_DATE)
        testDispatcher.scheduler.runCurrent()

        assertEquals(DiarySymptom(22L, 8L, null), inserted.captured)
        assertEquals(existing, sync.diaryEntriesUploaded.single().first)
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
        every { profileStore.getSelectedStation() } returns OieStation.TARTU
        coEvery { dayMarks.getSymptomMarkForDate(TEST_DATE, null) } returns null
        val inserted = slot<SymptomMark>()
        coEvery { dayMarks.insertSymptomMark(capture(inserted)) } returns 30L

        createViewModel().toggleSymptomMark(TEST_DATE)
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.TARTU.id, inserted.captured.stationId)
        assertNotEquals(0, inserted.captured.stationId)
    }

    @Test
    fun `a quick mark takes the station the form was showing`() {
        every { profileStore.getSelectedStation() } returns OieStation.PARNU
        val inserted = slot<QuickMark>()
        coEvery { dayMarks.insertQuickMark(capture(inserted)) } returns 12L
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()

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
        coEvery { dayMarks.insertQuickMark(capture(inserted)) } returns 12L
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()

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
        coEvery { dayMarks.insertQuickMark(capture(inserted)) } returns 12L
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()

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
        coEvery { dayMarks.insertQuickMark(capture(inserted)) } coAnswers { firstArg<QuickMark>().id }
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.insertQuickMark(
            TEST_DATE, TimeSlot.MORNING, 8, "\uD83E\uDD27",
            stationId = OieStation.TARTU.id
        )
        testDispatcher.scheduler.runCurrent()
        val uploaded = sync.quickMarksUploaded
        assertEquals(listOf("me"), sync.targetsOf("uploadQuickMark"))

        assertEquals(1, uploaded.size)
        assertEquals(inserted.captured, uploaded.single())
        assertNotEquals(0L, uploaded.single().id)
        assertEquals(OieStation.TARTU.id, uploaded.single().stationId)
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
            stationId = OieStation.PARNU.id
        )
        testDispatcher.scheduler.runCurrent()
        val uploaded = sync.quickMarksUploaded.singleOrNull()
        assertEquals(listOf("child-uid"), sync.targetsOf("uploadQuickMark"))

        assertEquals("child-uid", uploaded?.targetUid)
        assertEquals(OieStation.PARNU.id, uploaded?.stationId)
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

    @Test
    fun `a day mark stored as a diary entry takes the preselected station`() {
        every { profileStore.getSelectedStation() } returns OieStation.JOHVI
        val inserted = slot<DiaryEntry>()
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, null) } returns emptyList()
        coEvery { diaryEntries.insertEntry(capture(inserted)) } returns 5L
        coEvery { diaryEntries.insertDiarySymptom(any()) } returns Unit
        coEvery { diaryEntries.getEntriesWithSymptomsInRange(any(), any(), any(), any()) } returns emptyList()
        coEvery { dayMarks.getSymptomMarkForDate(TEST_DATE, null) } returns null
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
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, null) } returns listOf(existing)
        coEvery { diaryEntries.getDiarySymptomsForEntry(42) } returns emptyList()
        coEvery { diaryEntries.getAllergensForEntryOnce(42) } returns emptyList()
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
        coEvery { dayMarks.getSymptomMarkForDate(TEST_DATE, null) } returns existing
        coEvery { dayMarks.updateSymptomMark(capture(updated)) } returns Unit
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
        coEvery { dayMarks.getSymptomMarkForDate(TEST_DATE, null) } returns existing
        coEvery { dayMarks.updateSymptomMark(capture(updated)) } returns Unit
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
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, null) } returns listOf(entry)
        coEvery { diaryEntries.updateEntry(capture(updated)) } returns Unit
        coEvery { diaryEntries.getDiarySymptomsForEntry(42) } returns emptyList()
        coEvery { diaryEntries.getAllergensForEntryOnce(42) } returns emptyList()
        coEvery { diaryEntries.getEntriesWithSymptomsInRange(any(), any(), any(), any()) } returns emptyList()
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
        coEvery { dayMarks.updateQuickMark(capture(updated)) } returns 1
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()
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
        coEvery { dayMarks.updateQuickMark(any()) } returns 0
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.updateQuickMark(mark.copy(stationId = OieStation.PARNU.id))
        testDispatcher.scheduler.runCurrent()

        assertTrue("A vanished row must not be pushed back to Firestore.", sync.quickMarksCorrected.isEmpty())
    }

    @Test(timeout = 30_000)
    fun `a day-mark correction reports failure when the monitored branch cannot write`() {
        coEvery { diaryEntries.getEntriesForDate(TEST_DATE, null) } returns emptyList()
        val viewModel = createViewModel().apply {
            setMonitoredSymptomIds(setOf(7L))
        }
        testDispatcher.scheduler.runCurrent()

        var applied: Boolean? = null
        viewModel.updateSymptomMarkNote(TEST_DATE, "uus", OieStation.TARTU.id) { applied = it }
        testDispatcher.scheduler.runCurrent()

        assertEquals(false, applied)
        coVerify(exactly = 0) { diaryEntries.updateEntry(any()) }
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
        coEvery { dayMarks.getSymptomMarkForDate(TEST_DATE, null) } returns existing
        coEvery { dayMarks.updateSymptomMark(any()) } returns Unit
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
        coEvery { dayMarks.updateQuickMark(any()) } returns 1
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.updateQuickMark(mark)
        testDispatcher.scheduler.runCurrent()

        val emitted = sync.quickMarksCorrected.single()
        assertEquals(4242L, emitted.id)
        assertEquals(OieStation.PARNU.id, emitted.stationId)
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
        coEvery { dayMarks.updateQuickMark(any()) } returns 1
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.updateQuickMark(mark.copy(stationId = OieStation.PARNU.id))
        testDispatcher.scheduler.runCurrent()

        coVerify(exactly = 0) { diaryEntries.updateEntry(any()) }
        coVerify(exactly = 0) { diaryEntries.insertEntry(any()) }
    }

    @Test(timeout = 30_000)
    fun `an entry saved for a linked child carries both the child uid and the form station`() {
        every { profileStore.getSelectedStation() } returns OieStation.TALLINN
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
            stationId = OieStation.TARTU.id
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals("child-1", inserted.captured.targetUid)
        assertEquals(OieStation.TARTU.id, inserted.captured.stationId)
    }

    @Test(timeout = 30_000)
    fun `the entry form produces the same station for owner and child alike`() {
        listOf(null, "child-1", "dependent-7").forEach { targetUid ->
            clearMocks(medications, diaryEntries, dayMarks, answers = false, recordedCalls = true, verificationMarks = true)
            every { profileStore.getSelectedStation() } returns OieStation.TALLINN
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
        coEvery { dayMarks.updateQuickMark(capture(updated)) } returns 1
        coEvery { dayMarks.getQuickMarksForDate(any(), any()) } returns emptyList()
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
        coEvery { dayMarks.getSymptomMarkForDate(TEST_DATE, "child-1") } returns null
        coEvery { dayMarks.insertSymptomMark(capture(inserted)) } returns 1L
        coEvery { diaryEntries.getEntriesWithSymptomsInRange(any(), any(), any(), any()) } returns emptyList()
        val viewModel = createViewModel().apply { setActiveTargetUid("child-1") }
        testDispatcher.scheduler.runCurrent()

        viewModel.toggleSymptomMark(TEST_DATE, "uus")
        testDispatcher.scheduler.runCurrent()

        assertEquals(OieStation.JOHVI.id, inserted.captured.stationId)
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
        coEvery { medications.getMedicationEntryByMatch(any(), any(), any()) } returns null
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
        coEvery { medications.getMedicationEntryByMatch(any(), any(), any()) } returns null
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
        coEvery { medications.getMedicationEntryByMatch(any(), any(), any()) } returns null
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
    fun `a matching or explicitly keyed medication course keeps its id`() {
        coEvery { medications.getMedicationEntryByMatch(3L, TEST_DATE, null) } returns
            MedicationEntry(id = 11L, medicationId = 3L, startDate = TEST_DATE)
        coEvery { medications.getMedicationEntryByMatch(4L, TEST_DATE, null) } returns null
        coEvery { medications.updateMedicationEntry(any()) } returns Unit
        coEvery { medications.insertMedicationEntryWithFreshId(any()) } coAnswers { firstArg() }
        val viewModel = createViewModel()
        testDispatcher.scheduler.runCurrent()

        viewModel.insertMedicationEntry(MedicationEntry(medicationId = 3L, startDate = TEST_DATE))
        viewModel.insertMedicationEntry(MedicationEntry(id = 22L, medicationId = 4L, startDate = TEST_DATE))
        testDispatcher.scheduler.runCurrent()

        assertEquals("the matched course and the new one are both uploaded", setOf(11L, 22L), sync.medicationEntriesUploaded.map { it.id }.toSet())
        coVerify(exactly = 1) { medications.insertMedicationEntryWithFreshId(match { it.id == 22L }) }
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
            coEvery { medications.getMedicationEntryByMatch(any(), any(), any()) } returns null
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

        viewModel.markRemoteEntryTakenToday(900L, takenByUid = "stale", date = TEST_DATE)
        viewModel.unmarkRemoteEntryTakenToday(900L, remoteLogId = 77L, date = TEST_DATE)
        testDispatcher.scheduler.runCurrent()

        val fact = sync.takenLogsUploaded.single()
        assertEquals(medicationTakenFactId(900L, TEST_DATE) to 900L, fact.id to fact.medicationEntryId)
        assertEquals("me", fact.takenByUid)
        assertEquals("taken at the use case's clock", writeClock.nowMillis(), fact.takenAt)
        assertEquals(listOf(77L), sync.takenLogsDeleted)
        assertEquals(listOf("dep-1", "dep-1"), sync.calls.map { it.args[0] })
    }

    @Test
    fun `marking a person's remote-only course taken uploads a minted log for that person at the clock's time`() {
        coEvery { medications.getMedicationEntriesForMonthTarget(any(), any(), any()) } returns emptyList()
        coEvery { medications.getActiveMedicationEntriesTarget(any(), any()) } returns emptyList()
        coEvery { medications.getAllMedicationEntriesTarget(any()) } returns emptyList()
        sync.dependents.value = listOf(DependentPerson("dep-1", "Isa", "👴", 0))
        val viewModel = createViewModel().apply { setActiveTargetUid("dep-1", "Isa") }
        testDispatcher.scheduler.runCurrent()

        viewModel.markPersonEntryTaken(900L, "dep-1", TEST_DATE)
        testDispatcher.scheduler.runCurrent()

        val log = sync.takenLogsUploaded.single()
        assertEquals(Triple(900L, TEST_DATE, "me"), Triple(log.medicationEntryId, log.date, log.takenByUid))
        assertEquals(writeClock.nowMillis(), log.takenAt)
        assertEquals(listOf("dep-1"), sync.calls.map { it.args[0] })
    }

    @Test
    fun `deleting an adopted course deletes the remote document under its remote id`() {
        coEvery { medications.deleteMedicationEntry(any()) } returns Unit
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

            coVerify(exactly = 0) { medications.saveMedicationEntryByMatch(any()) }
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
    fun `saving over a matching course replaces that course's alarm`() {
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

        assertEquals(listOf(Call.CancelEntry::class, Call.Schedule::class), reminderScheduler.calls.map { it::class })
        assertEquals(listOf(910L to null, 11L to null), reminderScheduler.cancelledKeys)
        val scheduled = reminderScheduler.scheduled.single().entry
        assertEquals(11L, scheduled.id)
        assertEquals(910L, scheduled.remoteId)
        assertEquals("10:00", scheduled.reminderTime)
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
            oieRepo = oieRepo, reminderScheduler = reminderScheduler, profileStore = profileStore, writeClock = writeClock
        )

    private companion object {
        const val TEST_DATE = "2026-08-20"
    }
}
