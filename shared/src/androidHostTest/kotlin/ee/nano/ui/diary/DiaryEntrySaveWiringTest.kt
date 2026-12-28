package ee.nano.ui.diary

import ee.nano.testsupport.answerTransactionsWithSteps
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.diaryEntriesUploaded
import ee.nano.testsupport.targetsOf
import ee.nano.data.local.KeyValueStore
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import io.mockk.coEvery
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.calendarViewModel

@OptIn(ExperimentalCoroutinesApi::class)
class DiaryEntrySaveWiringTest {

    private val medications = mockk<IMedicationRepository>()

    private val diaryEntries = mockk<IDiaryEntryRepository>()
    private val symptomCatalog = mockk<ISymptomCatalogRepository>()
    private val dayMarks = mockk<IDayMarkRepository>()
    private val pollenRepo = mockk<IPollenRepository>(relaxed = true)
    private val profilePrefs = mockk<KeyValueStore>(relaxed = true)
    private val profileStore = mockk<IUserProfileRepository>(relaxed = true)
    private val sync = FakeSyncRoles().apply { currentUid.value = "me" }
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        diaryEntries.answerTransactionsWithSteps()
        Dispatchers.setMain(testDispatcher)
        every { profileStore.getSelectedStation() } returns PollenStation.DEFAULT
        every { profileStore.profileFlow } returns MutableStateFlow(UserProfile())
        every { symptomCatalog.getAllSymptoms() } returns flowOf(emptyList())
        every { medications.getAllMedications(any()) } returns flowOf(emptyList())
        coEvery { medications.getMedicationTakenLogsForDate(any(), any()) } returns emptyList()
        coEvery { medications.getUncompletedMedicationEntries() } returns emptyList()
        coEvery { diaryEntries.getDatesWithEntries(any(), any()) } returns emptyList()
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), any()) } returns emptyList()
        coEvery { diaryEntries.getEntriesInRange(any(), any(), any()) } returns emptyList()
        coEvery { symptomCatalog.getAllSymptomsOnce() } returns emptyList()
        coEvery { diaryEntries.getDiarySymptomsInRange(any(), any(), any()) } returns emptyList()
        coEvery { medications.getMedicationEntriesForMonthOwn(any(), any()) } returns emptyList()
        coEvery { medications.getAllMedicationsOnce(any()) } returns emptyList()
        coEvery { medications.getActiveMedicationEntriesOwn(any()) } returns emptyList()
        coEvery { medications.getAllMedicationEntriesOwn() } returns emptyList()
        coEvery { diaryEntries.insertDiarySymptom(any()) } returns Unit
        coEvery { diaryEntries.updateEntry(any()) } returns Unit
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun initialData(
        existingEntry: DiaryEntry?,
        stationId: Int = PollenStation.DEFAULT.id
    ) = DiaryInitialData(
        dateStr = DATE,
        displayDate = "04.05.2026",
        existingEntry = existingEntry,
        initialSelectedSymptoms = emptyMap(),
        initialAllergens = emptyList(),
        pollenSummary = emptyList(),
        stationId = stationId
    )

    @Test
    fun `new entry keeps the unassigned room id`() {
        val entry = buildDiaryEntryForSave(
            initialData = initialData(existingEntry = null),
            timeSlot = TimeSlot.FULL_DAY,
            hour = null,
            overallSeverity = 6,
            notes = "kihelevad silmad",
            stationId = PollenStation.DEFAULT.id
        )

        assertEquals(0L, entry.id)
        assertEquals(DATE, entry.date)
        assertNull(entry.asExistingEntryOrNull())
    }

    @Test
    fun `edited entry preserves id createdAt and targetUid`() {
        val existing = DiaryEntry(
            id = 42,
            date = DATE,
            timeSlot = TimeSlot.FULL_DAY,
            hour = null,
            overallSeverity = 3,
            notes = "vana",
            createdAt = 1_700_000_000_000,
            targetUid = "child-1"
        )

        val entry = buildDiaryEntryForSave(
            initialData = initialData(existingEntry = existing),
            timeSlot = TimeSlot.HOURLY,
            hour = 14,
            overallSeverity = 8,
            notes = "uus",
            stationId = PollenStation.DEFAULT.id
        )

        assertEquals(42L, entry.id)
        assertEquals(1_700_000_000_000, entry.createdAt)
        assertEquals("child-1", entry.targetUid)
        assertSame(entry, entry.asExistingEntryOrNull())
    }

    @Test
    fun `form fields are applied to the saved entry`() {
        val entry = buildDiaryEntryForSave(
            initialData = initialData(existingEntry = null),
            timeSlot = TimeSlot.HOURLY,
            hour = 9,
            overallSeverity = 7,
            notes = "aevastamine",
            stationId = PollenStation.DEFAULT.id
        )

        assertEquals(TimeSlot.HOURLY, entry.timeSlot)
        assertEquals(9, entry.hour)
        assertEquals(7, entry.overallSeverity)
        assertEquals("aevastamine", entry.notes)
    }

    @Test
    fun `saving a new entry inserts it and links symptoms to the room assigned id`() {
        val viewModel = calendarViewModel(
            sync = sync,
            medications = medications,
            diaryEntries = diaryEntries,
            symptomCatalog = symptomCatalog,
            dayMarks = dayMarks,
            pollenRepo = pollenRepo,
            reminderScheduler = FakeMedicationReminderScheduler(),
            profileStore = UserProfileStore(profilePrefs)
        ).apply {
            setActiveTargetUid("child-1")
        }
        testDispatcher.scheduler.runCurrent()
        val insertedEntry = slot<DiaryEntry>()
        val insertedSymptom = slot<DiarySymptom>()
        coEvery { diaryEntries.getEntriesForDate(DATE, "child-1") } returns emptyList()
        coEvery { diaryEntries.insertEntry(capture(insertedEntry)) } answers { insertedEntry.captured.id }
        coEvery { diaryEntries.insertDiarySymptom(capture(insertedSymptom)) } returns Unit

        val entry = buildDiaryEntryForSave(
            initialData = initialData(existingEntry = null),
            timeSlot = TimeSlot.FULL_DAY,
            hour = null,
            overallSeverity = 6,
            notes = "kihelevad silmad",
            stationId = PollenStation.DEFAULT.id
        )
        viewModel.saveEntry(
            dateStr = entry.date,
            existingEntry = entry.asExistingEntryOrNull(),
            timeSlot = entry.timeSlot,
            hour = entry.hour,
            overallSeverity = entry.overallSeverity,
            notes = entry.notes,
            selectedSymptoms = mapOf(8L to 6),
            allergens = emptyList(),
            stationId = entry.stationId
        )
        testDispatcher.scheduler.runCurrent()

        assertNotEquals(0L, insertedEntry.captured.id)
        assertEquals(DATE, insertedEntry.captured.date)
        assertEquals("child-1", insertedEntry.captured.targetUid)
        assertEquals(DiarySymptom(insertedEntry.captured.id, 8L, 6), insertedSymptom.captured)
    }

    @Test
    fun `an unrated symptom is saved as not rated`() {
        val viewModel =
            calendarViewModel(
                sync = sync,
                medications = medications,
                diaryEntries = diaryEntries,
                symptomCatalog = symptomCatalog,
                dayMarks = dayMarks,
                pollenRepo = pollenRepo,
                reminderScheduler = FakeMedicationReminderScheduler(),
                profileStore = UserProfileStore(profilePrefs)
            )
        testDispatcher.scheduler.runCurrent()
        val insertedEntry = slot<DiaryEntry>()
        val insertedSymptoms = mutableListOf<DiarySymptom>()
        coEvery { diaryEntries.getEntriesForDate(DATE, null) } returns emptyList()
        coEvery { diaryEntries.insertEntry(capture(insertedEntry)) } answers { insertedEntry.captured.id }
        coEvery { diaryEntries.insertDiarySymptom(capture(insertedSymptoms)) } returns Unit

        viewModel.saveEntry(
            dateStr = DATE,
            existingEntry = null,
            timeSlot = TimeSlot.FULL_DAY,
            hour = null,
            overallSeverity = 5,
            notes = "",
            selectedSymptoms = mapOf(8L to null, 9L to 2),
            allergens = emptyList(),
            stationId = PollenStation.DEFAULT.id
        )
        testDispatcher.scheduler.runCurrent()

        val id = insertedEntry.captured.id
        assertEquals(listOf(DiarySymptom(id, 8L, null), DiarySymptom(id, 9L, 2)), insertedSymptoms)
    }

    @Test
    fun `entry known only remotely is inserted rather than updated`() {
        val viewModel = calendarViewModel(
            sync = sync,
            medications = medications,
            diaryEntries = diaryEntries,
            symptomCatalog = symptomCatalog,
            dayMarks = dayMarks,
            pollenRepo = pollenRepo,
            reminderScheduler = FakeMedicationReminderScheduler(),
            profileStore = UserProfileStore(profilePrefs)
        ).apply {
            setActiveTargetUid("child-1")
        }
        testDispatcher.scheduler.runCurrent()
        val insertedEntry = slot<DiaryEntry>()
        val insertedSymptom = slot<DiarySymptom>()
        coEvery { diaryEntries.getEntriesForDate(DATE, "child-1") } returns emptyList()
        coEvery { diaryEntries.insertEntry(capture(insertedEntry)) } answers {
            insertedEntry.captured.id
        }
        coEvery { diaryEntries.insertDiarySymptom(capture(insertedSymptom)) } returns Unit

        viewModel.saveEntry(
            dateStr = DATE,
            existingEntry = DiaryEntry(id = 1_700_000_000_000, date = DATE),
            timeSlot = TimeSlot.FULL_DAY,
            hour = null,
            overallSeverity = 5,
            notes = "",
            selectedSymptoms = mapOf(8L to 5),
            allergens = emptyList(),
            stationId = PollenStation.DEFAULT.id
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals(1_700_000_000_000, insertedEntry.captured.id)
        assertEquals(DiarySymptom(1_700_000_000_000, 8L, 5), insertedSymptom.captured)
        assertEquals(1_700_000_000_000, sync.diaryEntriesUploaded.single().first.id)
        assertEquals(listOf("child-1"), sync.targetsOf("uploadDiaryEntryFull"))
    }

    @Test
    fun `entry present locally is updated in place`() {
        val viewModel = calendarViewModel(
            sync = sync,
            medications = medications,
            diaryEntries = diaryEntries,
            symptomCatalog = symptomCatalog,
            dayMarks = dayMarks,
            pollenRepo = pollenRepo,
            reminderScheduler = FakeMedicationReminderScheduler(),
            profileStore = UserProfileStore(profilePrefs)
        ).apply {
            setActiveTargetUid("child-1")
        }
        testDispatcher.scheduler.runCurrent()
        val local = DiaryEntry(id = 42, date = DATE, notes = "vana", targetUid = "child-1")
        val updated = slot<DiaryEntry>()
        val insertedSymptoms = slot<List<DiarySymptom>>()
        coEvery { diaryEntries.getEntriesForDate(DATE, "child-1") } returns listOf(local)
        coEvery { diaryEntries.getDiarySymptomsForEntry(local.id) } returns emptyList()
        coEvery { diaryEntries.getAllergensForEntryOnce(local.id) } returns emptyList()
        coEvery { diaryEntries.replaceEntryRows(capture(updated), capture(insertedSymptoms), any()) } returns Unit

        viewModel.saveEntry(
            dateStr = DATE,
            existingEntry = local.copy(notes = "uus"),
            timeSlot = TimeSlot.FULL_DAY,
            hour = null,
            overallSeverity = 4,
            notes = "uus",
            selectedSymptoms = mapOf(8L to 4),
            allergens = emptyList(),
            stationId = local.stationId
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals(42L, updated.captured.id)
        assertEquals("uus", updated.captured.notes)
        assertEquals("child-1", updated.captured.targetUid)
        assertEquals(listOf(DiarySymptom(42L, 8L, 4)), insertedSymptoms.captured)
    }

    @Test
    fun `hourly entry always carries an hour`() {
        val entry = buildDiaryEntryForSave(
            initialData = initialData(existingEntry = null),
            timeSlot = TimeSlot.HOURLY,
            hour = null,
            overallSeverity = 5,
            notes = "",
            stationId = PollenStation.DEFAULT.id
        )

        assertEquals(0, entry.hour)
    }

    @Test
    fun `non hourly entry never carries an hour`() {
        val existing = DiaryEntry(id = 42, date = DATE, timeSlot = TimeSlot.HOURLY, hour = 14)

        val entry = buildDiaryEntryForSave(
            initialData = initialData(existingEntry = existing),
            timeSlot = TimeSlot.FULL_DAY,
            hour = 14,
            overallSeverity = 5,
            notes = "",
            stationId = PollenStation.DEFAULT.id
        )

        assertNull(entry.hour)
    }

    @Test
    fun `hourFor keeps an explicitly chosen hour`() {
        assertEquals(9, hourFor(TimeSlot.HOURLY, 9))
        assertEquals(0, hourFor(TimeSlot.HOURLY, null))
        assertNull(hourFor(TimeSlot.FULL_DAY, 9))
    }

    @Test
    fun `the form station is written onto a new entry`() {
        val entry = buildDiaryEntryForSave(
            initialData = initialData(existingEntry = null),
            timeSlot = TimeSlot.FULL_DAY,
            hour = null,
            overallSeverity = 6,
            notes = "uus",
            stationId = PollenStation.PARNU.id
        )

        assertEquals(PollenStation.PARNU.id, entry.stationId)
    }

    @Test
    fun `an edited entry keeps the station the form was seeded with`() {
        val existing = DiaryEntry(id = 42, date = DATE, stationId = PollenStation.TARTU.id)

        val entry = buildDiaryEntryForSave(
            initialData = initialData(existingEntry = existing, stationId = PollenStation.TARTU.id),
            timeSlot = TimeSlot.FULL_DAY,
            hour = null,
            overallSeverity = 6,
            notes = "uuendatud",
            stationId = PollenStation.TARTU.id
        )

        assertEquals(PollenStation.TARTU.id, entry.stationId)
    }

    @Test
    fun `a new entry takes the preselected station`() {
        every { profileStore.getSelectedStation() } returns PollenStation.TARTU
        val viewModel =
            calendarViewModel(
                sync = sync,
                medications = medications,
                diaryEntries = diaryEntries,
                symptomCatalog = symptomCatalog,
                dayMarks = dayMarks,
                pollenRepo = pollenRepo,
                reminderScheduler = FakeMedicationReminderScheduler(),
                profileStore = profileStore
            )
        testDispatcher.scheduler.runCurrent()
        val insertedEntry = slot<DiaryEntry>()
        coEvery { diaryEntries.getEntriesForDate(DATE, null) } returns emptyList()
        coEvery { diaryEntries.insertEntry(capture(insertedEntry)) } answers { insertedEntry.captured.id }

        val seeded = initialData(existingEntry = null, stationId = PollenStation.TARTU.id)
        val entry = buildDiaryEntryForSave(
            initialData = seeded,
            timeSlot = TimeSlot.FULL_DAY,
            hour = null,
            overallSeverity = 6,
            notes = "uus",
            stationId = seeded.stationId
        )
        viewModel.saveEntry(
            dateStr = entry.date,
            existingEntry = entry.asExistingEntryOrNull(),
            timeSlot = entry.timeSlot,
            hour = entry.hour,
            overallSeverity = entry.overallSeverity,
            notes = entry.notes,
            selectedSymptoms = emptyMap(),
            allergens = emptyList(),
            stationId = entry.stationId
        )
        testDispatcher.scheduler.runCurrent()

        assertEquals(PollenStation.TARTU.id, insertedEntry.captured.stationId)
        assertNotEquals(0, insertedEntry.captured.stationId)
    }

    @Test
    fun `editing an entry leaves its stored station untouched`() {
        val existing = DiaryEntry(
            id = 42,
            date = DATE,
            timeSlot = TimeSlot.FULL_DAY,
            overallSeverity = 3,
            notes = "vana",
            createdAt = 1_700_000_000_000,
            stationId = PollenStation.TALLINN.id
        )
        every { profileStore.getSelectedStation() } returns PollenStation.KURESSAARE
        val viewModel =
            calendarViewModel(
                sync = sync,
                medications = medications,
                diaryEntries = diaryEntries,
                symptomCatalog = symptomCatalog,
                dayMarks = dayMarks,
                pollenRepo = pollenRepo,
                reminderScheduler = FakeMedicationReminderScheduler(),
                profileStore = profileStore
            )
        testDispatcher.scheduler.runCurrent()
        val updated = slot<DiaryEntry>()
        coEvery { diaryEntries.getEntriesForDate(DATE, null) } returns listOf(existing)
        coEvery { diaryEntries.getDiarySymptomsForEntry(existing.id) } returns emptyList()
        coEvery { diaryEntries.getAllergensForEntryOnce(existing.id) } returns emptyList()
        coEvery { diaryEntries.replaceEntryRows(capture(updated), emptyList(), emptyList()) } returns Unit

        viewModel.saveEntry(
            dateStr = DATE,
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

        assertEquals("uuendatud", updated.captured.notes)
        assertEquals(PollenStation.TALLINN.id, updated.captured.stationId)
    }

    private companion object {
        const val DATE = "2026-05-04"
    }
}
