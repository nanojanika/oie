package ee.nano.ui.diary

import androidx.lifecycle.SavedStateHandle
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakePollenRepository
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.calendarViewModel
import ee.nano.ui.diary.CalendarViewModel.Companion.KEY_DAY
import ee.nano.ui.diary.CalendarViewModel.Companion.KEY_DAY_OPENING
import ee.nano.ui.diary.CalendarViewModel.Companion.KEY_DAY_PERSON
import ee.nano.ui.diary.CalendarViewModel.Companion.KEY_LAST_OPENING
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.TimeSlot
import ee.nano.testsupport.FakeDiaryEntryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModelSavedStateTest {

    private val dispatcher = StandardTestDispatcher()

    init {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(savedState: SavedStateHandle) = calendarViewModel(
        pollenRepo = FakePollenRepository(emptyList()),
        reminderScheduler = FakeMedicationReminderScheduler(),
        profileStore = FakeUserProfileRepository(),
        todayProvider = { DATE },
        savedState = savedState,
    ).also { dispatcher.scheduler.runCurrent() }

    private fun CalendarViewModel.settle(): CalendarViewModel = also { dispatcher.scheduler.runCurrent() }

    private fun CalendarViewModel.saveFullDay(date: String) = saveEntry(
        dateStr = date,
        existingEntry = null,
        timeSlot = TimeSlot.FULL_DAY,
        hour = null,
        overallSeverity = 5,
        notes = "",
        selectedSymptoms = emptyMap(),
        allergens = emptyList(),
        stationId = PollenStation.DEFAULT.id,
    )

    @Test
    fun `a second save tap for the same opening, as after a recreation mid-save, is ignored`() {
        val fake = FakeDiaryEntryRepository()
        var writes = 0
        val diary = object : IDiaryEntryRepository by fake {
            override suspend fun insertEntry(entry: DiaryEntry): Long = fake.insertEntry(entry).also { writes++ }
            override suspend fun insertEntryWithRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>): Long =
                fake.insertEntryWithRows(entry, symptoms, allergens).also { writes++ }
            override suspend fun updateEntry(entry: DiaryEntry) = fake.updateEntry(entry).also { writes++ }
            override suspend fun replaceEntryRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>) =
                fake.replaceEntryRows(entry, symptoms, allergens).also { writes++ }
        }
        val vm = calendarViewModel(
            diaryEntries = diary,
            pollenRepo = FakePollenRepository(emptyList()),
            reminderScheduler = FakeMedicationReminderScheduler(),
            profileStore = FakeUserProfileRepository(),
            todayProvider = { DATE },
            savedState = SavedStateHandle(),
        ).settle()
        vm.selectDay(DATE)
        vm.settle()

        vm.saveFullDay(DATE)
        vm.saveFullDay(DATE)
        vm.settle()
        val bothTaps = writes

        vm.selectDay(DATE)
        vm.settle()
        writes = 0
        vm.saveFullDay(DATE)
        vm.settle()
        assertEquals("two taps write as much as one", writes, bothTaps)

        vm.selectDay(OTHER_DATE)
        vm.settle()
        vm.saveFullDay(OTHER_DATE)
        vm.settle()
        assertEquals(1, runBlocking { fake.getEntriesForDate(OTHER_DATE, null) }.size)
    }

    @Test
    fun `an opened day is saved with its person and opening, and a rebuilt view model reopens it with that opening`() {
        val handle = SavedStateHandle()
        val first = viewModel(handle)
        first.selectDay(DATE)
        first.settle()
        val opening = first.selectedDay.value!!.opening
        assertEquals(DATE, handle[KEY_DAY])
        assertEquals(opening, handle[KEY_DAY_OPENING])

        val restored = viewModel(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        assertNull(restored.selectedDay.value)

        restored.restoreSelectedDay()
        restored.settle()
        assertEquals(DATE, restored.selectedDay.value?.dateStr)
        assertEquals("same opening, so the sheet's draft comes back", opening, restored.selectedDay.value?.opening)
    }

    @Test
    fun `a child's day reopens once the child is shown, with the child's synced rows`() {
        val handle = savedDay(person = "kid", opening = 4)
        val restored = viewModel(handle)

        restored.restoreSelectedDay(rowsFor(null))
        restored.settle()
        assertNull("not for the own person", restored.selectedDay.value)

        restored.setActiveTargetUid("kid", "Mari")
        restored.settle()
        restored.restoreSelectedDay(rowsFor("kid"))
        restored.settle()

        val day = restored.selectedDay.value!!
        assertEquals(4, day.opening)
        assertEquals(DATE, day.dateStr)
        assertEquals("the synced entry is the existing one", 901L, day.existingEntry?.id)
    }

    @Test
    fun `a switch to another person forgets the saved day`() {
        val handle = savedDay(person = "kid", opening = 4)
        val restored = viewModel(handle)

        restored.setActiveTargetUid("other", "Jaan")
        restored.settle()
        assertFalse(handle.contains(KEY_DAY))

        restored.setActiveTargetUid("kid", "Mari")
        restored.restoreSelectedDay(rowsFor("kid"))
        restored.settle()
        assertNull(restored.selectedDay.value)
    }

    @Test
    fun `dismissing forgets the day but keeps the opening count, so the next tap is a new opening`() {
        val handle = savedDay(person = null, opening = 7)
        val restored = viewModel(handle)
        restored.restoreSelectedDay()
        restored.settle()

        restored.dismissDay()
        assertFalse(handle.contains(KEY_DAY))
        assertFalse(handle.contains(KEY_DAY_PERSON))
        assertFalse(handle.contains(KEY_DAY_OPENING))
        restored.restoreSelectedDay()
        restored.settle()
        assertNull(restored.selectedDay.value)

        restored.selectDay(DATE)
        restored.settle()
        assertEquals(8, restored.selectedDay.value?.opening)
    }

    @Test
    fun `a tap while a restore is pending opens a new opening and replaces the saved day`() {
        val handle = savedDay(person = null, opening = 2)
        val restored = viewModel(handle)

        restored.selectDay(OTHER_DATE)
        restored.settle()
        val opening = restored.selectedDay.value!!.opening
        assertNotEquals(2, opening)
        assertEquals(OTHER_DATE, handle[KEY_DAY])

        restored.restoreSelectedDay()
        restored.settle()
        assertEquals("an open sheet is never replaced", OTHER_DATE, restored.selectedDay.value?.dateStr)
    }

    @Test
    fun `a day whose person comes back read-only is forgotten, so it never pops up later`() {
        val handle = savedDay(person = null, opening = 3)
        val restored = viewModel(handle)

        restored.restoreSelectedDay(writable = false)
        restored.settle()
        assertNull(restored.selectedDay.value)
        assertFalse(handle.contains(KEY_DAY))

        restored.restoreSelectedDay(writable = true)
        restored.settle()
        assertNull(restored.selectedDay.value)
    }

    private fun savedDay(person: String?, opening: Int) = SavedStateHandle(
        mapOf(KEY_DAY to DATE, KEY_DAY_PERSON to person, KEY_DAY_OPENING to opening, KEY_LAST_OPENING to opening)
    )

    private fun rowsFor(owner: String?) = SyncedDayRows(
        ownerUid = owner,
        diaryDetails = listOf(DiaryEntryWithDetails(DiaryEntry(id = 901, date = DATE), emptyList(), emptyList(), emptyList())),
        medicationEntries = emptyList(),
        medicationRecords = emptyList(),
    )

    private companion object {
        const val DATE = "2026-08-20"
        const val OTHER_DATE = "2026-08-21"
    }
}
